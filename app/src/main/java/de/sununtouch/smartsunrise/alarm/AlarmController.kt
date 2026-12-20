package de.sununtouch.smartsunrise.alarm

import android.database.sqlite.SQLiteException
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.data.savingDatabase
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmLock
import de.sununtouch.smartsunrise.domain.NextAlarmCalculator
import de.sununtouch.smartsunrise.domain.ScheduledRun
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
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
 */
class AlarmController(
    private val repository: AlarmRepository,
    private val scheduler: AlarmScheduler,
    private val runControl: RunControl = RunControl.NONE,
    private val now: () -> ZonedDateTime = ZonedDateTime::now,
) {
    /** Stores a new alarm, plans it if it is enabled and returns its ID. */
    suspend fun create(alarm: Alarm): Long {
        // Stored in one write with its planned time, so that a write error cannot leave an alarm that is on but unplanned.
        val wake = if (alarm.enabled) nextWake(alarm, now()) else null
        val planned = alarm.copy(plannedWakeAt = wake?.wakeAt)
        val id = repository.add(planned)
        AppLog.i(TAG, "Alarm $id created at ${alarm.time}, ${if (alarm.enabled) "on" else "off"}")
        if (wake != null) scheduler.schedule(ScheduledRun(id, wake))
        return id
    }

    /**
     * Switches an alarm on with a newly planned run, or off without one.
     *
     * An alarm that was off plans afresh from now. Switching on an alarm that is on already keeps a run that ended
     * during its light ended, see [NextAlarmCalculator.replanFrom], unless [afresh] asks for planning from now.
     *
     * @param afresh Whether the run plans from now in any case, for an explicit request for this alarm time, such as
     *   "set an alarm for 07:00" from another app, which should ring today even after a run stopped during its light.
     */
    suspend fun setEnabled(id: Long, enabled: Boolean, afresh: Boolean = false) {
        val alarm = repository.get(id) ?: return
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
        storeAndPlan(switched, if (afresh) now() else NextAlarmCalculator.replanFrom(alarm, switched, now()))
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
     */
    suspend fun skipNextRun(id: Long) {
        val alarm = repository.get(id) ?: return
        if (runControl.isRunning(id)) {
            AppLog.i(TAG, "Alarm $id is running, stopping instead of skipping")
            runControl.stop(id)
            return
        }
        val date = NextAlarmCalculator.nextRunDate(alarm, now())
        AppLog.i(TAG, "Alarm $id skips its run on $date")
        val skipping = alarm.copy(snoozedUntil = null, skippedDate = date, unansweredRuns = 0, snoozeCount = 0)
        storeAndPlan(skipping, NextAlarmCalculator.replanFrom(alarm, skipping, now()))
        // A snooze in the dark that waits in the service belongs to the run just called off.
        runControl.abandonSnooze(id)
    }

    /**
     * Calls off the next run from a notification. A repeating alarm only skips it. A one-time alarm has nothing
     * left after that, so it ends like after ringing: it goes away if it is set to, and otherwise switches off.
     */
    suspend fun dropNextRun(id: Long) {
        val alarm = repository.get(id) ?: return
        when {
            alarm.repeatDays.isNotEmpty() -> skipNextRun(id)
            alarm.deleteAfterRinging && alarm.canBeDeleted -> delete(id)
            else -> setEnabled(id, false)
        }
    }

    /** Only stores the lock, as it changes nothing about when the alarm rings. */
    suspend fun setLock(id: Long, lock: AlarmLock) {
        val alarm = repository.get(id) ?: return
        AppLog.i(TAG, "Alarm $id locked as $lock")
        repository.update(alarm.copy(lock = lock))
    }

    /** Takes back a skipped run, so that the alarm rings on that day after all, but not a run that ended during its light. */
    suspend fun cancelSkip(id: Long) {
        val alarm = repository.get(id) ?: return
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
     */
    suspend fun restore(alarm: Alarm) {
        AppLog.i(TAG, "Alarm ${alarm.id} restored")
        val stored = repository.get(alarm.id)
        val current = now()
        val endedRun = stored
            ?.takeIf { it.time == alarm.time && it.repeatDays == alarm.repeatDays }
            ?.let { NextAlarmCalculator.endedRun(it, current) }
            ?: NextAlarmCalculator.endedRun(alarm, current)
        val wake = if (alarm.enabled) nextWake(alarm, endedRun?.atZone(current.zone) ?: current) else null
        val restored = alarm.copy(plannedWakeAt = wake?.wakeAt)
        if (stored == null) repository.restore(restored) else repository.update(restored)
        if (wake != null) scheduler.schedule(ScheduledRun(alarm.id, wake)) else scheduler.cancel(alarm.id)
    }

    /**
     * Stores the changed [alarm] and replans it. A new time or new days plan from now, any other change keeps a run that
     * ended during its light ended, see [NextAlarmCalculator.replanFrom].
     */
    suspend fun update(alarm: Alarm) {
        AppLog.i(TAG, "Alarm ${alarm.id} changed: ${alarm.time}, days ${alarm.repeatDays.size}, ${if (alarm.enabled) "on" else "off"}")
        val changed = alarm.copy(snoozedUntil = null, unansweredRuns = 0, snoozeCount = 0)
        val from = repository.get(alarm.id)?.let { stored -> NextAlarmCalculator.replanFrom(stored, changed, now()) } ?: now()
        storeAndPlan(changed, from)
        // A snooze waiting in the service belongs to the old state, and stopping it would settle the new one.
        runControl.abandonSnooze(alarm.id)
    }

    /**
     * Takes the planned run back first, so that no system alarm can come in for an alarm that is gone. A locked alarm
     * stays, whatever asked for it.
     */
    suspend fun delete(id: Long) {
        if (repository.get(id)?.canBeDeleted == false) {
            AppLog.i(TAG, "Alarm $id is locked and stays")
            return
        }
        AppLog.i(TAG, "Alarm $id deleted")
        remove(id)
    }

    /**
     * Deletes an alarm whatever its lock, for replacing all alarms with those of a backup, which the user confirmed as a
     * whole. Its planned run is taken back like in [delete].
     */
    suspend fun deleteIgnoringLock(id: Long) {
        AppLog.i(TAG, "Alarm $id deleted, lock ignored")
        remove(id)
    }

    private suspend fun remove(id: Long) {
        val alarm = repository.get(id)
        scheduler.cancel(id)
        try {
            repository.delete(id)
        } catch (e: SQLiteException) {
            // The alarm stays, so its run has to stay planned as well.
            val planned = alarm?.plannedWakeAt
            if (alarm != null && alarm.enabled && planned != null && planned.isAfter(now().toInstant())) {
                scheduler.schedule(ScheduledRun(id, nextWake(alarm, planned.minusMillis(1).atZone(now().zone))))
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
     */
    suspend fun onRunDismissed(id: Long, wakeAt: Instant) {
        val alarm = repository.get(id) ?: return
        if (alarm.deleteAfterRinging && alarm.repeatDays.isEmpty() && alarm.canBeDeleted) {
            savingDatabase("Could not delete alarm $id after ringing") { delete(id) }
            return
        }

        val currentTime = now()
        val planFrom = if (wakeAt.isAfter(currentTime.toInstant())) {
            wakeAt.atZone(currentTime.zone)
        } else {
            currentTime
        }
        storeAndPlan(
            alarm.copy(
                enabled = alarm.enabled && alarm.repeatDays.isNotEmpty(),
                snoozedUntil = null,
                unansweredRuns = 0,
                snoozeCount = 0,
            ),
            planFrom,
            evenUnsaved = true,
        )
    }

    /**
     * Handles a run that rang out without any reaction. It rings again after the pause as long as its
     * repeats allow it, otherwise it ends like a stopped run.
     *
     * @return Whether the alarm will ring again. If not, the user has missed this alarm.
     */
    suspend fun onRunUnanswered(id: Long, wakeAt: Instant): Boolean {
        val alarm = repository.get(id) ?: return false
        if (!alarm.ringing.repeatsAfter(alarm.unansweredRuns)) {
            onRunDismissed(id, wakeAt)
            return false
        }

        val pause = Duration.ofMinutes(alarm.ringing.pauseMinutes.toLong())
        storeAndPlan(
            alarm.copy(
                snoozedUntil = now().toInstant().plus(pause),
                unansweredRuns = alarm.unansweredRuns + 1,
            ),
            evenUnsaved = true,
        )
        return true
    }

    /**
     * Plans the snooze of a run that was just ended. An alarm without a snooze time cannot be snoozed.
     *
     * @return Until when it snoozes if that could not be stored, and otherwise null, as the stored alarm tells it then.
     */
    suspend fun onRunSnoozed(id: Long): Instant? {
        val alarm = repository.get(id) ?: return null
        if (alarm.snoozeMinutes == 0) return null

        val until = NextAlarmCalculator.snoozeUntil(alarm, now().toInstant())
        val isStored = storeAndPlan(
            alarm.copy(
                snoozedUntil = until,
                // The user reacted, so a later unanswered run gets all of its repeats again.
                unansweredRuns = 0,
                snoozeCount = alarm.snoozeCount + 1,
            ),
            evenUnsaved = true,
        )
        return if (isStored) null else until
    }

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
     */
    suspend fun rescheduleAll(keepPlannedRuns: Boolean = true) {
        repository.alarms.first()
            .filter { it.enabled }
            .forEach { alarm ->
                val resolved = alarm.resolveMissedRun()
                val planned = resolved.plannedWakeAt
                val keeps = keepPlannedRuns && resolved.snoozedUntil == null && planned != null &&
                    planned.isAfter(now().toInstant())
                // Just before the stored moment, so that the same run comes out of the calculation again.
                val from = if (keeps) planned.minusMillis(1).atZone(now().zone) else now()
                storeAndPlan(resolved, from, evenUnsaved = true)
            }
    }

    /**
     * A run that was due while the device was off must not be lost silently. If it was due recently
     * it rings right away. Otherwise a repeating alarm continues with its regular schedule, and a
     * one-shot alarm turns off instead of ringing unexpectedly on the next day.
     */
    private fun Alarm.resolveMissedRun(): Alarm {
        val planned = plannedWakeAt ?: return this
        val currentTime = now().toInstant()
        if (planned.isAfter(currentTime)) return this

        return if (Duration.between(planned, currentTime) <= MISSED_RUN_GRACE) {
            // Reuses the snooze path, as it means the same: ring at this moment, without a sunrise.
            copy(snoozedUntil = currentTime.plus(MISSED_RUN_DELAY))
        } else {
            copy(enabled = repeatDays.isNotEmpty(), snoozedUntil = null, unansweredRuns = 0, snoozeCount = 0)
        }
    }

    /**
     * The wake-up time is stored before the system alarm is set, so that a crash in between can
     * only lead to a run being recovered and never to one being lost.
     *
     * With [evenUnsaved], a write error is only logged and the system alarm is set or taken back all the same.
     *
     * @return Whether the alarm was stored.
     */
    private suspend fun storeAndPlan(alarm: Alarm, from: ZonedDateTime = now(), evenUnsaved: Boolean = false): Boolean {
        val wake = if (alarm.enabled) nextWake(alarm, from) else null
        val updated = alarm.copy(plannedWakeAt = wake?.wakeAt)
        val isStored = if (evenUnsaved) {
            savingDatabase("Could not store alarm ${alarm.id}, its system alarm is set all the same") { repository.update(updated) }
        } else {
            repository.update(updated)
            true
        }
        if (wake != null) scheduler.schedule(ScheduledRun(updated.id, wake)) else scheduler.cancel(alarm.id)
        return isStored
    }

    // The light may only start early from the real time on, as [from] can lie later.
    private fun nextWake(alarm: Alarm, from: ZonedDateTime) =
        NextAlarmCalculator.next(alarm, from, startsNotBefore = now().toInstant())

    private companion object {
        const val TAG = "AlarmController"

        /** How late a missed run may still ring. After that it would rather surprise than help. */
        val MISSED_RUN_GRACE: Duration = Duration.ofMinutes(30)

        /** Leaves the system a moment after booting, as the system alarm has to lie in the future. */
        val MISSED_RUN_DELAY: Duration = Duration.ofSeconds(5)
    }
}
