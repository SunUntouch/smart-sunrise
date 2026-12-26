package de.sununtouch.smartsunrise.remote

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.alarm.AlarmController
import de.sununtouch.smartsunrise.alarm.RunControl
import de.sununtouch.smartsunrise.alarm.SystemAlarmScheduler
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.NextAlarmCalculator
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * No command from outside takes a run away that is close or in progress without a tap, and none hits another run than
 * the one it means (smart-sunrise#154, #155, #156, #160). A daily alarm at 06:30, seen by the real [AlarmController].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RemoteRunGuardTest {
    private val h = RemoteHarness()
    private val stopped = mutableListOf<Long>()
    private val control = object : RunControl {
        override fun isRunning(alarmId: Long) =
            h.runPort.running?.let { it.alarmId == alarmId && it.phase != CurrentRun.SNOOZED } == true

        override fun stop(alarmId: Long) {
            stopped += alarmId
        }
    }
    private val controller =
        AlarmController(h.repository, SystemAlarmScheduler(ApplicationProvider.getApplicationContext()), runControl = control, now = { h.now })
    private var executor = newExecutor()

    private fun newExecutor() = RemoteCommandExecutor(controller, h.repository, h.runPort, RemoteStateStore(h.directory), { h.settings }) { h.now }

    init {
        h.settings = h.settings.copy(remoteGuardHours = 12)
    }

    @After
    fun tearDown() = h.close()

    /** Monday 1 June 2026. */
    private fun at(hour: Int, minute: Int, day: Int = 1): ZonedDateTime = ZonedDateTime.of(2026, 6, day, hour, minute, 0, 0, h.now.zone)

    private suspend fun daily(): Long =
        controller.create(Alarm(name = "Work", time = LocalTime.of(6, 30), repeatDays = DayOfWeek.entries.toSet(), enabled = true))

    private suspend fun run(op: String, id: Long, command: String = "x", vararg args: Pair<String, Any?>) =
        executor.execute(h.command(op, mapOf("alarmId" to id, *args), command))

    private suspend fun nextRun(id: Long) = NextAlarmCalculator.nextPlanned(h.repository.get(id)!!, h.now)?.wakeAt?.atZone(h.now.zone)

    private suspend fun ringing(): Long {
        val id = daily()
        h.now = at(6, 30).plusSeconds(20)
        h.runPort.running = CurrentRun(id, CurrentRun.RINGING)
        return id
    }

    /** The run of 06:30 rang and was stopped on the phone. */
    private suspend fun ranAndStopped(id: Long) {
        h.runPort.running = null
        controller.onRunDismissed(id, at(6, 30).toInstant())
    }

    private suspend fun snoozed(id: Long) {
        controller.onRunSnoozed(id)
        h.runPort.running = CurrentRun(id, CurrentRun.SNOOZED)
    }

    // ---- Changes while the alarm runs (#154) ----

    @Test
    fun callingOffARingingAlarmWaitsInTheGuardWindow() = runTest {
        val id = ringing()
        listOf("alarm.skip_next", "alarm.disable", "alarm.delete").forEach { op ->
            assertEquals(op, RemoteStatus.WAITING_FOR_PHONE, run(op, id, op).status)
        }
        assertTrue(stopped.isEmpty())

        assertEquals(RemoteStatus.DONE, executor.approve("alarm.disable")!!.status)
        assertEquals(listOf(id), stopped)
    }

    @Test
    fun callingOffARingingAlarmWaitsWithoutGroupFourAlsoWithTheWindowOff() = runTest {
        h.settings = h.settings.copy(remoteGroup4Enabled = false, remoteGuardHours = 0)
        val id = ringing()
        listOf("alarm.skip_next", "alarm.disable", "alarm.delete").forEach { op ->
            assertEquals(op, RemoteStatus.WAITING_FOR_PHONE, run(op, id, op).status)
        }
        assertTrue(stopped.isEmpty())
    }

    @Test
    fun callingOffARingingAlarmRunsWithTheWindowOffAndGroupFourOn() = runTest {
        h.settings = h.settings.copy(remoteGuardHours = 0)
        val id = ringing()
        assertEquals(RemoteStatus.DONE, run("alarm.disable", id).status)
        assertEquals(listOf(id), stopped)
    }

    @Test
    fun aRenameThatWouldEndTheSnoozeWaitsWithoutGroupFour() = runTest {
        h.settings = h.settings.copy(remoteGroup4Enabled = false, remoteGuardHours = 0)
        val id = ringing()
        assertEquals(RemoteStatus.DONE, run("alarm.update", id, "ringing", "name" to "Job").status)
        snoozed(id)
        assertEquals(RemoteStatus.WAITING_FOR_PHONE, run("alarm.update", id, "snoozed", "name" to "Office").status)
    }

    // ---- Moving forward (#155) ----

    @Test
    fun movingToTheEveningBeforeWaits() = runTest {
        h.now = at(22, 0)
        val id = daily()
        assertEquals(RemoteStatus.WAITING_FOR_PHONE, run("alarm.update", id, "x", "time" to "22:05").status)
        assertEquals(at(6, 30, day = 2), nextRun(id))
    }

    @Test
    fun severalSmallStepsForwardCountTogether() = runTest {
        h.now = at(22, 0)
        val id = daily()
        assertEquals(RemoteStatus.DONE, run("alarm.update", id, "one", "time" to "04:30").status)
        // Also after a restart of the app.
        executor = newExecutor()
        assertEquals(RemoteStatus.WAITING_FOR_PHONE, run("alarm.update", id, "two", "time" to "02:30").status)
        assertEquals(RemoteStatus.DONE, run("alarm.update", id, "name", "name" to "Job").status)
        assertEquals(at(4, 30, day = 2), nextRun(id))
    }

    // ---- The run that a skip means (#156) ----

    @Test
    fun aSkipAllowedAfterItsRunSkipsNothing() = runTest {
        h.now = at(6, 25)
        val id = daily()
        assertEquals(RemoteStatus.WAITING_FOR_PHONE, run("alarm.skip_next", id, "skip").status)
        ranAndStopped(id)
        h.now = at(6, 33)

        assertEquals(RefusalReason.RUN_PASSED, executor.approve("skip")!!.reason)
        assertNull(h.repository.get(id)!!.skippedDate)
        assertEquals(at(6, 30, day = 2), nextRun(id))
    }

    @Test
    fun aSkipAskedForWhileRingingSkipsNothingAfterTheRun() = runTest {
        val id = ringing()
        assertEquals(RemoteStatus.WAITING_FOR_PHONE, run("alarm.skip_next", id, "skip").status)
        ranAndStopped(id)
        h.now = at(6, 33)

        assertEquals(RefusalReason.RUN_PASSED, executor.approve("skip")!!.reason)
        assertNull(h.repository.get(id)!!.skippedDate)
    }

    @Test
    fun aSkipAllowedInTimeSkipsItsRunAlsoAfterARestart() = runTest {
        h.now = at(6, 5)
        val id = daily()
        run("alarm.skip_next", id, "skip")
        executor = newExecutor()

        assertEquals(RemoteStatus.DONE, executor.approve("skip")!!.status)
        assertEquals(LocalDate.of(2026, 6, 1), h.repository.get(id)!!.skippedDate)
    }

    @Test
    fun aSkipAllowedWhileItsRunRingsStopsIt() = runTest {
        h.now = at(6, 25)
        val id = daily()
        run("alarm.skip_next", id, "skip")
        h.now = at(6, 31)
        h.runPort.running = CurrentRun(id, CurrentRun.RINGING)

        assertEquals(RemoteStatus.DONE, executor.approve("skip")!!.status)
        assertEquals(listOf(id), stopped)
        assertNull(h.repository.get(id)!!.skippedDate)
    }

    @Test
    fun aSkipThatArrivesAfterItsRunIsRefused() = runTest {
        h.now = at(6, 29).plusSeconds(30)
        val id = daily()
        val command = h.command("alarm.skip_next", mapOf("alarmId" to id), "late")
        ranAndStopped(id)
        h.now = at(6, 30).plusSeconds(40)

        assertEquals(RefusalReason.RUN_PASSED, executor.execute(command).reason)
        assertNull(h.repository.get(id)!!.skippedDate)
    }

    @Test
    fun skippingASnoozeKeepsTheNextDay() = runTest {
        h.settings = h.settings.copy(remoteGuardHours = 0)
        val id = ringing()
        snoozed(id)

        assertEquals(RemoteStatus.DONE, run("alarm.skip_next", id).status)
        assertNull(h.repository.get(id)!!.snoozedUntil)
        assertEquals(at(6, 30, day = 2), nextRun(id))
    }

    // ---- Alarms without a run to skip (#157) ----

    private suspend fun once(): Long = controller.create(Alarm(name = "Once", time = LocalTime.of(6, 30), enabled = true))

    @Test
    fun skippingAOneTimeAlarmIsRefusedInEveryPhase() = runTest {
        val id = once()
        val before = h.fingerprint()
        assertEquals(RefusalReason.ONE_TIME, run("alarm.skip_next", id, "ahead").reason)
        listOf(CurrentRun.LIGHT, CurrentRun.RINGING, CurrentRun.SNOOZED).forEach { phase ->
            h.runPort.running = CurrentRun(id, phase)
            assertEquals(phase, RefusalReason.ONE_TIME, run("alarm.skip_next", id, phase).reason)
        }
        // Also when its run is over: the reason that names the way out comes first.
        h.now = at(6, 29).plusSeconds(30)
        val late = h.command("alarm.skip_next", mapOf("alarmId" to id), "late")
        h.runPort.running = null
        h.now = at(6, 30).plusSeconds(40)
        assertEquals(RefusalReason.ONE_TIME, executor.execute(late).reason)

        assertEquals(before, h.fingerprint())
        assertTrue(stopped.isEmpty())
    }

    @Test
    fun skippingAnAlarmThatIsOffIsRefused() = runTest {
        val daily = daily()
        val once = once()
        listOf(daily, once).forEach { controller.setEnabled(it, false) }
        val before = h.fingerprint()

        assertEquals(RefusalReason.ALARM_OFF, run("alarm.skip_next", daily, "daily").reason)
        assertEquals(RefusalReason.ALARM_OFF, run("alarm.skip_next", once, "once").reason)

        assertEquals(before, h.fingerprint())
    }

    @Test
    fun aWaitingSkipChecksAgainWhetherThereIsARunToSkip() = runTest {
        val off = daily()
        val once = daily()
        assertEquals(RemoteStatus.WAITING_FOR_PHONE, run("alarm.skip_next", off, "off").status)
        assertEquals(RemoteStatus.WAITING_FOR_PHONE, run("alarm.skip_next", once, "once").status)
        controller.setEnabled(off, false)
        controller.update(once) { it.copy(repeatDays = emptySet()) }

        assertEquals(RefusalReason.ALARM_OFF, executor.approve("off")!!.reason)
        assertEquals(RefusalReason.ONE_TIME, executor.approve("once")!!.reason)
        assertNull(h.repository.get(once)!!.skippedDate)
        assertEquals(at(6, 30), nextRun(once))
    }

    // ---- Stop and snooze by phase (#160) ----

    @Test
    fun stopWaitsOnlyDuringTheLight() = runTest {
        h.now = at(6, 10)
        val id = daily()
        h.runPort.running = CurrentRun(id, CurrentRun.LIGHT)
        assertEquals(RemoteStatus.WAITING_FOR_PHONE, run("run.stop", id, "light").status)
        assertTrue(h.runPort.calls.isEmpty())
        assertEquals(RemoteStatus.DONE, executor.approve("light")!!.status)
        assertEquals(listOf("stop $id"), h.runPort.calls)

        h.now = at(6, 31)
        h.runPort.running = CurrentRun(id, CurrentRun.RINGING)
        assertEquals(RemoteStatus.DONE, run("run.stop", id, "ringing").status)

        // A snooze that keeps its light on shows as light, but the alarm has rung.
        snoozed(id)
        h.runPort.running = CurrentRun(id, CurrentRun.LIGHT)
        assertEquals(CurrentRun.SNOOZED, executor.snapshot().run!!.phase)
        assertEquals(RemoteStatus.DONE, run("run.stop", id, "snoozed").status)
    }

    @Test
    fun stopDuringTheLightRunsWithTheWindowOff() = runTest {
        h.settings = h.settings.copy(remoteGuardHours = 0)
        h.now = at(6, 10)
        val id = daily()
        h.runPort.running = CurrentRun(id, CurrentRun.LIGHT)
        assertEquals(RemoteStatus.DONE, run("run.stop", id).status)
    }

    @Test
    fun snoozeDuringTheLightIsRefused() = runTest {
        h.now = at(6, 10)
        val id = daily()
        h.runPort.running = CurrentRun(id, CurrentRun.LIGHT)
        assertEquals(RefusalReason.CANNOT_SNOOZE, run("run.snooze", id, "light").reason)
        assertTrue(h.runPort.calls.isEmpty())

        h.now = at(6, 31)
        h.runPort.running = CurrentRun(id, CurrentRun.RINGING)
        assertEquals(RemoteStatus.DONE, run("run.snooze", id, "ringing").status)
    }
}
