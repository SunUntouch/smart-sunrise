package de.sununtouch.smartsunrise.remote

import android.app.Application
import de.sununtouch.smartsunrise.data.AlarmDao
import de.sununtouch.smartsunrise.data.AlarmEntity
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmLock
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.DismissTaskKind
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseEffect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RemoteCommandExecutorTest {

    private val harness = RemoteHarness()
    private val repository get() = harness.repository
    private val executor get() = harness.executor

    private val weekdays = setOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
    )

    @After
    fun tearDown() = harness.close()

    /** A weekday alarm at 07:00, one hour after the start time of the harness. */
    private suspend fun addAlarm(
        enabled: Boolean = true,
        lock: AlarmLock = AlarmLock.NONE,
        task: Boolean = false,
        time: LocalTime = LocalTime.of(7, 0),
    ): Long {
        val id = harness.controller.create(
            Alarm(
                name = "Work",
                time = time,
                repeatDays = weekdays,
                enabled = enabled,
                screenLight = ScreenLight(leadMinutes = 20),
                dismissTask = if (task) DismissTask(kind = DismissTaskKind.MATH) else DismissTask(),
            ),
        )
        if (lock != AlarmLock.NONE) harness.controller.setLock(id, lock)
        return id
    }

    private suspend fun run(op: String, args: Map<String, Any?> = emptyMap(), id: String? = null): RemoteResult =
        if (id == null) executor.execute(harness.command(op, args)) else executor.execute(harness.command(op, args, id))

    private fun RemoteResult.assertRefused(reason: RefusalReason) {
        assertEquals(RemoteStatus.REFUSED, status)
        assertEquals(reason, this.reason)
    }

    // ---- Every op reaches the right AlarmController call ----

    @Test
    fun enableSwitchesOnAndPlansTheSystemAlarm() = runTest {
        val id = addAlarm(enabled = false)
        assertTrue(harness.systemAlarms().isEmpty())

        assertEquals(RemoteStatus.DONE, run("alarm.enable", mapOf("alarmId" to id)).status)

        assertTrue(repository.get(id)!!.enabled)
        assertTrue(harness.systemAlarms().isNotEmpty())
    }

    @Test
    fun disableSwitchesOffAndTakesBackTheSystemAlarm() = runTest {
        val id = addAlarm()

        assertEquals(RemoteStatus.DONE, run("alarm.disable", mapOf("alarmId" to id)).status)

        assertFalse(repository.get(id)!!.enabled)
        assertTrue(harness.systemAlarms().isEmpty())
    }

    @Test
    fun skipAndCancelSkipChangeTheSkippedDay() = runTest {
        val id = addAlarm()
        val planned = harness.systemAlarms()

        assertEquals(RemoteStatus.DONE, run("alarm.skip_next", mapOf("alarmId" to id)).status)
        assertEquals(LocalDate.of(2026, 6, 1), repository.get(id)!!.skippedDate)
        assertNotEquals(planned, harness.systemAlarms())

        assertEquals(RemoteStatus.DONE, run("alarm.cancel_skip", mapOf("alarmId" to id)).status)
        assertNull(repository.get(id)!!.skippedDate)
        assertEquals(planned, harness.systemAlarms())
    }

    @Test
    fun createStoresAndPlansANewAlarm() = runTest {
        val result = run(
            "alarm.create",
            mapOf("time" to "08:15", "days" to listOf(6, 7), "name" to "Weekend", "light" to false, "leadMinutes" to 5),
        )

        assertEquals(RemoteStatus.DONE, result.status)
        val alarm = repository.alarms.first().single()
        assertEquals(LocalTime.of(8, 15), alarm.time)
        assertEquals(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), alarm.repeatDays)
        assertEquals("Weekend", alarm.name)
        assertFalse(alarm.screenLight.enabled)
        assertEquals(5, alarm.screenLight.leadMinutes)
        assertEquals(SunriseEffect.RISING_SUN_EXTENDED, alarm.screenLight.effect)
        assertTrue(alarm.enabled)
        assertTrue(harness.systemAlarms().isNotEmpty())
        assertEquals(alarm.id, result.snapshot!!.alarms.single().id)
    }

    @Test
    fun updateChangesOnlyTheNamedFields() = runTest {
        val id = addAlarm()
        val before = repository.get(id)!!

        assertEquals(RemoteStatus.DONE, run("alarm.update", mapOf("alarmId" to id, "time" to "06:45")).status)

        val after = repository.get(id)!!
        assertEquals(LocalTime.of(6, 45), after.time)
        val planned = after.plannedWakeAt
        assertEquals(before.copy(time = after.time, plannedWakeAt = planned, wakeAtAfterRun = planned), after)
    }

    @Test
    fun deleteRemovesTheAlarmAndItsSystemAlarm() = runTest {
        val id = addAlarm()

        assertEquals(RemoteStatus.DONE, run("alarm.delete", mapOf("alarmId" to id)).status)

        assertNull(repository.get(id))
        assertTrue(harness.systemAlarms().isEmpty())
    }

    @Test
    fun snapshotDescribesTheAlarms() = runTest {
        val id = addAlarm()

        val snapshot = run("state.snapshot").snapshot!!

        val alarm = snapshot.alarms.single()
        assertEquals(id, alarm.id)
        assertEquals("07:00", alarm.time)
        assertEquals(listOf(1, 2, 3, 4, 5), alarm.days)
        assertEquals("NONE", alarm.lock)
        assertEquals(20, alarm.leadMinutes)
        assertEquals(harness.now.withHour(7).toInstant().toEpochMilli(), alarm.nextRun!!.alarmTime)
        assertEquals(harness.now.withHour(6).withMinute(40).toInstant().toEpochMilli(), alarm.nextRun.lightStart)
        assertNull(snapshot.run)
    }

    /** Stops the run of the 07:00 alarm [id] at 06:50, during its light, goes on to 06:55, and returns [id]. */
    private suspend fun stopDuringTheLight(id: Long): Long {
        harness.now = harness.now.withHour(6).withMinute(50)
        harness.controller.onRunDismissed(id, harness.now.withHour(7).withMinute(0).toInstant())
        harness.now = harness.now.withMinute(55)
        return id
    }

    @Test
    fun snapshotNamesThePlannedRunAfterARunStoppedDuringItsLight() = runTest {
        val id = addAlarm()
        stopDuringTheLight(id)

        val alarm = run("state.snapshot").snapshot!!.alarms.single()

        val tuesday = harness.now.plusDays(1).withHour(7).withMinute(0)
        assertEquals(repository.get(id)!!.plannedWakeAt, tuesday.toInstant())
        assertEquals(tuesday.toInstant().toEpochMilli(), alarm.nextRun!!.alarmTime)
        assertEquals(tuesday.withHour(6).withMinute(40).toInstant().toEpochMilli(), alarm.nextRun.lightStart)
    }

    @Test
    fun skipAfterARunStoppedDuringItsLightSkipsTheNextDay() = runTest {
        val id = stopDuringTheLight(addAlarm())

        assertEquals(RemoteStatus.DONE, run("alarm.skip_next", mapOf("alarmId" to id)).status)

        assertEquals(LocalDate.of(2026, 6, 2), repository.get(id)!!.skippedDate)
        assertEquals(harness.now.plusDays(2).withHour(7).withMinute(0).toInstant(), repository.get(id)!!.plannedWakeAt)
    }

    @Test
    fun renameAfterARunStoppedDuringItsLightKeepsTheNextDay() = runTest {
        val id = stopDuringTheLight(addAlarm())

        assertEquals(RemoteStatus.DONE, run("alarm.update", mapOf("alarmId" to id, "name" to "Renamed")).status)

        assertEquals(harness.now.plusDays(1).withHour(7).withMinute(0).toInstant(), repository.get(id)!!.plannedWakeAt)
    }

    @Test
    fun enableOfAnAlarmThatIsOnKeepsTheRunAfterOneStoppedDuringItsLight() = runTest {
        val id = stopDuringTheLight(addAlarm())
        harness.settings = harness.settings.copy(remoteGuardHours = 12)

        assertEquals(RemoteStatus.DONE, run("alarm.enable", mapOf("alarmId" to id)).status)

        assertEquals(harness.now.plusDays(1).withHour(7).withMinute(0).toInstant(), repository.get(id)!!.plannedWakeAt)
    }

    @Test
    fun snapshotHasNoRunForAnAlarmThatIsOff() = runTest {
        addAlarm(enabled = false)

        assertNull(run("state.snapshot").snapshot!!.alarms.single().nextRun)
    }

    // ---- Group 4 ----

    @Test
    fun runCommandsReachTheRunningAlarm() = runTest {
        val id = addAlarm()
        harness.runPort.running = CurrentRun(id, "LIGHT")
        assertEquals(RemoteStatus.DONE, run("run.end_light", mapOf("alarmId" to id)).status)
        harness.runPort.running = CurrentRun(id, "RINGING")
        assertEquals(RemoteStatus.DONE, run("run.snooze", mapOf("alarmId" to id)).status)
        assertEquals(RemoteStatus.DONE, run("run.stop", mapOf("alarmId" to id)).status)

        assertEquals(listOf("endLight $id", "snooze $id", "stop $id"), harness.runPort.calls)
    }

    @Test
    fun stopWithADismissTaskOpensTheTask() = runTest {
        val id = addAlarm(task = true)
        harness.runPort.running = CurrentRun(id, "RINGING")

        assertEquals(RemoteStatus.TASK_ON_PHONE, run("run.stop", mapOf("alarmId" to id)).status)
        assertEquals(listOf("stop $id"), harness.runPort.calls)
    }

    @Test
    fun runCommandsForAnAlarmThatDoesNotRunAreRefused() = runTest {
        val id = addAlarm()
        val other = addAlarm()

        run("run.stop", mapOf("alarmId" to id)).assertRefused(RefusalReason.NOT_RUNNING)
        harness.runPort.running = CurrentRun(other, "RINGING")
        run("run.snooze", mapOf("alarmId" to id)).assertRefused(RefusalReason.NOT_RUNNING)

        assertTrue(harness.runPort.calls.isEmpty())
    }

    @Test
    fun snoozeOfAnAlarmThatCannotSnoozeIsRefusedWithItsOwnReason() = runTest {
        val id = harness.controller.create(Alarm(time = LocalTime.of(7, 0), enabled = true, snoozeMinutes = 0))
        harness.runPort.running = CurrentRun(id, "RINGING")

        run("run.snooze", mapOf("alarmId" to id)).assertRefused(RefusalReason.CANNOT_SNOOZE)

        assertTrue(harness.runPort.calls.isEmpty())
    }

    // ---- Clock skew ----

    @Test
    fun aCommandIssuedTooFarAheadOfThePhoneIsRefused() = runTest {
        val id = addAlarm()
        val ahead = harness.command("alarm.disable", mapOf("alarmId" to id))
        harness.now = harness.now.minusMinutes(3)

        executor.execute(ahead).assertRefused(RefusalReason.CLOCK_SKEW)
        assertTrue(repository.get(id)!!.enabled)
    }

    @Test
    fun aSmallClockSkewIsAccepted() = runTest {
        val id = addAlarm()
        val ahead = harness.command("alarm.disable", mapOf("alarmId" to id))
        harness.now = harness.now.minusMinutes(2)

        assertEquals(RemoteStatus.DONE, executor.execute(ahead).status)
    }

    // ---- command.status ----

    private suspend fun statusOf(commandId: String): CommandOutcome? {
        val result = run("command.status", mapOf("commandId" to commandId))
        assertEquals(RemoteStatus.DONE, result.status)
        return result.outcome
    }

    @Test
    fun statusFollowsAWaitingCommandToItsApproval() = runTest {
        val id = addAlarm()
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        run("alarm.disable", mapOf("alarmId" to id), id = "close")

        assertEquals(RemoteStatus.WAITING_FOR_PHONE, statusOf("close")!!.status)
        executor.approve("close")

        val outcome = statusOf("close")!!
        assertEquals(RemoteStatus.DONE, outcome.status)
        assertNull(outcome.reason)
    }

    @Test
    fun statusTellsARejectionOnThePhone() = runTest {
        val id = addAlarm()
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        run("alarm.delete", mapOf("alarmId" to id), id = "close")

        executor.reject("close")

        val outcome = statusOf("close")!!
        assertEquals(RemoteStatus.REFUSED, outcome.status)
        assertEquals(RefusalReason.REJECTED, outcome.reason)
        assertEquals(RefusalReason.REJECTED, executor.log().last { it.commandId == "close" }.reason)
    }

    @Test
    fun statusTellsThatNobodyTapped() = runTest {
        val id = addAlarm()
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        run("alarm.disable", mapOf("alarmId" to id), id = "close")
        harness.now = harness.now.plusMinutes(10)

        val outcome = statusOf("close")!!
        assertEquals(RemoteStatus.REFUSED, outcome.status)
        assertEquals(RefusalReason.APPROVAL_TIMEOUT, outcome.reason)
        assertTrue(executor.pendingApprovals.value.isEmpty())
        assertTrue(repository.get(id)!!.enabled)
    }

    @Test
    fun statusPassesOverAReplayOfTheSameId() = runTest {
        val id = addAlarm()
        run("alarm.disable", mapOf("alarmId" to id), id = "once")
        run("alarm.disable", mapOf("alarmId" to id), id = "once").assertRefused(RefusalReason.REPLAY)

        assertEquals(RemoteStatus.DONE, statusOf("once")!!.status)
    }

    @Test
    fun statusOfAnUnknownCommandIsRefused() = runTest {
        run("command.status", mapOf("commandId" to "never")).assertRefused(RefusalReason.UNKNOWN_COMMAND)
    }

    @Test
    fun statusNeedsTheReadingGroupAndDoesNotCountForTheRateLimit() = runTest {
        val id = addAlarm()
        run("alarm.disable", mapOf("alarmId" to id), id = "first")
        repeat(RemoteCommandExecutor.MAX_CHANGES_PER_HOUR + 5) { statusOf("first") }
        assertEquals(RemoteStatus.DONE, run("alarm.enable", mapOf("alarmId" to id)).status)

        harness.settings = harness.settings.copy(remoteGroup1Enabled = false)
        run("command.status", mapOf("commandId" to "first")).assertRefused(RefusalReason.GROUP_DISABLED)
    }

    // ---- Refusals change nothing ----

    @Test
    fun aDisabledGroupChangesNothing() = runTest {
        val id = addAlarm()
        harness.settings = harness.settings.copy(remoteGroup2Enabled = false)
        val before = harness.fingerprint()

        run("alarm.disable", mapOf("alarmId" to id)).assertRefused(RefusalReason.GROUP_DISABLED)

        assertEquals(before, harness.fingerprint())
    }

    @Test
    fun allGroupsAreOffByDefault() = runTest {
        val id = addAlarm()
        harness.settings = de.sununtouch.smartsunrise.domain.AppSettings()
        val before = harness.fingerprint()

        run("state.snapshot").assertRefused(RefusalReason.GROUP_DISABLED)
        run("alarm.delete", mapOf("alarmId" to id)).assertRefused(RefusalReason.GROUP_DISABLED)

        assertEquals(before, harness.fingerprint())
    }

    @Test
    fun aLockedAlarmChangesNothing() = runTest {
        val deleteLocked = addAlarm(lock = AlarmLock.DELETE)
        val fullLocked = addAlarm(lock = AlarmLock.FULL)
        harness.runPort.running = CurrentRun(fullLocked, "RINGING")
        val before = harness.fingerprint()

        listOf(deleteLocked, fullLocked).forEach { id ->
            listOf("alarm.disable", "alarm.skip_next", "alarm.delete").forEach { op ->
                run(op, mapOf("alarmId" to id)).assertRefused(RefusalReason.LOCKED)
            }
            run("alarm.update", mapOf("alarmId" to id, "time" to "09:00")).assertRefused(RefusalReason.LOCKED)
        }
        run("run.stop", mapOf("alarmId" to fullLocked)).assertRefused(RefusalReason.LOCKED)

        assertEquals(before, harness.fingerprint())
        assertTrue(harness.runPort.calls.isEmpty())
        assertEquals(RemoteStatus.DONE, run("state.snapshot").status)
    }

    @Test
    fun anExpiredCommandChangesNothing() = runTest {
        val id = addAlarm()
        val text = harness.command("alarm.disable", mapOf("alarmId" to id))
        val before = harness.fingerprint()
        harness.now = harness.now.plusSeconds(91)

        executor.execute(text).assertRefused(RefusalReason.EXPIRED)

        assertEquals(before, harness.fingerprint())
    }

    @Test
    fun aReplayChangesNothing() = runTest {
        val id = addAlarm(enabled = false)
        assertEquals(RemoteStatus.DONE, run("alarm.enable", mapOf("alarmId" to id), id = "same").status)
        val before = harness.fingerprint()

        run("alarm.disable", mapOf("alarmId" to id), id = "same").assertRefused(RefusalReason.REPLAY)
        // Also after a restart of the app.
        harness.executor = harness.newExecutor()
        run("alarm.disable", mapOf("alarmId" to id), id = "same").assertRefused(RefusalReason.REPLAY)

        assertEquals(before, harness.fingerprint())
    }

    @Test
    fun aReplayIsStillKnownAlmostADayLater() = runTest {
        val id = addAlarm(enabled = false)
        run("alarm.enable", mapOf("alarmId" to id), id = "same")
        harness.now = harness.now.plusHours(24).minusMinutes(1)

        run("alarm.disable", mapOf("alarmId" to id), id = "same").assertRefused(RefusalReason.REPLAY)

        assertTrue(repository.get(id)!!.enabled)
    }

    @Test
    fun everyGroupFollowsItsOwnSwitch() {
        val off = harness.settings.copy(
            remoteGroup1Enabled = false,
            remoteGroup2Enabled = false,
            remoteGroup3Enabled = false,
            remoteGroup4Enabled = false,
        )
        val onlyOne = listOf(
            off.copy(remoteGroup1Enabled = true),
            off.copy(remoteGroup2Enabled = true),
            off.copy(remoteGroup3Enabled = true),
            off.copy(remoteGroup4Enabled = true),
        )

        onlyOne.forEachIndexed { index, settings ->
            assertEquals(listOf(index + 1), (1..4).filter(settings::isRemoteGroupEnabled))
        }
    }

    @Test
    fun aRefusedCommandCannotComeBackOnceItsGroupIsOn() = runTest {
        val id = addAlarm()
        harness.settings = harness.settings.copy(remoteGroup2Enabled = false)
        run("alarm.disable", mapOf("alarmId" to id), id = "again").assertRefused(RefusalReason.GROUP_DISABLED)
        harness.settings = harness.settings.copy(remoteGroup2Enabled = true)

        run("alarm.disable", mapOf("alarmId" to id), id = "again").assertRefused(RefusalReason.REPLAY)
        assertTrue(repository.get(id)!!.enabled)
    }

    @Test
    fun theRateLimitStopsTheTwentyFirstChangeInAnHourButNotReading() = runTest {
        val id = addAlarm()
        repeat(25) { assertEquals(RemoteStatus.DONE, run("state.snapshot").status) }
        repeat(RemoteCommandExecutor.MAX_CHANGES_PER_HOUR) {
            assertEquals(RemoteStatus.DONE, run("alarm.cancel_skip", mapOf("alarmId" to id)).status)
        }
        val before = harness.fingerprint()

        run("alarm.disable", mapOf("alarmId" to id)).assertRefused(RefusalReason.RATE_LIMITED)
        assertEquals(before, harness.fingerprint())

        harness.now = harness.now.plusMinutes(61)
        assertEquals(RemoteStatus.DONE, run("alarm.disable", mapOf("alarmId" to id)).status)
    }

    @Test
    fun anUnknownAlarmIsRefused() = runTest {
        run("alarm.disable", mapOf("alarmId" to 999)).assertRefused(RefusalReason.UNKNOWN_ALARM)
    }

    @Test
    fun anInvalidCommandChangesNothing() = runTest {
        val id = addAlarm()
        val before = harness.fingerprint()

        run("alarm.disable", mapOf("alarmId" to "$id")).assertRefused(RefusalReason.INVALID)
        executor.execute("{").assertRefused(RefusalReason.INVALID)
        run("alarm.explode", mapOf("alarmId" to id)).assertRefused(RefusalReason.INVALID)

        assertEquals(before, harness.fingerprint())
    }

    // ---- Guard window ----

    @Test
    fun aWeakeningCommandCloseToTheRunWaitsForTheTap() = runTest {
        val id = addAlarm()
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        val before = harness.fingerprint()

        val result = run("alarm.disable", mapOf("alarmId" to id), id = "close")

        assertEquals(RemoteStatus.WAITING_FOR_PHONE, result.status)
        assertEquals(before, harness.fingerprint())
        assertEquals(listOf("close"), executor.pendingApprovals.value.map { it.command.id })

        assertEquals(RemoteStatus.DONE, executor.approve("close")!!.status)
        assertFalse(repository.get(id)!!.enabled)
        assertTrue(executor.pendingApprovals.value.isEmpty())
        assertNull(executor.approve("close"))
    }

    @Test
    fun theGuardJudgesThePlannedRunAfterARunStoppedDuringItsLight() = runTest {
        val id = addAlarm()
        stopDuringTheLight(id)
        harness.settings = harness.settings.copy(remoteGuardHours = 12)

        // The next run is on Tuesday at 07:00, a day away, as 07:00 of today was stopped already.
        val result = run("alarm.disable", mapOf("alarmId" to id))

        assertEquals(RemoteStatus.DONE, result.status)
        assertFalse(repository.get(id)!!.enabled)
    }

    @Test
    fun skippingAndALaterTimeCloseToTheRunWaitForTheTap() = runTest {
        val id = addAlarm()
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        val before = harness.fingerprint()

        assertEquals(RemoteStatus.WAITING_FOR_PHONE, run("alarm.skip_next", mapOf("alarmId" to id)).status)
        assertEquals(RemoteStatus.WAITING_FOR_PHONE, run("alarm.update", mapOf("alarmId" to id, "time" to "07:30")).status)

        assertEquals(before, harness.fingerprint())
    }

    @Test
    fun aTapDoesNotRunACommandWhoseGroupWasSwitchedOffMeanwhile() = runTest {
        val id = addAlarm()
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        run("alarm.disable", mapOf("alarmId" to id), id = "close")
        harness.settings = harness.settings.copy(remoteGroup2Enabled = false)

        executor.approve("close")!!.assertRefused(RefusalReason.GROUP_DISABLED)

        assertTrue(repository.get(id)!!.enabled)
    }

    @Test
    fun aRejectedCommandNeverRuns() = runTest {
        val id = addAlarm()
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        val before = harness.fingerprint()
        run("alarm.delete", mapOf("alarmId" to id), id = "close")

        assertTrue(executor.reject("close"))

        assertNull(executor.approve("close"))
        assertEquals(before, harness.fingerprint())
    }

    @Test
    fun aWaitingCommandExpiresAfterTenMinutes() = runTest {
        val id = addAlarm()
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        run("alarm.disable", mapOf("alarmId" to id), id = "close")
        harness.now = harness.now.plusMinutes(10)

        assertNull(executor.approve("close"))
        assertTrue(repository.get(id)!!.enabled)
    }

    @Test
    fun strengtheningCommandsDoNotWait() = runTest {
        val id = addAlarm(enabled = false)
        harness.settings = harness.settings.copy(remoteGuardHours = 24)

        assertEquals(RemoteStatus.DONE, run("alarm.enable", mapOf("alarmId" to id)).status)
        assertEquals(RemoteStatus.DONE, run("alarm.update", mapOf("alarmId" to id, "time" to "06:30")).status)
        assertEquals(RemoteStatus.DONE, run("alarm.create", mapOf("time" to "06:10")).status)
    }

    // ---- Undo ----

    private suspend fun assertUndoRestoresExactly(op: String, args: (Long) -> Map<String, Any?>) {
        val id = addAlarm()
        // Set once more, as an undone time counts as set and is remembered (Alarm.wakeAtAfterRun), unlike that of a new alarm.
        harness.controller.setEnabled(id, true)
        val before = harness.fingerprint()
        val alarm = repository.get(id)

        assertEquals(RemoteStatus.DONE, run(op, args(id), id = "undo-$op").status)
        assertNotEquals(before, harness.fingerprint())

        assertEquals(UndoResult.UNDONE, executor.undo("undo-$op"))
        assertEquals(alarm, repository.get(id))
        assertEquals(before, harness.fingerprint())
        assertEquals(UndoResult.FAILED, executor.undo("undo-$op"))
    }

    @Test
    fun undoRestoresADisabledAlarmExactly() = runTest {
        assertUndoRestoresExactly("alarm.disable") { mapOf("alarmId" to it) }
    }

    @Test
    fun undoRestoresASkippedAlarmExactly() = runTest {
        assertUndoRestoresExactly("alarm.skip_next") { mapOf("alarmId" to it) }
    }

    @Test
    fun undoRestoresAChangedAlarmExactly() = runTest {
        assertUndoRestoresExactly("alarm.update") { mapOf("alarmId" to it, "time" to "09:30", "days" to listOf(6)) }
    }

    @Test
    fun undoRestoresADeletedAlarmExactly() = runTest {
        assertUndoRestoresExactly("alarm.delete") { mapOf("alarmId" to it) }
    }

    @Test
    fun undoRemovesACreatedAlarm() = runTest {
        val before = harness.fingerprint()
        run("alarm.create", mapOf("time" to "08:00"), id = "made")

        assertEquals(UndoResult.UNDONE, executor.undo("made"))

        assertEquals(before, harness.fingerprint())
    }

    @Test
    fun undoEndsWithTheNextRun() = runTest {
        val id = addAlarm()
        run("alarm.update", mapOf("alarmId" to id, "name" to "Renamed"), id = "late")
        harness.now = harness.now.plusHours(1)

        assertEquals(UndoResult.FAILED, executor.undo("late"))
        assertEquals("Renamed", repository.get(id)!!.name)
    }

    @Test
    fun undoLeavesAnAlarmLockedSinceAlone() = runTest {
        val id = addAlarm()
        run("alarm.disable", mapOf("alarmId" to id), id = "then-locked")
        harness.controller.setLock(id, AlarmLock.FULL)
        val before = harness.fingerprint()

        assertEquals(UndoResult.CHANGED_SINCE, executor.undo("then-locked"))

        assertEquals(before, harness.fingerprint())
    }

    // ---- Log ----

    @Test
    fun theLogKeepsTheLastFiftyReadingCommands() = runTest {
        repeat(55) { run("state.snapshot", id = "log-$it") }

        val log = executor.log()

        assertEquals(RemoteStateStore.MAX_READ_ENTRIES, log.size)
        assertEquals("log-5", log.first().commandId)
        assertEquals("log-54", log.last().commandId)
        assertEquals("test", log.last().client)
        assertEquals("state.snapshot", log.last().op)
        assertEquals(RemoteStatus.DONE, log.last().status)
    }

    @Test
    fun readingPushesNoChangeOutOfTheLog() = runTest {
        val id = addAlarm()
        run("alarm.update", mapOf("alarmId" to id, "name" to "Job"), id = "rename")
        harness.settings = harness.settings.copy(remoteGuardHours = 12)
        run("alarm.disable", mapOf("alarmId" to id), id = "close")

        repeat(250) { run("state.snapshot", id = "read-$it") }
        // Nor does what cannot be read at all, which nothing else limits.
        repeat(250) { executor.execute("{") }

        assertEquals(RemoteStatus.DONE, statusOf("rename")!!.status)
        assertEquals(RemoteStatus.WAITING_FOR_PHONE, statusOf("close")!!.status)
        executor.approve("close")
        repeat(60) { run("state.snapshot") }
        assertEquals(RemoteStatus.DONE, statusOf("close")!!.status)
        assertEquals(listOf("rename", "close", "close"), executor.log().map { it.commandId }.filter { it == "rename" || it == "close" })
    }

    @Test
    fun aCommandThatCannotBeReadIsLoggedWithItsOperation() = runTest {
        run("alarm.disable", mapOf("alarmId" to "one"), id = "broken")
        run("alarm.explode", id = "unknown")
        executor.execute("""{"op":"alarm.delete"}""")

        assertEquals(listOf("alarm.disable", "", "alarm.delete"), executor.log().map { it.op })
        assertEquals(listOf("broken", "unknown", ""), executor.log().map { it.commandId })
        assertTrue(executor.log().all { it.reason == RefusalReason.INVALID })
    }

    /** Reads as usual, but runs [between] once right after the first read, as if it came in just then. */
    private class InterruptingDao(private val real: AlarmDao, private val between: suspend () -> Unit) : AlarmDao by real {
        private var pending = true

        override suspend fun findById(id: Long): AlarmEntity? {
            val read = real.findById(id)
            if (pending) {
                pending = false
                between()
            }
            return read
        }
    }

    @Test
    fun updateKeepsASkipThatCameInAfterItReadTheAlarm() = runTest {
        val id = addAlarm()
        // The executor reads the alarm before it waits for the planning lock, and the skip from the notification
        // gets in right then (smart-sunrise#110).
        val reading = AlarmRepository(InterruptingDao(harness.database.alarmDao()) { harness.controller.skipNextRun(id) })
        val executor = RemoteCommandExecutor(
            harness.controller,
            reading,
            harness.runPort,
            RemoteStateStore(harness.directory),
            { harness.settings },
        ) { harness.now }

        val result = executor.execute(harness.command("alarm.update", mapOf("alarmId" to id, "time" to "06:45")))

        assertEquals(RemoteStatus.DONE, result.status)
        val after = repository.get(id)!!
        assertEquals(LocalTime.of(6, 45), after.time)
        assertEquals(LocalDate.of(2026, 6, 1), after.skippedDate)
        // Skipped today, so the new time rings tomorrow.
        assertEquals(harness.now.plusDays(1).withHour(6).withMinute(45).toInstant(), after.plannedWakeAt)
    }

    @Test
    fun undoKeepsASkipThatCameInAfterTheCommandReadTheAlarm() = runTest {
        val id = addAlarm()
        val reading = AlarmRepository(InterruptingDao(harness.database.alarmDao()) { harness.controller.skipNextRun(id) })
        val executor = RemoteCommandExecutor(
            harness.controller,
            reading,
            harness.runPort,
            RemoteStateStore(harness.directory),
            { harness.settings },
        ) { harness.now }
        executor.execute(harness.command("alarm.update", mapOf("alarmId" to id, "time" to "06:45"), id = "earlier"))

        assertEquals(UndoResult.UNDONE, executor.undo("earlier"))

        assertEquals(LocalTime.of(7, 0), repository.get(id)!!.time)
        assertEquals(LocalDate.of(2026, 6, 1), repository.get(id)!!.skippedDate)
    }
}
