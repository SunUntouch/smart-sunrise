package de.sununtouch.smartsunrise.remote

import android.app.Application
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.DismissTaskKind
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalTime

/**
 * The answer to every command in every phase of a run, as the tables of `docs/remote-protocol.md` have it, so that "done"
 * is only said when something was done (smart-sunrise#161). What the service publishes in these phases, and that it then
 * does what the answer says, is checked by `RunInServiceTest`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RemoteRunPhaseTest {
    private val h = RemoteHarness()

    init {
        // The guard window is on, and 06:30 is close.
        h.settings = h.settings.copy(remoteGuardHours = 12)
    }

    @After
    fun tearDown() = h.close()

    /** Where the alarm of 06:30 is, seen by what the port reports and what is stored. */
    private enum class Phase(val isSnoozeStored: Boolean, val run: (Long) -> CurrentRun?) {
        NO_RUN(false, { null }),
        LIGHT(false, { CurrentRun(it, CurrentRun.LIGHT) }),
        LIGHT_ENDED(false, { CurrentRun(it, CurrentRun.LIGHT, canEndLight = false) }),
        RINGING(false, { CurrentRun(it, CurrentRun.RINGING) }),

        /** The run began with its last snooze used up, which the stored alarm no longer shows after a change. */
        RINGING_FOR_THE_LAST_TIME(false, { CurrentRun(it, CurrentRun.RINGING, canSnooze = false) }),
        SNOOZED_IN_THE_DARK(true, { CurrentRun(it, CurrentRun.SNOOZED) }),
        SNOOZED_WITH_LIGHT(true, { CurrentRun(it, CurrentRun.SNOOZED, canEndLight = true) }),

        /** The service has not published the snooze yet, only the stored alarm tells. */
        SNOOZED_WITH_LIGHT_SHOWN_AS_LIGHT(true, { CurrentRun(it, CurrentRun.LIGHT) }),

        /** After Android ended the app: nothing runs that a command could reach, and `run` of the snapshot is null. */
        SNOOZED_AS_SYSTEM_ALARM(true, { null }),
    }

    private val commands = listOf(
        "run.snooze", "run.end_light", "run.stop",
        "alarm.skip_next", "alarm.disable", "alarm.delete", "alarm.update", "alarm.enable", "alarm.cancel_skip",
    )

    private suspend fun alarmIn(phase: Phase, task: Boolean = false): Long {
        val id = h.controller.create(
            Alarm(
                name = "Work",
                time = LocalTime.of(6, 30),
                repeatDays = DayOfWeek.entries.toSet(),
                enabled = true,
                dismissTask = if (task) DismissTask(DismissTaskKind.MATH) else DismissTask(),
            ),
        )
        if (phase.isSnoozeStored) h.controller.onRunSnoozed(id)
        h.runPort.running = phase.run(id)
        h.runPort.calls.clear()
        return id
    }

    private suspend fun answer(op: String, id: Long): RemoteResult {
        // Each answer stands for itself, so neither the rate limit nor an earlier change that can be undone may count.
        h.directory.listFiles().orEmpty().forEach { it.delete() }
        val args = if (op == "alarm.update") mapOf("alarmId" to id, "name" to "Job") else mapOf("alarmId" to id)
        return h.newExecutor().execute(h.command(op, args))
    }

    @Test
    fun everyCommandInEveryPhaseGetsAnHonestAnswer() = runTest {
        val table = mapOf(
            // Snooze, end light, stop, then skip, off, delete, rename, on, take back a skip.
            Phase.NO_RUN to "not_running not_running not_running waits waits waits done done done",
            Phase.LIGHT to "cannot_snooze done waits waits waits waits done done done",
            Phase.LIGHT_ENDED to "cannot_snooze no_light waits waits waits waits done done done",
            Phase.RINGING to "done no_light done waits waits waits done done done",
            Phase.RINGING_FOR_THE_LAST_TIME to "cannot_snooze no_light done waits waits waits done done done",
            Phase.SNOOZED_IN_THE_DARK to "already_snoozing no_light done waits waits waits waits waits done",
            Phase.SNOOZED_WITH_LIGHT to "already_snoozing done done waits waits waits waits waits done",
            Phase.SNOOZED_WITH_LIGHT_SHOWN_AS_LIGHT to "already_snoozing done done waits waits waits waits waits done",
            Phase.SNOOZED_AS_SYSTEM_ALARM to "not_running not_running not_running waits waits waits waits waits done",
        )
        assertEquals("every phase", Phase.entries.toSet(), table.keys)

        val answers = table.keys.associateWith { phase ->
            commands.map { op ->
                val result = answer(op, alarmIn(phase))
                val isRunCommand = op.startsWith("run.")
                assertEquals("$phase $op reaches the run only when done", isRunCommand && result.status == RemoteStatus.DONE, h.runPort.calls.isNotEmpty())
                result.reason?.wire ?: if (result.status == RemoteStatus.WAITING_FOR_PHONE) "waits" else result.status.wire
            }.joinToString(" ")
        }

        assertEquals(table.entries.joinToString("\n"), answers.entries.joinToString("\n"))
    }

    @Test
    fun aRunThatCannotBeReachedIsNotDone() = runTest {
        h.runPort.isReachable = false
        mapOf("run.snooze" to Phase.RINGING, "run.end_light" to Phase.LIGHT, "run.stop" to Phase.RINGING).forEach { (op, phase) ->
            assertEquals(op, RemoteStatus.FAILED, answer(op, alarmIn(phase)).status)
        }
        assertEquals("with a task", RemoteStatus.FAILED, answer("run.stop", alarmIn(Phase.RINGING, task = true)).status)

        h.runPort.isReachable = true
        assertEquals(RemoteStatus.TASK_ON_PHONE, answer("run.stop", alarmIn(Phase.RINGING, task = true)).status)
        assertTrue(h.runPort.calls.isNotEmpty())
    }

    /** The service asks for the task that the run began with, also when it was switched on or off on the phone since. */
    @Test
    fun theRunTellsWhetherStoppingNeedsATask() = runTest {
        val off = alarmIn(Phase.RINGING, task = false)
        h.runPort.running = CurrentRun(off, CurrentRun.RINGING, needsTask = true)
        val asked = answer("run.stop", off)
        assertEquals(RemoteStatus.TASK_ON_PHONE, asked.status)
        assertEquals(true, asked.snapshot?.run?.taskRequired)

        val on = alarmIn(Phase.RINGING, task = true)
        h.runPort.running = CurrentRun(on, CurrentRun.RINGING, needsTask = false)
        val stopped = answer("run.stop", on)
        assertEquals(RemoteStatus.DONE, stopped.status)
        assertEquals(false, stopped.snapshot?.run?.taskRequired)
    }
}
