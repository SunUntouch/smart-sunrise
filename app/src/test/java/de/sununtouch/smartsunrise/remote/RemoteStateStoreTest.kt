package de.sununtouch.smartsunrise.remote

import android.app.Application
import de.sununtouch.smartsunrise.domain.Alarm
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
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

    @Test
    fun aDayThatNoCalendarKnowsStartsOverInsteadOfFailing() = runTest {
        val id = addAlarm("Secret name")
        harness.executor.execute(harness.command("alarm.skip_next", mapOf("alarmId" to id)))
        val state = JSONObject(stateFile.readText())
        state.getJSONArray("undo").getJSONObject(0).getJSONObject("previous").put("undoSkippedDay", Long.MAX_VALUE)
        stateFile.writeText(state.toString())

        val log = logged {
            val store = RemoteStateStore(harness.directory)
            assertTrue(store.undo.isEmpty() && store.seen.isEmpty() && store.changes.isEmpty())
        }

        assertTrue(log, "DateTimeException" in log)
        assertFalse(log, Long.MAX_VALUE.toString() in log)
    }

    // ---- Changes and reads apart (smart-sunrise#162) ----

    private fun entry(id: String, op: String, at: Long = 0) = RemoteLogEntry(at, id, "test", op, RemoteStatus.DONE, null)

    @Test
    fun theLogKeepsChangesAndReadsApartInTheirOrder() {
        val store = RemoteStateStore(harness.directory)
        repeat(210) {
            store.appendLog(entry("change-$it", "alarm.enable", at = 2L * it))
            store.appendLog(entry("read-$it", if (it % 2 == 0) "state.snapshot" else "command.status", at = 2L * it + 1))
        }

        val log = store.log()

        assertEquals((10..209).map { "change-$it" }, log.map { it.commandId }.filter { it.startsWith("change") })
        assertEquals((160..209).map { "read-$it" }, log.map { it.commandId }.filter { it.startsWith("read") })
        assertEquals("in the order they came", log.sortedBy { it.at }, log)
    }

    @Test
    fun anOperationThatCannotBeReadOrIsUnknownCountsAsReading() {
        val store = RemoteStateStore(harness.directory)
        store.appendLog(entry("change", "run.stop"))
        repeat(300) { store.appendLog(entry("junk-$it", if (it % 2 == 0) "" else "alarm.explode")) }

        assertEquals("change", store.log().first().commandId)
        assertEquals(1 + RemoteStateStore.MAX_READ_ENTRIES, store.log().size)
    }

    @Test
    fun aLogOfAnEarlierVersionIsKept() {
        // 200 commands of all kinds in one list, as version 1.2.0 wrote them.
        val old = (0 until 200).joinToString(",", "[", "]") {
            val op = if (it % 2 == 0) "alarm.disable" else "state.snapshot"
            """{"at":$it,"id":"old-$it","client":"claude","op":"$op","status":"refused","reason":"locked"}"""
        }
        logFile.writeText(old)
        val store = RemoteStateStore(harness.directory)
        assertEquals(200, store.log().size)

        store.appendLog(entry("new", "state.snapshot", at = 200))

        val log = store.log()
        assertEquals(100, log.count { it.op == "alarm.disable" })
        assertEquals(RefusalReason.LOCKED, log.first().reason)
        assertEquals(RemoteStateStore.MAX_READ_ENTRIES, log.count { it.op == "state.snapshot" })
        assertEquals("new", log.last().commandId)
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
