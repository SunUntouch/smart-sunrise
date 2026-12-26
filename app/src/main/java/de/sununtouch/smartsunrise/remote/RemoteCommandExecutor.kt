package de.sununtouch.smartsunrise.remote

import de.sununtouch.smartsunrise.alarm.AlarmController
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmLock
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.GuardWindow
import de.sununtouch.smartsunrise.domain.NextAlarmCalculator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.Locale

/**
 * Runs the commands of the remote control (smart-sunrise#4), see `docs/remote-protocol.md`.
 *
 * Each command passes these checks in order, and the first that fails refuses it without changing anything:
 * 1. it can be read ([RefusalReason.INVALID]);
 * 2. it was not issued more than [MAX_CLOCK_SKEW] ahead of the clock of the phone ([RefusalReason.CLOCK_SKEW]), and
 *    it has not expired ([RefusalReason.EXPIRED]);
 * 3. its ID was not seen in the last 24 hours ([RefusalReason.REPLAY]);
 * 4. its group is switched on in [AppSettings] ([RefusalReason.GROUP_DISABLED]);
 * 5. at most [MAX_CHANGES_PER_HOUR] changing commands in the sliding hour ([RefusalReason.RATE_LIMITED]);
 * 6. the alarm exists ([RefusalReason.UNKNOWN_ALARM]);
 * 7. the alarm is not locked ([RefusalReason.LOCKED]), there is a run to skip ([RefusalReason.ALARM_OFF],
 *    [RefusalReason.ONE_TIME]), and the run it means is not over ([RefusalReason.NOT_RUNNING], [RefusalReason.RUN_PASSED])
 *    and in a phase that the command fits ([RefusalReason.ALREADY_SNOOZING], [RefusalReason.CANNOT_SNOOZE],
 *    [RefusalReason.NO_LIGHT]);
 * 8. it weakens no run that is close or in progress, see [needsTap], or it waits for a tap on the phone
 *    ([RemoteStatus.WAITING_FOR_PHONE]);
 * 9. it runs through the [AlarmController], or the [RemoteRunPort] for the run in progress.
 *
 * `command.status` reads the latest outcome of an earlier command from the log, so that the server learns what became
 * of one that waited for a tap: approved, [RefusalReason.REJECTED] or [RefusalReason.APPROVAL_TIMEOUT].
 *
 * Every error leaves the alarm as it is, and nothing is retried. Each command and its outcome goes into the log of
 * [store].
 *
 * @param settings Reads the current settings.
 * @param onDecided Called with the ID of a waiting command once it was approved or rejected on the phone, for the
 *   broadcast to the bridge ([RemoteBridgeNotifier.notifyConfirmed]). It must not throw.
 * @param onChanged Hears of each change that can be undone, for the notification with "Undo". It runs inside the lock
 * of the executor and must not call back into it; an exception in it is logged and changes nothing.
 * @param now The current time, in the zone of the phone.
 */
class RemoteCommandExecutor(
    private val controller: AlarmController,
    private val repository: AlarmRepository,
    private val runPort: RemoteRunPort,
    private val store: RemoteStateStore,
    private val settings: suspend () -> AppSettings,
    private val onDecided: suspend (String) -> Unit = {},
    private val onChanged: suspend (RemoteChange) -> Unit = {},
    private val now: () -> ZonedDateTime = ZonedDateTime::now,
) {
    private val lock = Mutex()

    private val mutablePending = MutableStateFlow(store.pending.toList())

    /** The commands that wait for a tap on the phone, for the notification that asks for it. */
    val pendingApprovals: StateFlow<List<PendingApproval>> = mutablePending.asStateFlow()

    /** Reads [text] as a command, checks it and runs it. Never throws, apart from cancellation. */
    suspend fun execute(text: String): RemoteResult = lock.withLock {
        prune()
        val parsed = RemoteJson.parseCommand(text)
        val result = when (parsed) {
            is ParsedCommand.Invalid -> refused(parsed.id, RefusalReason.INVALID)
            is ParsedCommand.Valid -> try {
                checkAndRun(parsed.command)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Reading the settings or the alarm failed before anything changed.
                AppLog.e(TAG, "Command ${parsed.command.id} could not be checked", e)
                RemoteResult(parsed.command.id, RemoteStatus.FAILED)
            }
        }
        when (parsed) {
            is ParsedCommand.Invalid -> log(result, client = "", parsed.op)
            is ParsedCommand.Valid -> log(result, parsed.command.client, parsed.command.op.wire)
        }
        store.save()
        result
    }

    private suspend fun checkAndRun(command: RemoteCommand): RemoteResult {
        val nowMillis = now().toInstant().toEpochMilli()
        if (command.issuedAt > nowMillis + MAX_CLOCK_SKEW.toMillis()) return refused(command.id, RefusalReason.CLOCK_SKEW)
        if (command.expiresAt < nowMillis) return refused(command.id, RefusalReason.EXPIRED)
        if (command.id in store.seen) return refused(command.id, RefusalReason.REPLAY)
        // Remembered before any further check, so that a refused command cannot come back once the reason is gone.
        store.seen[command.id] = nowMillis

        val current = settings()
        if (!current.isRemoteGroupEnabled(command.op.group)) return refused(command.id, RefusalReason.GROUP_DISABLED)
        if (command.op == RemoteOp.STATE_SNAPSHOT) return done(command.id)
        if (command.op == RemoteOp.COMMAND_STATUS) return status(command)
        if (store.changes.size >= MAX_CHANGES_PER_HOUR) return refused(command.id, RefusalReason.RATE_LIMITED)
        store.changes += nowMillis

        val before = command.alarmId?.let { repository.get(it) }
        checkAlarm(command, before)?.let { return it }
        if (command.op == RemoteOp.ALARM_SKIP_NEXT && before != null && hasRungSince(before, command.issuedAt)) {
            return refused(command.id, RefusalReason.RUN_PASSED)
        }

        if (needsTap(command, before, current)) {
            store.pending += PendingApproval(command, nowMillis + APPROVAL_VALIDITY.toMillis(), meantRunDate(command, before))
            mutablePending.value = store.pending.toList()
            AppLog.i(TAG, "Command ${command.id} waits for a tap on the phone")
            return RemoteResult(command.id, RemoteStatus.WAITING_FOR_PHONE, snapshot = snapshotOrNull())
        }
        return run(command, before)
    }

    /** Steps 6 and 7 apart from [RefusalReason.RUN_PASSED], for a command that arrives and again once it is allowed. */
    private fun checkAlarm(command: RemoteCommand, before: Alarm?): RemoteResult? = when {
        command.alarmId == null -> null
        before == null -> RefusalReason.UNKNOWN_ALARM
        before.lock != AlarmLock.NONE -> RefusalReason.LOCKED
        command.op == RemoteOp.ALARM_SKIP_NEXT -> checkSkip(before)
        command.op.group == 4 -> checkRun(command.op, before)
        else -> null
    }?.let { refused(command.id, it) }

    /** Why the next run of [alarm] cannot be skipped, or null. */
    private fun checkSkip(alarm: Alarm): RefusalReason? = when {
        !alarm.enabled -> RefusalReason.ALARM_OFF
        // A skipped day would only move it to the next one, where nobody expects it (smart-sunrise#157).
        alarm.repeatDays.isEmpty() -> RefusalReason.ONE_TIME
        else -> null
    }

    /** Why [op] cannot reach a run of [alarm], or null. */
    private fun checkRun(op: RemoteOp, alarm: Alarm): RefusalReason? {
        // Like RunQueue.isStopFor: a command for another alarm must never reach the run that follows.
        val run = runPort.currentRun()?.takeIf { it.alarmId == alarm.id }
        return if (run == null) RefusalReason.NOT_RUNNING else checkPhase(op, alarm, run)
    }

    /** Why [op] would do nothing in the phase of [run], as the service then ignores it (smart-sunrise#161), or null. */
    private fun checkPhase(op: RemoteOp, alarm: Alarm, run: CurrentRun): RefusalReason? = when (op) {
        RemoteOp.RUN_SNOOZE -> when (phaseOf(alarm, run)) {
            CurrentRun.SNOOZED -> RefusalReason.ALREADY_SNOOZING
            // Before the ringing, a snooze would end the run and could ring later than the alarm time (smart-sunrise#160).
            CurrentRun.LIGHT -> RefusalReason.CANNOT_SNOOZE
            else -> RefusalReason.CANNOT_SNOOZE.takeIf { !alarm.canSnooze || !run.canSnooze }
        }
        RemoteOp.RUN_END_LIGHT -> RefusalReason.NO_LIGHT.takeIf { !run.canEndLight }
        else -> null
    }

    /**
     * Whether [command] waits for a tap on the phone:
     * - a change inside the [GuardWindow] that weakens the alarm;
     * - a change that silences a run in progress: skipping, switching off or deleting its alarm, and any change that
     *   ends its snooze. That is what group 4 is for, so without group 4 it waits even with the window off
     *   (smart-sunrise#154);
     * - `run.stop` before the ringing while the window is on, as it calls off the whole run (smart-sunrise#160).
     */
    private fun needsTap(command: RemoteCommand, before: Alarm?, current: AppSettings): Boolean {
        val isGuardOn = GuardWindow.sanitize(current.remoteGuardHours) != GuardWindow.OFF
        val phase = before?.let(::phaseOf)
        if (command.op.group == 4) return command.op == RemoteOp.RUN_STOP && isGuardOn && phase == CurrentRun.LIGHT
        val after = after(command, before)
        val earlierStates = store.undo.filter { it.alarmId == command.alarmId }.mapNotNull { it.previous }
        if (GuardWindow.needsApproval(before, after, now(), current.remoteGuardHours, earlierStates)) return true
        val silencesRun = phase != null && command.op in CALLING_OFF ||
            phase == CurrentRun.SNOOZED && GuardWindow.isWeakening(before, after, now())
        return silencesRun && (isGuardOn || !current.isRemoteGroupEnabled(4))
    }

    /** The phase of the run of [alarm] in progress, or null without one. A snooze that only waits as a system alarm counts. */
    private fun phaseOf(alarm: Alarm, run: CurrentRun? = runPort.currentRun()): String? {
        val isSnoozing = alarm.snoozedUntil?.isAfter(now().toInstant()) == true
        val phase = run?.takeIf { it.alarmId == alarm.id }?.phase
        return if (isSnoozing && phase != CurrentRun.RINGING) CurrentRun.SNOOZED else phase
    }

    /** Whether a run of [alarm] came and ended after [issuedAt], which a command to skip the next run then meant. */
    private fun hasRungSince(alarm: Alarm, issuedAt: Long): Boolean {
        if (phaseOf(alarm) != null) return false
        val current = now()
        // The stored plan has moved on by now, so only the time and the days tell what was next.
        val regular = alarm.copy(snoozedUntil = null, skippedDate = null)
        val meant = NextAlarmCalculator.next(regular, Instant.ofEpochMilli(issuedAt).atZone(current.zone)).wakeAt
        return !meant.isAfter(current.toInstant())
    }

    /** The day of the run that skipping [alarm] means now, or null for the run in progress and for other commands. */
    private fun meantRunDate(command: RemoteCommand, alarm: Alarm?): LocalDate? =
        alarm?.takeIf { command.op == RemoteOp.ALARM_SKIP_NEXT && phaseOf(it) == null }
            ?.let { NextAlarmCalculator.nextRunDate(it, now()) }

    /** What the alarm looks like after [command], for the [GuardWindow]; null when it is gone. */
    private fun after(command: RemoteCommand, before: Alarm?): Alarm? {
        if (before == null) return null
        return when (command.op) {
            RemoteOp.ALARM_ENABLE -> before.copy(enabled = true, snoozedUntil = null, skippedDate = null)
            RemoteOp.ALARM_DISABLE -> before.copy(enabled = false)
            // Like AlarmController.skipNextRun.
            RemoteOp.ALARM_SKIP_NEXT ->
                if (phaseOf(before) == CurrentRun.SNOOZED && before.repeatDays.isNotEmpty()) {
                    before.copy(snoozedUntil = null)
                } else {
                    before.copy(snoozedUntil = null, skippedDate = NextAlarmCalculator.nextRunDate(before, now()))
                }
            RemoteOp.ALARM_CANCEL_SKIP -> before.copy(skippedDate = null)
            RemoteOp.ALARM_UPDATE -> merged(before, command.fields).copy(snoozedUntil = null)
            RemoteOp.ALARM_DELETE -> null
            else -> before
        }
    }

    /** Step 9: runs the command and keeps what is needed to undo it. */
    private suspend fun run(command: RemoteCommand, before: Alarm?): RemoteResult = try {
        val alarmId = command.alarmId ?: 0L
        val status = when (command.op) {
            RemoteOp.STATE_SNAPSHOT, RemoteOp.COMMAND_STATUS -> RemoteStatus.DONE
            RemoteOp.ALARM_ENABLE -> change(command, alarmId) { controller.setEnabled(alarmId, true) }
            RemoteOp.ALARM_DISABLE -> change(command, alarmId) { controller.setEnabled(alarmId, false) }
            RemoteOp.ALARM_SKIP_NEXT -> change(command, alarmId) { controller.skipNextRun(alarmId, onlySnooze = true) }
            RemoteOp.ALARM_CANCEL_SKIP -> change(command, alarmId) { controller.cancelSkip(alarmId) }
            // Onto the alarm as stored when its turn comes, so that a skip or a switch in the meantime stays (smart-sunrise#110).
            RemoteOp.ALARM_UPDATE -> change(command, alarmId) { controller.update(alarmId) { merged(it, command.fields) } }
            RemoteOp.ALARM_DELETE -> change(command, alarmId) { controller.delete(alarmId) }
            RemoteOp.ALARM_CREATE -> {
                val entry = controller.withoutOtherChanges {
                    undoEntry(command, controller.create(created(command.fields)), previous = null)
                }
                keep(command, entry, runDate = null)
            }
            RemoteOp.RUN_SNOOZE -> if (runPort.snooze(alarmId)) RemoteStatus.DONE else RemoteStatus.FAILED
            RemoteOp.RUN_END_LIGHT -> if (runPort.endLight(alarmId)) RemoteStatus.DONE else RemoteStatus.FAILED
            RemoteOp.RUN_STOP -> when {
                // Read before the stop, which may end the run at once.
                needsTask(before) -> if (runPort.stop(alarmId)) RemoteStatus.TASK_ON_PHONE else RemoteStatus.FAILED
                runPort.stop(alarmId) -> RemoteStatus.DONE
                else -> RemoteStatus.FAILED
            }
        } ?: return refused(command.id, RefusalReason.UNKNOWN_ALARM)
        AppLog.i(TAG, "Command ${command.id} ${command.op.wire}: ${status.wire}")
        RemoteResult(command.id, status, snapshot = snapshotOrNull())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // The AlarmController leaves the alarm as it was when a write fails.
        AppLog.e(TAG, "Command ${command.id} ${command.op.wire} failed", e)
        RemoteResult(command.id, RemoteStatus.FAILED, snapshot = snapshotOrNull())
    }

    /**
     * Runs [action] on the alarm [alarmId] and keeps what an undo needs, only if the action went through. The alarm is read
     * right before and right after it, with no other change in between: one from the phone since the checks belongs to
     * the previous state, and one after it must show as a change to an undo (smart-sunrise#158). What the service writes at
     * the end of a run that the command stops comes after it as well, see [UndoEntry.stoppedRunAt].
     *
     * @return The status, or null when the alarm is gone by now.
     */
    private suspend fun change(command: RemoteCommand, alarmId: Long, action: suspend () -> Unit): RemoteStatus? {
        var runDate: LocalDate? = null
        val entry = controller.withoutOtherChanges {
            repository.get(alarmId)?.let { previous ->
                val stoppedRunAt = previous.plannedWakeAt.takeIf { stopsRun(command.op, previous) }
                runDate = skippedRunDate(command, previous)
                action()
                undoEntry(command, alarmId, previous, stoppedRunAt)
            }
        }
        return entry?.let { keep(command, it, runDate) }
    }

    /** Whether [op] stops a run of [alarm] in progress right away. With a task, the run goes on until someone solves it. */
    private fun stopsRun(op: RemoteOp, alarm: Alarm): Boolean =
        op in CALLING_OFF && runPort.currentRun()?.alarmId == alarm.id && !needsTask(alarm)

    /**
     * Whether stopping the run of [alarm] in progress needs a task. The service goes by the task that the run began with,
     * which may have been switched on or off since (smart-sunrise#161).
     */
    private fun needsTask(alarm: Alarm?): Boolean =
        runPort.currentRun()?.takeIf { it.alarmId == alarm?.id }?.needsTask ?: (alarm?.dismissTask?.isEnabled == true)

    /** The day of the run of [alarm] that [command] skips, also for the run in progress; null for other commands. */
    private fun skippedRunDate(command: RemoteCommand, alarm: Alarm): LocalDate? {
        if (command.op != RemoteOp.ALARM_SKIP_NEXT) return null
        val today = now().toLocalDate()
        val running = alarm.plannedWakeAt?.atZone(now().zone)?.toLocalDate()
        return meantRunDate(command, alarm) ?: running?.takeIf { it.isAfter(today) } ?: today
    }

    /**
     * What an undo of [command] needs, with the alarm as the command leaves it. If that cannot be read, the change stays for
     * good.
     */
    private suspend fun undoEntry(
        command: RemoteCommand,
        alarmId: Long,
        previous: Alarm?,
        stoppedRunAt: Instant? = null,
    ): UndoEntry = try {
        val stored = repository.get(alarmId)
        // Skipping only stopped the run, whose snooze the service has yet to take out.
        val endsSnooze = stoppedRunAt != null && stored?.snoozedUntil?.isAfter(now().toInstant()) == true
        val after = if (endsSnooze) stored.copy(snoozedUntil = null, unansweredRuns = 0, snoozeCount = 0) else stored
        UndoEntry(command.id, alarmId, previous, undoLimit(previous ?: after), after, stoppedRunAt = stoppedRunAt)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.w(TAG, "Could not read alarm $alarmId after command ${command.id}, which cannot be undone", e)
        UndoEntry(command.id, alarmId, previous, undoLimit(previous), after = null, isAfterKnown = false)
    }

    /** Keeps [entry] for an undo and hands the change to [onChanged]. Never throws, apart from cancellation. */
    private suspend fun keep(command: RemoteCommand, entry: UndoEntry, runDate: LocalDate?): RemoteStatus {
        store.undo += entry
        try {
            onChanged(RemoteChange(command.id, command.client, command.op, entry.previous, entry.after, entry.validUntil, runDate))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Could not tell about command ${command.id}", e)
        }
        return RemoteStatus.DONE
    }

    /** Until the next run of [alarm], at most [UNDO_VALIDITY] from now. */
    private fun undoLimit(alarm: Alarm?): Long {
        val latest = now().toInstant().toEpochMilli() + UNDO_VALIDITY.toMillis()
        val next = GuardWindow.nextRun(alarm, now())?.toEpochMilli() ?: return latest
        return minOf(next, latest)
    }

    /**
     * Runs the waiting command [commandId] after the tap on the phone. Group, alarm and lock are checked again, as
     * they may have changed in the meantime, and so is whether the run to skip is still to come or in progress
     * (smart-sunrise#156).
     *
     * @return The result, or null when no such command waits (any more).
     */
    suspend fun approve(commandId: String): RemoteResult? = lock.withLock {
        prune()
        val approval = store.pending.firstOrNull { it.command.id == commandId } ?: return@withLock null
        removePending(commandId)
        val command = approval.command
        val result = try {
            val before = command.alarmId?.let { repository.get(it) }
            when {
                !settings().isRemoteGroupEnabled(command.op.group) -> refused(command.id, RefusalReason.GROUP_DISABLED)
                else -> checkAlarm(command, before)
                    ?: refused(command.id, RefusalReason.RUN_PASSED).takeIf { before != null && isRunOver(approval, before) }
                    ?: run(command, before)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e(TAG, "Approved command $commandId could not be checked", e)
            RemoteResult(command.id, RemoteStatus.FAILED)
        }
        log(result, command.client, command.op.wire)
        store.save()
        onDecided(commandId)
        result
    }

    /** Whether [approval] waited to skip a run of [alarm] that is over by now. */
    private fun isRunOver(approval: PendingApproval, alarm: Alarm): Boolean =
        approval.command.op == RemoteOp.ALARM_SKIP_NEXT && phaseOf(alarm) == null &&
            meantRunDate(approval.command, alarm) != approval.runDate

    /**
     * Drops the waiting command [commandId], which then never runs.
     *
     * @return Whether such a command waited.
     */
    suspend fun reject(commandId: String): Boolean = lock.withLock {
        prune()
        val approval = store.pending.firstOrNull { it.command.id == commandId } ?: return@withLock false
        removePending(commandId)
        log(RemoteResult(commandId, RemoteStatus.REFUSED, RefusalReason.REJECTED), approval.command.client, approval.command.op.wire)
        store.save()
        onDecided(commandId)
        true
    }

    private fun removePending(commandId: String) {
        store.pending.removeAll { it.command.id == commandId }
        mutablePending.value = store.pending.toList()
    }

    /**
     * Puts the alarm that the command [commandId] changed back exactly as it was before: the previous state of an
     * alarm that was switched, skipped, changed or deleted, and a created alarm goes away. Possible until the next run
     * of the alarm, at most 24 hours.
     *
     * Only while the alarm is as the command left it: a later change on the phone or by another command would be lost
     * without a word, such as an earlier time or a lock (smart-sunrise#158). So several commands are undone in the reverse
     * order. What the app writes by itself ([withoutRuns]) is no change and stays as it is now, above all a snooze that
     * is still to ring.
     */
    suspend fun undo(commandId: String): UndoResult = lock.withLock {
        prune()
        val entry = store.undo.firstOrNull { it.commandId == commandId } ?: return@withLock UndoResult.FAILED
        try {
            val result = controller.withoutOtherChanges { undo(entry) }
            if (result == UndoResult.UNDONE) store.undo.remove(entry)
            AppLog.i(TAG, "Undo of command $commandId: $result")
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e(TAG, "Could not undo command $commandId", e)
            UndoResult.FAILED
        } finally {
            store.save()
        }
    }

    private suspend fun undo(entry: UndoEntry): UndoResult {
        if (!entry.isAfterKnown) return UndoResult.FAILED
        val stored = repository.get(entry.alarmId)
        val today = now().toLocalDate()
        // A one-time alarm may go away with its run, which the command stopped.
        val isGoneWithItsRun = stored == null && entry.stoppedRunAt != null && entry.after?.isGoneAfterItsRun == true
        if (stored?.withoutRuns(today) != entry.after?.withoutRuns(today) && !isGoneWithItsRun) return UndoResult.CHANGED_SINCE
        val previous = entry.previous
        when {
            previous == null -> controller.delete(entry.alarmId)
            stored == null || entry.after == null -> controller.restore(previous)
            // The app works the planned run out again, by the previous one if a run has ended during its light.
            else -> controller.restore(
                previous.withChangesOf(base = entry.after, edited = stored).copy(plannedWakeAt = previous.plannedWakeAt),
                afresh = entry.stoppedRunAt?.isAfter(now().toInstant()) == true,
            )
        }
        return UndoResult.UNDONE
    }

    /** Whether the operations of [group], 1 to 4, are switched on in the settings now. */
    suspend fun isRemoteGroupEnabled(group: Int): Boolean = settings().isRemoteGroupEnabled(group)

    /** The commands handled last, oldest first. */
    fun log(): List<RemoteLogEntry> = store.log()

    /** The state of all alarms now, as `state.snapshot` returns it. */
    suspend fun snapshot(): RemoteSnapshot {
        val current = now()
        val alarms = repository.alarms.first().map { alarm ->
            // The planned run, like the alarm list shows it, so that a run stopped during its light is not named again.
            val next = NextAlarmCalculator.nextPlanned(alarm, current)
            SnapshotAlarm(
                id = alarm.id,
                name = alarm.name,
                time = String.format(Locale.ROOT, "%02d:%02d", alarm.time.hour, alarm.time.minute),
                days = alarm.repeatDays.map { it.value }.sorted(),
                enabled = alarm.enabled,
                skippedDate = alarm.skippedDate?.toString(),
                lock = alarm.lock.name,
                leadMinutes = alarm.screenLight.leadMinutes,
                light = alarm.screenLight.enabled,
                hasTask = alarm.dismissTask.isEnabled,
                nextRun = next?.let { SnapshotNextRun(it.screenStartAt?.toEpochMilli(), it.wakeAt.toEpochMilli()) },
            )
        }
        val run = runPort.currentRun()?.let { running ->
            val alarm = repository.get(running.alarmId)
            SnapshotRun(
                alarmId = running.alarmId,
                phase = alarm?.let(::phaseOf) ?: running.phase,
                snoozeCount = alarm?.snoozeCount ?: 0,
                snoozeUntil = alarm?.snoozedUntil?.toEpochMilli(),
                taskRequired = running.needsTask ?: (alarm?.dismissTask?.isEnabled == true),
            )
        }
        return RemoteSnapshot(alarms, run, current.toInstant().toEpochMilli())
    }

    private suspend fun snapshotOrNull(): RemoteSnapshot? = try {
        snapshot()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.w(TAG, "Could not read the state for the answer", e)
        null
    }

    private suspend fun done(id: String) = RemoteResult(id, RemoteStatus.DONE, snapshot = snapshotOrNull())

    /**
     * Answers `command.status`: the latest entry of the log for the command asked about. A replay carries the same ID
     * but says nothing about the command itself, so it is passed over.
     */
    private suspend fun status(command: RemoteCommand): RemoteResult {
        val entry = store.log().lastOrNull { it.commandId == command.targetId && it.reason != RefusalReason.REPLAY }
            ?: return refused(command.id, RefusalReason.UNKNOWN_COMMAND)
        val outcome = CommandOutcome(entry.commandId, entry.status, entry.reason, entry.at)
        return RemoteResult(command.id, RemoteStatus.DONE, snapshot = snapshotOrNull(), outcome = outcome)
    }

    private fun refused(id: String, reason: RefusalReason) = RemoteResult(id, RemoteStatus.REFUSED, reason)

    private fun log(result: RemoteResult, client: String, op: String) {
        store.appendLog(
            RemoteLogEntry(now().toInstant().toEpochMilli(), result.id, client, op, result.status, result.reason),
        )
    }

    /** Forgets what is over: seen IDs after 24 hours, the rate limit after an hour, old undo data and approvals. */
    private fun prune() {
        val nowMillis = now().toInstant().toEpochMilli()
        store.seen.entries.removeAll { it.value <= nowMillis - SEEN_MEMORY.toMillis() }
        store.changes.removeAll { it <= nowMillis - RATE_WINDOW.toMillis() }
        store.undo.removeAll { it.validUntil <= nowMillis }
        val timedOut = store.pending.filter { it.validUntil <= nowMillis }
        if (timedOut.isEmpty()) return
        store.pending.removeAll(timedOut)
        mutablePending.value = store.pending.toList()
        timedOut.forEach { approval ->
            // Logged, so that command.status can tell the server that nobody tapped.
            AppLog.i(TAG, "Command ${approval.command.id} got no tap and is dropped")
            store.appendLog(
                RemoteLogEntry(
                    approval.validUntil,
                    approval.command.id,
                    approval.command.client,
                    approval.command.op.wire,
                    RemoteStatus.REFUSED,
                    RefusalReason.APPROVAL_TIMEOUT,
                ),
            )
        }
        store.save()
    }

    companion object {
        private const val TAG = "RemoteCommandExecutor"

        /** The operations that stop a run in progress of their alarm. */
        private val CALLING_OFF = setOf(RemoteOp.ALARM_DISABLE, RemoteOp.ALARM_SKIP_NEXT, RemoteOp.ALARM_DELETE)

        /** How far `issuedAt` may lie ahead of the clock of the phone before a command is refused. */
        val MAX_CLOCK_SKEW: Duration = Duration.ofMinutes(2)

        /** How many changing commands the sliding [RATE_WINDOW] allows. Reading does not count. */
        const val MAX_CHANGES_PER_HOUR = 20

        /** The sliding window of the rate limit. */
        val RATE_WINDOW: Duration = Duration.ofHours(1)

        /** How long the IDs of commands are remembered against replays. */
        val SEEN_MEMORY: Duration = Duration.ofHours(24)

        /** How long a command waits for a tap on the phone. */
        val APPROVAL_VALIDITY: Duration = Duration.ofMinutes(10)

        /** How long a change can be undone at most. */
        val UNDO_VALIDITY: Duration = Duration.ofHours(24)

        /**
         * This alarm without what the app writes by itself while the alarm runs or is planned again: the planned run, the
         * snooze or pause with its counts, and how far the rotation of the effects is. A skipped day before [today] counts
         * as none, as it does for the planning. Everything else only changes when somebody changes it, with one exception
         * that counts as a change as well, as the two look the same: the end of its run switches a one-time alarm off.
         */
        private fun Alarm.withoutRuns(today: LocalDate): Alarm = copy(
            snoozedUntil = null,
            plannedWakeAt = null,
            wakeAtAfterRun = null,
            unansweredRuns = 0,
            lastRotationEffect = null,
            lastRotationDay = null,
            skippedDate = skippedDate?.takeIf { !it.isBefore(today) },
            snoozeCount = 0,
        )

        /** Whether the end of its run deletes this alarm, see [AlarmController.onRunDismissed]. */
        private val Alarm.isGoneAfterItsRun: Boolean get() = deleteAfterRinging && repeatDays.isEmpty() && canBeDeleted

        /** [before] with the given [fields] changed, and nothing else. */
        internal fun merged(before: Alarm, fields: AlarmFields): Alarm = before.copy(
            time = fields.time ?: before.time,
            repeatDays = fields.days ?: before.repeatDays,
            name = fields.name ?: before.name,
            screenLight = before.screenLight.copy(
                enabled = fields.light ?: before.screenLight.enabled,
                leadMinutes = fields.leadMinutes ?: before.screenLight.leadMinutes,
            ),
        )

        /** A new alarm from [fields], switched on, with the defaults of the app for everything else. */
        internal fun created(fields: AlarmFields): Alarm {
            val new = Alarm.startingAt(requireNotNull(fields.time))
            return new.copy(
                name = fields.name.orEmpty(),
                repeatDays = fields.days.orEmpty(),
                screenLight = new.screenLight.copy(
                    enabled = fields.light ?: new.screenLight.enabled,
                    leadMinutes = fields.leadMinutes ?: new.screenLight.leadMinutes,
                ),
            )
        }
    }
}
