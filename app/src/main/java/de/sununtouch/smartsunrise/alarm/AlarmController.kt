package de.sununtouch.smartsunrise.alarm

import android.database.sqlite.SQLiteException
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.data.savingDatabase
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmLock
import de.sununtouch.smartsunrise.domain.NextAlarmCalculator
import de.sununtouch.smartsunrise.domain.ScheduledRun
import de.sununtouch.smartsunrise.domain.ScheduledWake
import de.sununtouch.smartsunrise.domain.standInAlarm
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random

/**
 * Keeps the stored alarms and the planned system alarms consistent.
 *
 * Every change to an alarm that affects its timing goes through this class, never directly through
 * [AlarmRepository], so that the system alarm can never disagree with what is stored.
 *
 * A database write error is thrown to the caller of a change made by someone, who has to hear of it, and leaves the
 * stored alarm and its system alarm as they were. What happens without anyone, at the end of a run and when replanning,
 * sets the system alarm all the same, as an alarm that cannot be stored must still ring.
 *
 * Every change runs on its own, from reading the alarm to setting its system alarm, see [planning].
 */
class AlarmController(
    private val repository: AlarmRepository,
    private val scheduler: AlarmScheduler,
    private val runControl: RunControl = RunControl.NONE,
    private val now: () -> ZonedDateTime = ZonedDateTime::now,
) {
    /** Stores a new alarm, plans it if it is enabled and returns its ID. */
    suspend fun create(alarm: Alarm): Long = planning {
        // Stored in one write with its planned time, so that a write error cannot leave an alarm that is on but unplanned.
        val wake = if (alarm.enabled) nextWake(alarm, now()) else null
        val planned = alarm.copy(plannedWakeAt = wake?.wakeAt, wakeAtAfterRun = null)
        val id = repository.add(planned)
        AppLog.i(TAG, "Alarm $id created at ${alarm.time}, ${if (alarm.enabled) "on" else "off"}")
        if (wake != null) scheduler.schedule(ScheduledRun(id, wake))
        id
    }

    /**
     * Switches an alarm on with a newly planned run, or off without one.
     *
     * An alarm that was off plans afresh from now. Switching on an alarm that is on already keeps a run that ended
     * during its light ended, see [NextAlarmCalculator.replanFrom], unless [afresh] asks for planning from now.
     *
     * Switched on while it rings, a one-time alarm stays on after the stop, for the next day (smart-sunrise#183).
     *
     * @param afresh Whether the run plans from now in any case, for an explicit request for this alarm time, such as
     *   "set an alarm for 07:00" from another app, which should ring today even after a run stopped during its light.
     */
    suspend fun setEnabled(id: Long, enabled: Boolean, afresh: Boolean = false): Unit = planning {
        val alarm = repository.get(id) ?: return@planning
        AppLog.i(TAG, "Alarm $id switched ${if (enabled) "on" else "off"}")
        // Switching rolls new dice for the random looks, which the sunrise ignores in all other modes.
        val light = alarm.screenLight.copy(randomSeed = Random.nextInt())
        val switched = alarm.copy(
            enabled = enabled,
            snoozedUntil = null,
            unansweredRuns = 0,
            snoozeCount = 0,
            screenLight = light,
            skippedDate = null,
        )
        val from = if (afresh) now() else NextAlarmCalculator.replanFrom(alarm, switched, now())
        storeAndPlan(switched.setAnew(from), from)
        // After storing, so that the end of the run sees the alarm as switched off.
        if (!enabled) stopIfRunning(id) else runControl.abandonSnooze(id)
    }

    /**
     * Skips the next regular run of a repeating alarm, which stays switched on. A snooze in progress ends
     * as well, as it belongs to the run that the user just decided against.
     *
     * While the alarm is running, this means the run in progress. It is only stopped, as planning from now on
     * would skip the run of the next day instead, and stopping already moves a repeating alarm on. After a run that
     * ended during its light, the next run is the one after it.
     *
     * @param onlySnooze Whether a snooze in progress counts as the next run of a repeating alarm: then only the snooze
     *   ends, and the next regular run stays. The remote control asks for that, as its snapshot names the snooze as the
     *   next run (smart-sunrise#156).
     */
    suspend fun skipNextRun(id: Long, onlySnooze: Boolean = false): Unit = planning {
        val alarm = repository.get(id) ?: return@planning
        if (runControl.isRunning(id)) {
            AppLog.i(TAG, "Alarm $id is running, stopping instead of skipping")
            runControl.stop(id)
            return@planning
        }
        val isSnoozing = alarm.snoozedUntil?.isAfter(now().toInstant()) == true
        val endsSnooze = onlySnooze && isSnoozing && alarm.repeatDays.isNotEmpty()
        val date = if (endsSnooze) alarm.skippedDate else NextAlarmCalculator.nextRunDate(alarm, now())
        AppLog.i(TAG, if (endsSnooze) "Alarm $id ends its snooze" else "Alarm $id skips its run on $date")
        val skipping = alarm.copy(snoozedUntil = null, skippedDate = date, unansweredRuns = 0, snoozeCount = 0)
        storeAndPlan(skipping, NextAlarmCalculator.replanFrom(alarm, skipping, now()))
        // A snooze in the dark that waits in the service belongs to the run just called off.
        runControl.abandonSnooze(id)
    }

    /**
     * Calls off the next run from a notification. A repeating alarm only skips it. A one-time alarm has nothing
     * left after that, so it ends like after ringing: it goes away if it is set to, and otherwise switches off. If that run
     * is a snooze and the alarm got a new time before it, only the snooze ends.
     */
    suspend fun dropNextRun(id: Long): Unit = planning {
        val alarm = repository.get(id) ?: return@planning
        when {
            alarm.repeatDays.isNotEmpty() -> skipNextRun(id)
            alarm.snoozedUntil != null && alarm.isSetBeyondRun(now().toInstant()) -> {
                AppLog.i(TAG, "Alarm $id ends its snooze and stays on for ${alarm.time}")
                storeAndPlan(alarm.withRunOver())
                runControl.abandonSnooze(id)
            }
            alarm.deleteAfterRinging && alarm.canBeDeleted -> delete(id)
            else -> setEnabled(id, false)
        }
    }

    /** Only stores the lock, as it changes nothing about when the alarm rings. */
    suspend fun setLock(id: Long, lock: AlarmLock): Unit = planning {
        val alarm = repository.get(id) ?: return@planning
        AppLog.i(TAG, "Alarm $id locked as $lock")
        repository.update(alarm.copy(lock = lock))
    }

    /** Takes back a skipped run, so that the alarm rings on that day after all, but not a run that ended during its light. */
    suspend fun cancelSkip(id: Long): Unit = planning {
        val alarm = repository.get(id) ?: return@planning
        AppLog.i(TAG, "Alarm $id rings on ${alarm.skippedDate} after all")
        val unskipped = alarm.copy(skippedDate = null)
        storeAndPlan(unskipped, NextAlarmCalculator.replanFrom(alarm, unskipped, now()))
    }

    /**
     * Puts [alarm] back exactly as it was, also one that was deleted, which comes back under its own ID. For undoing a
     * change of the remote control. Only the planned run is worked out again: after a run that ended during its light,
     * and otherwise from now.
     *
     * That run may have ended after the change, then only the stored alarm knows it: renamed at 22:00, stopped at 06:50
     * for 07:00, undone at 06:55. Or before the change, then only [alarm] may know it, when the change switched the
     * alarm off. The stored alarm counts only with the time and days of [alarm], as a run of another time is no run of
     * the alarm that comes back.
     *
     * Whether the end of a run in progress leaves the alarm on goes by [alarm] as well ([Alarm.wakeAtAfterRun]): a time that
     * was still to come when it was changed stays on, also if the run that is on is the one of the change. A one-time alarm
     * that rang at its old time before the change is over with the stop.
     *
     * @param afresh Whether a run that ended during its light comes back as well, because it was the change that ended it.
     */
    suspend fun restore(alarm: Alarm, afresh: Boolean = false): Unit = planning {
        AppLog.i(TAG, "Alarm ${alarm.id} restored")
        val stored = repository.get(alarm.id)
        val current = now()
        val endedRun = stored
            ?.takeIf { it.time == alarm.time && it.repeatDays == alarm.repeatDays }
            ?.let { NextAlarmCalculator.endedRun(it, current) }
            ?: NextAlarmCalculator.endedRun(alarm, current)
        val from = endedRun?.takeIf { !afresh }?.atZone(current.zone) ?: current
        val wake = if (alarm.enabled) nextWake(alarm, from) else null
        val restored = alarm.copy(plannedWakeAt = wake?.wakeAt, wakeAtAfterRun = alarm.restoredAfterRun(stored, from))
        if (stored == null) repository.restore(restored) else repository.update(restored)
        if (wake != null) schedule(restored, wake) else scheduler.cancel(alarm.id)
        if (wake != null && stored != null && !restored.hasTimingOf(stored)) runControl.alarmMoved(alarm.id, wake.wakeAt)
    }

    /**
     * Changes the alarm [id] by [change] and replans it. A new time or new days plan from now, any other change keeps a
     * run that ended during its light ended, see [NextAlarmCalculator.replanFrom]. Does nothing for an alarm that is gone.
     *
     * [change] gets the alarm as stored right now, read within the lock, and is to change only the fields its caller
     * means to change. An alarm read before, such as the one an editor started from minutes ago, would write back its old
     * state of everything else, such as a skip or a switch from the notification in the meantime (smart-sunrise#110).
     *
     * With a new time or new days, a run in its light ends, see [RunControl.alarmMoved]. A ringing one goes on, and
     * ending it keeps the new time, see [onRunDismissed] (smart-sunrise#145).
     *
     * A one-time alarm that rings and keeps its time stays planned for the run in progress. Planned for the next day, it
     * would ring once more then if the app ended before the run does, and the run itself would count as outdated and not
     * come back (smart-sunrise#193).
     */
    suspend fun update(id: Long, change: (Alarm) -> Alarm): Unit = planning {
        val stored = repository.get(id) ?: return@planning
        val changed = change(stored).copy(
            id = id,
            snoozedUntil = null,
            wakeAtAfterRun = stored.wakeAtAfterRun,
            unansweredRuns = 0,
            snoozeCount = 0,
        )
        AppLog.i(TAG, "Alarm $id changed: ${changed.time}, days ${changed.repeatDays.size}, ${if (changed.enabled) "on" else "off"}")
        val from = NextAlarmCalculator.replanFrom(stored, changed, now())
        val isSetAnew = !stored.enabled || !changed.hasTimingOf(stored)
        if (!isSetAnew && changed.enabled && stored.isRingingForGood()) {
            repository.update(changed)
        } else {
            storeAndPlan(if (isSetAnew) changed.setAnew(from) else changed, from)
        }
        // A snooze waiting in the service belongs to the old state, and stopping it would settle the new one.
        runControl.abandonSnooze(id)
        if (!changed.hasTimingOf(stored)) {
            repository.get(id)?.takeIf { it.enabled }?.plannedWakeAt?.let { runControl.alarmMoved(id, it) }
        }
    }

    /** Whether this one-time alarm rings right now and has no run after that. */
    private fun Alarm.isRingingForGood(): Boolean {
        val current = now().toInstant()
        val hasBegun = plannedWakeAt?.isAfter(current) == false
        return repeatDays.isEmpty() && hasBegun && !isSetBeyondRun(current) && runControl.isRunning(id)
    }

    /**
     * Takes the planned run back first, so that no system alarm can come in for an alarm that is gone. A locked alarm
     * stays, whatever asked for it.
     */
    suspend fun delete(id: Long): Unit = planning {
        if (repository.get(id)?.canBeDeleted == false) {
            AppLog.i(TAG, "Alarm $id is locked and stays")
            return@planning
        }
        AppLog.i(TAG, "Alarm $id deleted")
        remove(id)
    }

    /**
     * Stores the alarms of a backup as new ones and plans them, and with [replaces] deletes all others, locked ones too, as
     * the user confirmed that as a whole. All of it happens or nothing: if it fails, every alarm and its system alarm are as
     * they were, and the error goes to the caller (smart-sunrise#173).
     *
     * At any moment, the system alarms cover the stored alarms, so that nothing stays silent if the process dies in between:
     * 1. The transaction stores the new alarms and plans their wake-up times beside the old system alarms. If it ends
     *    here, the old alarms are stored and planned. The service drops a run whose alarm was never stored.
     * 2. The commit exchanges the stored alarms. From here on the new ones count, which ring by the plans of step 1.
     * 3. The old system alarms are taken back, and the new ones planned in full, with the light. An old one left over finds
     *    no alarm any more.
     *
     * Step 1 leaves out the light and any time before [PLAN_NOT_BEFORE] from now, as a system alarm that goes off before the
     * commit would find no alarm. At a death between the steps, such an alarm rings late by that minute at most.
     *
     * A run that begins before the commit keeps everything as it was. The start of a run never waits for the lock, so one
     * may still begin after the last look at [isRunActive]. It then rings as the alarm it was, see
     * [de.sununtouch.smartsunrise.data.RingingAlarm.isReplaced] (smart-sunrise#174).
     *
     * @param isRunActive Whether a run or a snooze of one of the given alarms is in progress. Asked before the first change
     *   and right before the commit, and not to use the database.
     * @return Whether the alarms were taken over. If not, a run is active and nothing was changed.
     */
    suspend fun import(alarms: List<Alarm>, replaces: Boolean, isRunActive: (stored: List<Alarm>) -> Boolean): Boolean = planning {
        val stored = repository.alarms.first()
        if (isRunActive(stored)) return@planning false
        val old = if (replaces) stored else emptyList()
        val wakes = alarms.map { if (it.enabled) nextWake(it, now()) else null }
        val added = alarms.zip(wakes) { alarm, wake -> alarm.copy(plannedWakeAt = wake?.wakeAt) }

        var runs = emptyList<ScheduledRun>()
        var isStored = false
        try {
            repository.replace(old, added) { ids ->
                runs = ids.zip(wakes).mapNotNull { (id, wake) -> wake?.let { ScheduledRun(id, it) } }
                val notBefore = now().toInstant().plus(PLAN_NOT_BEFORE)
                runs.forEach { scheduler.schedule(ScheduledRun(it.alarmId, ScheduledWake(maxOf(it.wake.wakeAt, notBefore)))) }
                if (isRunActive(stored)) throw RunBeganException()
            }
            isStored = true
        } catch (_: RunBeganException) {
            AppLog.i(TAG, "An alarm began to run, the import is taken back")
            return@planning false
        } finally {
            if (!isStored) runs.forEach { takeBackUnstored(it.alarmId) }
        }
        AppLog.i(TAG, "Imported ${added.size} alarms, ${runs.size} on, and deleted ${old.size}")
        // The alarms are exchanged by now, so a failure from here on must not count as a failed import.
        old.forEach { shielded(TAG, "Could not take back the replaced alarm ${it.id}") { scheduler.cancel(it.id) } }
        runs.forEach { shielded(TAG, "Could not plan the imported alarm ${it.alarmId} in full") { scheduler.schedule(it) } }
        true
    }

    /** Takes back the system alarm of an import that failed, unless the alarm turns out to be stored all the same. */
    private suspend fun takeBackUnstored(id: Long) {
        shielded(TAG, "Could not take back the plan of alarm $id") { if (repository.get(id) == null) scheduler.cancel(id) }
    }

    /** Rolls the transaction of [import] back. */
    private class RunBeganException : RuntimeException()

    private suspend fun remove(id: Long) {
        val alarm = repository.get(id)
        scheduler.cancel(id)
        try {
            repository.delete(id)
        } catch (e: SQLiteException) {
            // The alarm stays, so its run has to stay planned as well.
            val planned = alarm?.plannedWakeAt
            if (alarm != null && alarm.enabled && planned != null && planned.isAfter(now().toInstant())) {
                schedule(alarm, nextWake(alarm, planned.minusMillis(1).atZone(now().zone)))
            }
            throw e
        }
        stopIfRunning(id)
    }

    private fun stopIfRunning(id: Long) {
        // A snooze in the dark ends without the task, as it did when it still ended its run.
        if (runControl.isRunning(id)) runControl.stop(id) else runControl.abandonSnooze(id)
    }

    /**
     * Ends a run for good: a repeating alarm moves to its next day, a one-shot alarm turns off.
     *
     * Planning continues after [wakeAt] of the ended run. A run stopped during its light phase would
     * otherwise be planned again for the wake-up time that is still ahead.
     *
     * A one-time alarm set to delete itself goes away here instead. This also covers the last unanswered
     * run, as [onRunUnanswered] ends through this function. A repeating alarm stays, whatever is stored,
     * as the setting is not on offer for it.
     *
     * If the alarm was set for another time that is still ahead, only the run ends: that time stays planned, also for a
     * one-time alarm (smart-sunrise#145), see [Alarm.wakeAtAfterRun].
     *
     * If the alarm cannot be read, its next run is planned by [startedAs] or else for the next day, see [planUnread]. One
     * that a backup replaced meanwhile has no next run, see [import].
     *
     * @param startedAs The alarm as it was when the run began, or null if the run ends before that or could not read it. It only
     *   counts when the stored alarm cannot be read.
     */
    suspend fun onRunDismissed(id: Long, wakeAt: Instant, startedAs: Alarm? = null): Unit = planning {
        val read = repository.readForRinging(id)
        if (read.isUnreadable) {
            planUnreadAfter(wakeAt, startedAs ?: standInFor(id, wakeAt))
            return@planning
        }
        if (read.isReplaced) {
            AppLog.i(TAG, "Alarm $id was replaced by a backup when its run began, and is over with it")
            scheduler.cancel(id)
            repository.forgetReplaced(listOf(id))
            return@planning
        }
        val alarm = read.alarm ?: return@planning
        if (alarm.staysOnAfter(wakeAt, now().toInstant())) {
            AppLog.i(TAG, "Alarm $id was set to ${alarm.time} during its run and stays on")
            storeAndPlan(alarm.withRunOver(), evenUnsaved = true)
            return@planning
        }
        if (alarm.deleteAfterRinging && alarm.repeatDays.isEmpty() && alarm.canBeDeleted) {
            savingDatabase("Could not delete alarm $id after ringing") { delete(id) }
            return@planning
        }

        storeAndPlan(
            alarm.withRunOver().copy(enabled = alarm.enabled && alarm.repeatDays.isNotEmpty()),
            planFromAfter(wakeAt),
            evenUnsaved = true,
        )
    }

    /** This alarm without anything of the run that ended. */
    private fun Alarm.withRunOver() = copy(snoozedUntil = null, wakeAtAfterRun = null, unansweredRuns = 0, snoozeCount = 0)

    /**
     * This alarm as someone just set it, by a time, days or the switch, and as it is planned [from]. The end of any other run
     * must leave it on (smart-sunrise#183).
     *
     * It does not ask whether a run is in progress: one may just have begun without the service telling of it. Without one,
     * the value is the planned run itself, whose end takes no notice of it.
     */
    private fun Alarm.setAnew(from: ZonedDateTime): Alarm =
        copy(wakeAtAfterRun = if (enabled) nextWake(copy(snoozedUntil = null), from).wakeAt else null)

    /**
     * [Alarm.wakeAtAfterRun] for a planning [from], worked out again like the planned run, as the clock or the time zone may
     * have changed. Null once that time has come or with the alarm off, so that no later planning brings it back.
     */
    private fun Alarm.replannedAfterRun(from: ZonedDateTime): Instant? =
        if (isSetBeyondRun(now().toInstant())) setAnew(from).wakeAtAfterRun else null

    /**
     * [Alarm.wakeAtAfterRun] for putting this alarm back in place of [stored]. With another time or other days, a run in
     * progress may be the one of [stored], and must leave the old time on if that was still to come.
     */
    private fun Alarm.restoredAfterRun(stored: Alarm?, from: ZonedDateTime): Instant? {
        // The planned run of a snooze is its end, which is no time that anyone set. A snooze alone says nothing here: an
        // undo keeps one that began after the change (smart-sunrise#158), with the old time still to come after it.
        val wasStillToCome = plannedWakeAt?.isAfter(now().toInstant()) == true && plannedWakeAt != snoozedUntil
        val isSetAnew = stored != null && !hasTimingOf(stored) && wasStillToCome
        return if (isSetAnew) setAnew(from).wakeAtAfterRun else replannedAfterRun(from)
    }

    /** From when to plan what comes after the run at [wakeAt]: from now, or from its end if it was stopped early. */
    private fun planFromAfter(wakeAt: Instant): ZonedDateTime {
        val current = now()
        return if (wakeAt.isAfter(current.toInstant())) wakeAt.atZone(current.zone) else current
    }

    private fun standInFor(id: Long, wakeAt: Instant) = standInAlarm(id, wakeAt.atZone(now().zone))

    /** Sets the system alarm after the run at [wakeAt] that ended and whose stored alarm cannot be read, by [alarm] as known. */
    private fun planUnreadAfter(wakeAt: Instant, alarm: Alarm) {
        val current = now().toInstant()
        when {
            alarm.staysOnAfter(wakeAt, current) -> scheduler.schedule(ScheduledRun(alarm.id, nextWake(alarm.withRunOver(), now())))
            // The system alarms of a run that rang are used up. One still set is for a time set meanwhile, which is not
            // known here, and has to stay.
            alarm.repeatDays.isEmpty() && !wakeAt.isAfter(current) -> Unit
            else -> planUnread(alarm, planFromAfter(wakeAt))
        }
    }

    /**
     * Sets the system alarms after a run whose stored alarm cannot be read, by [alarm] as it is known otherwise: for the
     * end of its snooze or pause if it has one, else for its next day, and a one-time alarm is done. Nothing is stored, as
     * that could write an old state or the defaults of [standInAlarm] over the real alarm (smart-sunrise#147).
     */
    private fun planUnread(alarm: Alarm, from: ZonedDateTime = now()) {
        val snoozedUntil = alarm.snoozedUntil?.takeIf { it.isAfter(now().toInstant()) }
        val current = alarm.copy(snoozedUntil = snoozedUntil)
        if (snoozedUntil == null && alarm.repeatDays.isEmpty()) {
            scheduler.cancel(alarm.id)
            return
        }
        schedule(current, nextWake(current, from))
    }

    /**
     * Handles a run that rang out without any reaction. It rings again after the pause as long as its
     * repeats allow it, otherwise it ends like a stopped run. A one-time alarm set anew during the run does not repeat the
     * old time, as the stored alarm has room for one of the two only, and the new time must not get lost. A repeating alarm
     * set for a time before the end of the pause rings at that time instead (smart-sunrise#193).
     *
     * @param startedAs See [onRunDismissed].
     * @return Whether the alarm will ring again. If not, the user has missed this alarm.
     */
    suspend fun onRunUnanswered(id: Long, wakeAt: Instant, startedAs: Alarm? = null): Boolean = planning {
        val read = repository.readForRinging(id)
        val alarm = if (read.isUnreadable) startedAs ?: standInFor(id, wakeAt) else read.alarm ?: return@planning false
        val pauseEnd = now().toInstant().plus(Duration.ofMinutes(alarm.ringing.pauseMinutes.toLong()))
        val comesBeforePauseEnd = alarm.wakeAtAfterRun?.isAfter(pauseEnd) == false
        if ((alarm.repeatDays.isEmpty() || comesBeforePauseEnd) && alarm.staysOnAfter(wakeAt, now().toInstant())) {
            onRunDismissed(id, wakeAt, startedAs)
            return@planning true
        }
        if (!alarm.ringing.repeatsAfter(alarm.unansweredRuns)) {
            onRunDismissed(id, wakeAt, alarm)
            return@planning false
        }

        val paused = alarm.copy(
            snoozedUntil = pauseEnd,
            unansweredRuns = alarm.unansweredRuns + 1,
        )
        if (read.isUnreadable) planUnread(paused) else storeAndPlan(paused, evenUnsaved = true)
        true
    }

    /**
     * Plans the snooze of a run that was just ended. An alarm without a snooze time cannot be snoozed. One that was
     * moved during the run to a time before the end of the snooze rings at that time instead.
     *
     * @param startedAs See [onRunDismissed].
     * @param wakeAt The wake-up time of the run, or null if it is not known. If the clock was set back while it rings, that
     *   time lies ahead once more, and must not count as a new one, which would take the place of the snooze.
     * @return Until when it snoozes if that could not be stored, and otherwise null, as the stored alarm tells it then.
     */
    suspend fun onRunSnoozed(id: Long, startedAs: Alarm? = null, wakeAt: Instant? = null): Instant? = planning {
        val read = repository.readForRinging(id)
        val known = if (read.isUnreadable) startedAs ?: standInFor(id, now().toInstant()) else read.alarm ?: return@planning null
        val alarm = if (known.wakeAtAfterRun == wakeAt) known.copy(wakeAtAfterRun = null) else known
        if (alarm.snoozeMinutes == 0) return@planning null

        val until = NextAlarmCalculator.snoozeUntil(alarm, now().toInstant())
        if (read.isUnreadable) {
            planUnread(alarm.copy(snoozedUntil = until))
            return@planning until
        }
        if (alarm.isSetBeyondRun(now().toInstant()) && alarm.wakeAtAfterRun?.isAfter(until) == false) {
            // Without a snooze, the service ends the run right after this, which has to leave the alarm on.
            storeAndPlan(alarm.copy(snoozedUntil = null, unansweredRuns = 0, snoozeCount = 0), evenUnsaved = true)
            return@planning null
        }
        val isStored = storeAndPlan(
            alarm.copy(
                snoozedUntil = until,
                // The user reacted, so a later unanswered run gets all of its repeats again.
                unansweredRuns = 0,
                snoozeCount = alarm.snoozeCount + 1,
            ),
            evenUnsaved = true,
        )
        if (isStored) null else until
    }

    /**
     * Plans the next regular run of a repeating alarm as soon as its run at [wakeAt] begins, beside the stored plan.
     * The end of the run plans it properly. But if the process dies before that and Android does not bring the run back,
     * no system alarm was left, and the alarm stayed silent on all following days until the app was opened
     * (smart-sunrise#150).
     *
     * The stored wake-up time stays as it is, as a later one would make [de.sununtouch.smartsunrise.domain.RunQueue]
     * drop the run when Android does bring it back.
     *
     * It must not touch [Alarm.wakeAtAfterRun]: the system alarm of a new time can come in while the run of the old time is
     * still on, which has to find that value at its end (smart-sunrise#183).
     */
    suspend fun onRunStarted(id: Long, wakeAt: Instant): Unit = planning {
        val alarm = repository.get(id) ?: return@planning
        val planned = alarm.plannedWakeAt
        // The run has ended or the alarm was changed already, so its system alarm is set.
        if (planned != null && planned != wakeAt && planned.isAfter(now().toInstant())) return@planning
        planFollowUp(alarm, wakeAt)
    }

    /** Sets the system alarm of [alarm] for [wake], and if that is the end of its snooze, the one of the run after it. */
    private fun schedule(alarm: Alarm, wake: ScheduledWake) {
        scheduler.schedule(ScheduledRun(alarm.id, wake))
        if (wake.wakeAt == alarm.snoozedUntil) planFollowUp(alarm, wake.wakeAt)
    }

    /**
     * Plans the first regular run of [alarm] after [wakeAt] as its follow-up. A one-time alarm has none, unless it was set
     * for a time after that, see [Alarm.wakeAtAfterRun]. Any later planning or cancelling of the alarm takes it back.
     */
    private fun planFollowUp(alarm: Alarm, wakeAt: Instant) {
        val current = now()
        val from = maxOf(wakeAt, current.toInstant()).atZone(current.zone)
        if (!alarm.enabled || (alarm.repeatDays.isEmpty() && !alarm.isSetBeyondRun(from.toInstant()))) return
        scheduler.scheduleFollowUp(ScheduledRun(alarm.id, nextWake(alarm.copy(snoozedUntil = null), from)))
    }

    private fun Alarm.hasTimingOf(other: Alarm) = time == other.time && repeatDays == other.repeatDays

    /**
     * Replans all alarms after system alarms were lost or local time changed.
     *
     * This runs after a reboot, an app update, a time change and on every app start. It may run twice
     * in a row and while a run is active, which is safe: planning replaces the existing system alarm,
     * and [de.sununtouch.smartsunrise.domain.RunQueue] ignores a run of an alarm that is already active.
     *
     * With [keepPlannedRuns], a stored run that is still ahead stays as it is, as only the system alarm may have been
     * lost. Planning from now instead brought back a run stopped during its light, which was seen on 2026-11-04: stopped
     * at 06:50 for 07:00, the app was opened at 06:56 and the alarm started again. Only a change of the clock or the
     * time zone plans from now, as the stored moment may no longer be the right one then.
     *
     * An alarm that cannot be planned is logged and does not keep the ones after it from being planned (smart-sunrise#146).
     */
    suspend fun rescheduleAll(keepPlannedRuns: Boolean = true): Unit = planning {
        repository.alarms.first()
            .filter { it.enabled }
            .forEach { alarm ->
                val resolved = alarm.resolveMissedRun()
                val planned = resolved.plannedWakeAt
                val keeps = keepPlannedRuns && resolved.snoozedUntil == null && planned != null &&
                    planned.isAfter(now().toInstant())
                // Just before the stored moment, so that the same run comes out of the calculation again.
                val from = if (keeps) planned.minusMillis(1).atZone(now().zone) else now()
                shielded(TAG, "Could not plan alarm ${alarm.id} again") { storeAndPlan(resolved, from, evenUnsaved = true) }
            }
    }

    /**
     * A run that was due while the device was off must not be lost silently. If it was due recently
     * it rings right away. Otherwise a repeating alarm continues with its regular schedule, and a
     * one-shot alarm turns off instead of ringing unexpectedly on the next day, unless what was missed is a snooze and the
     * alarm got a new time before it.
     */
    private fun Alarm.resolveMissedRun(): Alarm {
        val planned = plannedWakeAt ?: return this
        val currentTime = now().toInstant()
        if (planned.isAfter(currentTime)) return this

        return if (Duration.between(planned, currentTime) <= MISSED_RUN_GRACE) {
            // Reuses the snooze path, as it means the same: ring at this moment, without a sunrise.
            copy(snoozedUntil = currentTime.plus(MISSED_RUN_DELAY))
        } else {
            copy(enabled = repeatDays.isNotEmpty() || isSetBeyondRun(currentTime), snoozedUntil = null, unansweredRuns = 0, snoozeCount = 0)
        }
    }

    /**
     * The wake-up time is stored before the system alarm is set, so that a crash in between can
     * only lead to a run being recovered and never to one being lost.
     *
     * A snooze gets the regular run after it as its follow-up, as it stands in the place of that run, see [onRunStarted].
     *
     * With [evenUnsaved], a write error is only logged and the system alarm is set or taken back all the same.
     *
     * @return Whether the alarm was stored.
     */
    private suspend fun storeAndPlan(alarm: Alarm, from: ZonedDateTime = now(), evenUnsaved: Boolean = false): Boolean {
        val wake = if (alarm.enabled) nextWake(alarm, from) else null
        val updated = alarm.copy(plannedWakeAt = wake?.wakeAt, wakeAtAfterRun = alarm.replannedAfterRun(from))
        val isStored = if (evenUnsaved) {
            savingDatabase("Could not store alarm ${alarm.id}, its system alarm is set all the same") { repository.update(updated) }
        } else {
            repository.update(updated)
            true
        }
        if (wake != null) schedule(updated, wake) else scheduler.cancel(alarm.id)
        return isStored
    }

    /**
     * Runs [block] while no other change of any alarm runs, so that the stored alarms and the system alarms always show
     * the same plan (smart-sunrise#108). The app plans from several threads at once: the replanning after an update in
     * the background, the one of the app start on the main thread, the remote control and the notifications. Two
     * changes that overlapped could set the system alarm in the other order than they stored the alarm, and the last
     * one to set it won: an old wake-up time, which the check for outdated runs then dropped with no system alarm left
     * for the stored one, or a light at the old lead.
     *
     * The lock covers reading the alarm as well, as a change writes the whole alarm back and must not write an old
     * state over a newer one. A change called from within another one, such as [dropNextRun] calling [skipNextRun], runs
     * on in the lock it holds already, as [Mutex] does not count holders. Waiting suspends and never blocks a thread,
     * and the lock is held only for a few database writes, at most those of an [import]. The start of a run takes no lock,
     * so it never waits. The [SystemAlarmScheduler] takes its own lock within this
     * one and never the other way round, so the two cannot wait for each other.
     *
     * Once it holds the lock, a change runs to its end even if its caller is cancelled, such as a view model whose
     * screen closes right after saving (smart-sunrise#142). The database throws at a cancelled caller although the write
     * went through, and the alarm was then stored as on without a system alarm: it stayed silent until the next
     * replanning. The caller still gets its cancellation, only after the change. Waiting for the lock stays
     * cancellable, as nothing is written by then.
     */
    private suspend fun <T> planning(block: suspend () -> T): T =
        if (currentCoroutineContext()[PlanningHeld] != null) {
            block()
        } else {
            val result = PLANNING_LOCK.withLock { withContext(NonCancellable + PlanningHeld) { block() } }
            currentCoroutineContext().ensureActive()
            result
        }

    /**
     * Runs [block] while no other change of any alarm gets in, for a change that depends on the alarm as it is stored
     * right then, such as an undo (smart-sunrise#158). [block] may call the changes of this class.
     */
    suspend fun <T> withoutOtherChanges(block: suspend () -> T): T = planning(block)

    /** Marks a coroutine that holds [PLANNING_LOCK], see [planning]. */
    private object PlanningHeld : CoroutineContext.Element, CoroutineContext.Key<PlanningHeld> {
        override val key: CoroutineContext.Key<*> get() = this
    }

    // The light may only start early from the real time on, as [from] can lie later.
    private fun nextWake(alarm: Alarm, from: ZonedDateTime) =
        NextAlarmCalculator.next(alarm, from, startsNotBefore = now().toInstant())

    private companion object {
        const val TAG = "AlarmController"

        /** One for the whole process, as every instance plans the same alarms, see [planning]. */
        val PLANNING_LOCK = Mutex()

        /** The earliest system alarm while an [import] is not stored yet, far beyond what storing takes. */
        val PLAN_NOT_BEFORE: Duration = Duration.ofMinutes(1)

        /** How late a missed run may still ring. After that it would rather surprise than help. */
        val MISSED_RUN_GRACE: Duration = Duration.ofMinutes(30)

        /** Leaves the system a moment after booting, as the system alarm has to lie in the future. */
        val MISSED_RUN_DELAY: Duration = Duration.ofSeconds(5)
    }
}
