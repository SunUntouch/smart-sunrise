package de.sununtouch.smartsunrise.remote

import android.app.Application
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmLock
import de.sununtouch.smartsunrise.domain.AlarmSound
import de.sununtouch.smartsunrise.domain.AlarmVibration
import de.sununtouch.smartsunrise.domain.AutoLight
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.DismissTaskKind
import de.sununtouch.smartsunrise.domain.LeadSound
import de.sununtouch.smartsunrise.domain.LedLight
import de.sununtouch.smartsunrise.domain.RingBehavior
import de.sununtouch.smartsunrise.domain.SunriseEffect
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * Undo takes back a command only while the alarm is as the command left it, and otherwise loses no later change
 * (smart-sunrise#158). What the app itself writes in the meantime is no change, and stays.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RemoteUndoTest {
    private val h = RemoteHarness(reachesRun = true)
    private val repository get() = h.repository

    @After
    fun tearDown() = h.close()

    /** At 06:00 of the harness, "Work" rings at 07:00 every day. */
    private suspend fun daily(change: (Alarm) -> Alarm = { it }): Long = h.controller.create(
        change(Alarm(name = "Work", time = LocalTime.of(7, 0), repeatDays = DayOfWeek.entries.toSet(), enabled = true)),
    )

    private suspend fun run(op: String, args: Map<String, Any?>, id: String) =
        assertEquals(RemoteStatus.DONE, h.executor.execute(h.command(op, args, id)).status)

    private suspend fun rename(alarm: Long, name: String = "Job", id: String = "rename") =
        run("alarm.update", mapOf("alarmId" to alarm, "name" to name), id)

    /** Undoes [command], which must leave everything as it is now, also after a restart of the app. */
    private suspend fun assertKept(command: String, what: String = command) {
        val before = h.fingerprint()
        assertEquals(what, UndoResult.CHANGED_SINCE, h.executor.undo(command))
        h.executor = h.newExecutor()
        assertEquals("$what after a restart", UndoResult.CHANGED_SINCE, h.executor.undo(command))
        assertEquals(what, before, h.fingerprint())
    }

    // ---- Changed since ----

    @Test
    fun aTimeSetOnThePhoneSinceStays() = runTest {
        val id = daily()
        rename(id)
        h.controller.update(id) { it.copy(time = LocalTime.of(6, 30)) }

        assertKept("rename")

        assertEquals(LocalTime.of(6, 30), repository.get(id)!!.time)
    }

    @Test
    fun everySettingChangedOnThePhoneCounts() = runTest {
        val changes = mapOf<String, (Alarm) -> Alarm>(
            "name" to { it.copy(name = "Other") },
            "time" to { it.copy(time = LocalTime.of(7, 1)) },
            "days" to { it.copy(repeatDays = it.repeatDays - DayOfWeek.SUNDAY) },
            "off" to { it.copy(enabled = false) },
            "snooze minutes" to { it.copy(snoozeMinutes = 5) },
            "sound" to { it.copy(sound = AlarmSound(volumePercent = 80)) },
            "vibration" to { it.copy(vibration = AlarmVibration(enabled = false)) },
            "light" to { it.copy(screenLight = it.screenLight.copy(brightnessPercent = 42)) },
            "LED" to { it.copy(ledLight = LedLight(enabled = true)) },
            "lead sound" to { it.copy(leadSound = LeadSound(enabled = true)) },
            "ringing" to { it.copy(ringing = RingBehavior(ringMinutes = 3)) },
            "delete after ringing" to { it.copy(deleteAfterRinging = true) },
            "skipped day" to { it.copy(skippedDate = LocalDate.of(2026, 6, 1)) },
            "snooze keeps light" to { it.copy(snoozeKeepsLight = false) },
            "snooze limit" to { it.copy(snoozeLimit = 7) },
            "lock" to { it.copy(lock = AlarmLock.DELETE) },
            "automatic light" to { it.copy(autoLight = AutoLight(enabled = true)) },
            "task" to { it.copy(dismissTask = DismissTask(DismissTaskKind.MATH)) },
        )
        changes.forEach { (what, change) ->
            val id = daily()
            rename(id, id = what)
            h.controller.update(id, change)
            assertKept(what)
        }
    }

    @Test
    fun aCreatedAlarmEditedOrDeletedSinceStaysSo() = runTest {
        run("alarm.create", mapOf("time" to "08:00"), "edited")
        val edited = h.executor.snapshot().alarms.single().id
        h.controller.update(edited) { it.copy(name = "Mine now") }
        assertKept("edited")

        run("alarm.create", mapOf("time" to "09:00"), "deleted")
        val deleted = h.executor.snapshot().alarms.single { it.id != edited }.id
        h.controller.delete(deleted)
        assertKept("deleted")
        assertNull(repository.get(deleted))
    }

    @Test
    fun anAlarmDeletedOnThePhoneDoesNotComeBack() = runTest {
        val id = daily()
        rename(id)
        h.controller.delete(id)

        assertKept("rename")

        assertNull(repository.get(id))
    }

    @Test
    fun aOneTimeAlarmThatIsDoneStaysOff() = runTest {
        val id = daily { it.copy(repeatDays = emptySet()) }
        // Renamed while it rings, so that the undo stays open past the run, which then switches it off.
        h.now = h.now.withHour(7).plusSeconds(20)
        rename(id)
        h.controller.onRunDismissed(id, h.now.withSecond(0).toInstant())
        assertFalse(repository.get(id)!!.enabled)

        assertKept("rename")
    }

    // ---- Several commands ----

    @Test
    fun severalCommandsAreUndoneInReverseOrderOnly() = runTest {
        val id = daily()
        val original = repository.get(id)
        val planned = h.systemAlarms()
        rename(id)
        run("alarm.disable", mapOf("alarmId" to id), "off")
        run("alarm.update", mapOf("alarmId" to id, "days" to listOf(6), "time" to "09:00"), "weekend")
        assertKept("rename")
        assertKept("off")

        assertEquals(UndoResult.UNDONE, h.executor.undo("weekend"))
        assertKept("rename")
        assertEquals(UndoResult.UNDONE, h.executor.undo("off"))
        h.executor = h.newExecutor()
        assertEquals(UndoResult.UNDONE, h.executor.undo("rename"))

        assertEquals(original, repository.get(id))
        assertEquals(planned, h.systemAlarms())
    }

    @Test
    fun aDeletedAlarmComesBackAfterARestartAndThenTheChangeBeforeIsUndone() = runTest {
        val id = daily()
        val original = repository.get(id)
        rename(id)
        run("alarm.delete", mapOf("alarmId" to id), "delete")
        assertKept("rename")

        h.executor = h.newExecutor()
        assertEquals(UndoResult.UNDONE, h.executor.undo("delete"))
        assertEquals("Job", repository.get(id)!!.name)
        assertEquals(UndoResult.UNDONE, h.executor.undo("rename"))
        assertEquals(original, repository.get(id))
    }

    // ---- What the app writes by itself ----

    @Test
    fun aSnoozeSinceTheCommandIsNoChangeAndRingsAsPlanned() = runTest {
        val id = daily()
        h.now = h.now.withHour(7).plusSeconds(20)
        rename(id)
        h.controller.onRunSnoozed(id)
        val snoozed = repository.get(id)!!
        val planned = h.systemAlarms()

        assertEquals(UndoResult.UNDONE, h.executor.undo("rename"))

        val undone = repository.get(id)!!
        assertEquals("Work", undone.name)
        assertEquals(snoozed.snoozedUntil, undone.snoozedUntil)
        assertEquals(1, undone.snoozeCount)
        assertEquals(snoozed.snoozedUntil, undone.plannedWakeAt)
        // The snooze, and beside it the run of the next day in case Android ends the app.
        assertEquals(planned, h.systemAlarms())
    }

    @Test
    fun aRunSinceTheCommandIsNoChange() = runTest {
        val id = daily()
        h.now = h.now.withHour(7).plusSeconds(20)
        rename(id)
        repository.saveRotation(id, SunriseEffect.PLASMA, LocalDate.of(2026, 6, 1))
        h.controller.onRunUnanswered(id, h.now.withSecond(0).toInstant())
        h.now = h.now.plusMinutes(20)
        h.controller.onRunDismissed(id, h.now.toInstant())
        h.controller.rescheduleAll()

        assertEquals(UndoResult.UNDONE, h.executor.undo("rename"))

        val undone = repository.get(id)!!
        assertEquals("Work", undone.name)
        assertEquals("the rotation goes on", SunriseEffect.PLASMA, undone.lastRotationEffect)
        assertEquals(h.now.plusDays(1).withHour(7).withMinute(0).withSecond(0).toInstant(), undone.plannedWakeAt)
    }

    /** A one-time alarm that rings since 07:00 and was moved to 08:00 on the phone meanwhile (smart-sunrise#183). */
    private suspend fun movedWhileRinging(): Long {
        val id = daily { it.copy(repeatDays = emptySet()) }
        h.now = h.now.plusMinutes(62)
        h.runPort.running = CurrentRun(id, CurrentRun.RINGING)
        h.controller.update(id) { it.copy(time = LocalTime.of(8, 0)) }
        assertEquals(h.now.withHour(8).withMinute(0).toInstant(), repository.get(id)!!.wakeAtAfterRun)
        return id
    }

    @Test
    fun theEndOfARunThatTheAlarmWasMovedInIsNoChange() = runTest {
        val id = movedWhileRinging()
        rename(id)
        h.runPort.running = null
        h.controller.onRunDismissed(id, h.now.withHour(7).withMinute(0).toInstant())
        assertEquals(null, repository.get(id)!!.wakeAtAfterRun)

        assertEquals(UndoResult.UNDONE, h.executor.undo("rename"))

        assertEquals("Work", repository.get(id)!!.name)
        assertEquals(true, repository.get(id)!!.enabled)
    }

    @Test
    fun aTimeSetWhileRingingComesBackWithADeletedAlarm() = runTest {
        val id = movedWhileRinging()
        val before = repository.get(id)
        run("alarm.delete", mapOf("alarmId" to id), "delete")
        h.executor = h.newExecutor()

        assertEquals(UndoResult.UNDONE, h.executor.undo("delete"))

        assertEquals(before, repository.get(id))
    }

    @Test
    fun aSkippedDayThatHasPassedIsNoChange() = runTest {
        val id = daily()
        h.controller.skipNextRun(id)
        h.now = h.now.withHour(8)
        rename(id)
        h.now = h.now.plusDays(1).withHour(6)
        repository.update(repository.get(id)!!.copy(skippedDate = null))

        assertEquals(UndoResult.UNDONE, h.executor.undo("rename"))

        assertEquals("Work", repository.get(id)!!.name)
    }

    // ---- During a run at the time that the command has set ----

    @Test
    fun undoingAnEarlierTimeDuringItsRunRingsAtTheOldTime() = runTest {
        for (phase in listOf(CurrentRun.LIGHT, CurrentRun.RINGING, CurrentRun.SNOOZED)) {
            for (days in listOf(emptySet(), DayOfWeek.entries.toSet())) {
                h.now = h.now.withHour(6).withMinute(0)
                val id = daily { it.copy(time = LocalTime.of(8, 0), repeatDays = days) }
                run("alarm.update", mapOf("alarmId" to id, "time" to "07:00"), "earlier$id")
                val wakeAt = repository.get(id)!!.plannedWakeAt!!
                h.now = if (phase == CurrentRun.LIGHT) h.now.withMinute(45) else h.now.withHour(7).withMinute(1)
                h.runPort.running = CurrentRun(id, phase)
                h.controller.onRunStarted(id, wakeAt)
                if (phase == CurrentRun.SNOOZED) h.controller.onRunSnoozed(id)

                assertEquals(UndoResult.UNDONE, h.executor.undo("earlier$id"))
                h.runPort.running = null
                h.controller.onRunDismissed(id, repository.get(id)!!.snoozedUntil ?: wakeAt)

                val undone = repository.get(id)!!
                assertEquals("on after $phase $days", true, undone.enabled)
                assertEquals("$phase $days", h.now.withHour(8).withMinute(0).toInstant(), undone.plannedWakeAt)
            }
        }
    }

    @Test
    fun undoingSwitchingOffOrDeletingDuringTheLightRingsOnceMoreAndNoMore() = runTest {
        for (op in listOf("alarm.disable", "alarm.delete")) {
            h.now = h.now.withHour(6).withMinute(50)
            // The task keeps the run going, which rings at 07:00 as well.
            val id = daily { it.copy(repeatDays = emptySet(), dismissTask = DismissTask(DismissTaskKind.MATH)) }
            val wakeAt = repository.get(id)!!.plannedWakeAt!!
            h.runPort.running = CurrentRun(id, CurrentRun.LIGHT, needsTask = true)
            run(op, mapOf("alarmId" to id), op)

            assertEquals(UndoResult.UNDONE, h.executor.undo(op))
            assertEquals(true, repository.get(id)!!.enabled)
            assertEquals(wakeAt, repository.get(id)!!.plannedWakeAt)

            h.now = h.now.withHour(7).withMinute(1)
            h.controller.onRunDismissed(id, wakeAt)
            assertEquals("off after its run", false, repository.get(id)!!.enabled)
        }
    }

    // ---- Commands that stop the run in progress, which the service settles only after the answer ----

    /** Lets the service settle the run of [alarm] at [wakeAt] that the command before stopped, and undoes the command after a restart. */
    private suspend fun undoAfterTheRunEnded(alarm: Long, wakeAt: Instant, command: String): UndoResult {
        assertEquals("stopped", listOf(alarm), h.stoppedRuns)
        h.runPort.running = null
        h.controller.onRunDismissed(alarm, wakeAt)
        h.now = h.now.plusMinutes(2)
        h.executor = h.newExecutor()
        return h.executor.undo(command)
    }

    /** An alarm of 07:00 that rang and snoozes with its light on. */
    private suspend fun snoozingWithLight(task: Boolean = false): Long {
        val id = daily { it.copy(snoozeMinutes = 30) }
        h.now = h.now.withHour(7).plusSeconds(20)
        h.controller.onRunSnoozed(id)
        h.runPort.running = CurrentRun(id, CurrentRun.SNOOZED, canEndLight = true, needsTask = task)
        return id
    }

    @Test
    fun undoingASkipBringsBackTheSnoozeThatItStopped() = runTest {
        val id = snoozingWithLight()
        val snoozed = repository.get(id)!!
        val planned = h.systemAlarms()
        run("alarm.skip_next", mapOf("alarmId" to id), "skip")

        assertEquals(UndoResult.UNDONE, undoAfterTheRunEnded(id, h.now.withSecond(0).toInstant(), "skip"))

        assertEquals(snoozed, repository.get(id))
        assertEquals("the snooze rings", planned, h.systemAlarms())
    }

    @Test
    fun undoingASkipBringsBackTheRunThatItStoppedInItsLight() = runTest {
        val id = daily()
        h.now = h.now.withHour(6).withMinute(50)
        h.runPort.running = CurrentRun(id, CurrentRun.LIGHT, needsTask = false)
        run("alarm.skip_next", mapOf("alarmId" to id), "skip")
        val wakeAt = h.now.withHour(7).withMinute(0).toInstant()

        assertEquals(UndoResult.UNDONE, undoAfterTheRunEnded(id, wakeAt, "skip"))

        assertEquals("rings today after all", wakeAt, repository.get(id)!!.plannedWakeAt)
    }

    @Test
    fun undoingASkipDoesNotBringBackALaterRunThatWasStoppedOnThePhone() = runTest {
        val id = daily()
        h.now = h.now.withHour(7).plusSeconds(20)
        h.runPort.running = CurrentRun(id, CurrentRun.RINGING, needsTask = false)
        run("alarm.skip_next", mapOf("alarmId" to id), "skip")
        h.controller.onRunDismissed(id, h.now.withSecond(0).toInstant())

        // The next morning, stopped in its light.
        h.now = h.now.plusDays(1).withHour(6).withMinute(50)
        assertEquals(UndoResult.UNDONE, undoAfterTheRunEnded(id, h.now.withHour(7).withMinute(0).withSecond(0).toInstant(), "skip"))

        assertEquals(h.now.plusDays(1).toLocalDate(), repository.get(id)!!.plannedWakeAt!!.atZone(h.now.zone).toLocalDate())
    }

    @Test
    fun undoingAnotherCommandDoesNotBringBackARunThatWasStoppedOnThePhone() = runTest {
        val id = daily()
        h.now = h.now.withHour(6).withMinute(50)
        h.runPort.running = CurrentRun(id, CurrentRun.LIGHT, needsTask = false)
        rename(id)
        h.stoppedRuns += id

        assertEquals(UndoResult.UNDONE, undoAfterTheRunEnded(id, h.now.withHour(7).withMinute(0).toInstant(), "rename"))

        assertEquals(h.now.plusDays(1).withHour(7).withMinute(0).toInstant(), repository.get(id)!!.plannedWakeAt)
    }

    @Test
    fun aSnoozeThatEndedWithItsTaskStaysEnded() = runTest {
        val id = snoozingWithLight(task = true)
        run("alarm.skip_next", mapOf("alarmId" to id), "skip")

        assertEquals(UndoResult.UNDONE, undoAfterTheRunEnded(id, h.now.withSecond(0).toInstant(), "skip"))

        assertNull("solved on the phone", repository.get(id)!!.snoozedUntil)
    }

    @Test
    fun undoingSwitchingOffBringsBackAOneTimeAlarmThatWentAwayWithItsRun() = runTest {
        val id = daily { it.copy(repeatDays = emptySet(), deleteAfterRinging = true) }
        val original = repository.get(id)
        h.now = h.now.withHour(6).withMinute(50)
        h.runPort.running = CurrentRun(id, CurrentRun.LIGHT, needsTask = false)
        run("alarm.disable", mapOf("alarmId" to id), "off")
        val wakeAt = h.now.withHour(7).withMinute(0).toInstant()

        assertEquals(UndoResult.UNDONE, undoAfterTheRunEnded(id, wakeAt, "off"))

        assertEquals(original, repository.get(id))
    }

    // ---- Kept by an earlier version ----

    @Test
    fun anUndoThatDoesNotKnowTheStateAfterTheCommandChangesNothing() = runTest {
        val id = daily()
        rename(id)
        val file = File(h.directory, RemoteStateStore.STATE_FILE)
        val state = JSONObject(file.readText())
        val entry = state.getJSONArray("undo").getJSONObject(0)
        entry.remove("after")
        assertEquals(setOf("commandId", "alarmId", "previous", "validUntil"), entry.keys().asSequence().toSet())
        file.writeText(state.toString())
        val before = h.fingerprint()

        repeat(2) {
            h.executor = h.newExecutor()
            assertEquals(UndoResult.FAILED, h.executor.undo("rename"))
        }

        assertEquals(before, h.fingerprint())
    }
}
