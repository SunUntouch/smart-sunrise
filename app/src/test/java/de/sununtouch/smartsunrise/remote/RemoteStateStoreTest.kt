package de.sununtouch.smartsunrise.remote

import android.app.Application
import de.sununtouch.smartsunrise.domain.Alarm
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.time.DayOfWeek
import java.time.LocalTime

/** The two files of the remote control: what they keep, and what a damaged one may tell. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RemoteStateStoreTest {
    private val harness = RemoteHarness()
    private val stateFile = File(harness.directory, RemoteStateStore.STATE_FILE)
    private val logFile = File(harness.directory, RemoteStateStore.LOG_FILE)

    @After
    fun tearDown() = harness.close()

    private suspend fun addAlarm(name: String): Long = harness.controller.create(
        Alarm(name = name, time = LocalTime.of(7, 0), repeatDays = DayOfWeek.entries.toSet(), enabled = true),
    )

    /** Everything that went into the log while [block] ran, with the messages of all exceptions and their causes. */
    private fun logged(block: () -> Unit): String {
        ShadowLog.clear()
        block()
        return ShadowLog.getLogs().joinToString("\n") { item ->
            item.msg + generateSequence(item.throwable) { it.cause }.joinToString { " $it" }
        }
    }

    // ---- Damaged files (smart-sunrise#169) ----

    @Test
    fun aDamagedStateTellsNothingOfItsContent() = runTest {
        val id = addAlarm("Secret-Therapy")
        harness.executor.execute(harness.command("alarm.disable", mapOf("alarmId" to id)))
        assertTrue(stateFile.readText().contains("Secret-Therapy"))
        stateFile.writeText(stateFile.readText().dropLast(5))

        val log = logged { assertTrue(RemoteStateStore(harness.directory).undo.isEmpty()) }

        assertTrue(log, log.contains("The remote state was damaged and starts over: JSONException"))
        assertFalse(log, log.contains("Secret-Therapy"))
    }

    @Test
    fun aStateWithAnImpossibleAlarmTellsNothingOfItsContent() = runTest {
        val id = addAlarm("Work")
        harness.executor.execute(harness.command("alarm.disable", mapOf("alarmId" to id)))
        stateFile.writeText(stateFile.readText().replace("\"undoRotationEffect\":null", "\"undoRotationEffect\":\"Secret-Effect\""))
        assertTrue(stateFile.readText().contains("Secret-Effect"))

        val log = logged { assertTrue(RemoteStateStore(harness.directory).undo.isEmpty()) }

        assertTrue(log, log.contains("The remote state held an invalid alarm and starts over: IllegalArgumentException"))
        assertFalse(log, log.contains("Secret-Effect"))
    }

    @Test
    fun aDamagedLogTellsNothingOfItsContent() = runTest {
        harness.executor.execute(harness.command("state.snapshot", id = "secret-id"))
        logFile.writeText(logFile.readText().dropLast(5))

        val log = logged { assertEquals(emptyList<RemoteLogEntry>(), RemoteStateStore(harness.directory).log()) }

        assertTrue(log, log.contains("The remote log was damaged and starts over: JSONException"))
        assertFalse(log, log.contains("secret-id"))
    }
}
