package de.sununtouch.smartsunrise.bridge

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The log of the last commands (smart-sunrise#88): bounded, merged by ID, written where results are posted, no token. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CommandLogTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val file = File(context.filesDir, FileCommandLog.FILE_NAME)
    private val log = LogCapture()

    @After
    fun tearDown() {
        file.delete()
        log.assertClean()
        log.uninstall()
    }

    private fun entry(id: String, at: Long = NOW, op: String? = "alarm.disable", status: String? = "done") =
        CommandLogEntry(at, id, op, "claude", status, null, delivered = true)

    @Test
    fun `the log keeps the newest ten commands, newest first`() {
        val commandLog = FileCommandLog(file)
        (1..15).forEach { commandLog.record(entry("c$it", at = NOW + it)) }

        val entries = FileCommandLog(file).entries()
        assertEquals(CommandLog.MAX_ENTRIES, entries.size)
        assertEquals((15 downTo 6).map { "c$it" }, entries.map { it.id })
    }

    @Test
    fun `a later outcome replaces the entry of the same command and keeps what it knew`() {
        val commandLog = FileCommandLog(file)
        commandLog.record(entry("c1", op = "alarm.skip_next", status = "waiting_for_phone"))
        commandLog.record(entry("c2"))
        commandLog.record(CommandLogEntry(NOW + 60_000, "c1", null, null, "refused", "rejected", delivered = false))

        val entries = commandLog.entries()
        assertEquals(listOf("c1", "c2"), entries.map { it.id })
        assertEquals(
            CommandLogEntry(NOW + 60_000, "c1", "alarm.skip_next", "claude", "refused", "rejected", delivered = false),
            entries.first(),
        )
    }

    @Test
    fun `clearing empties the log and removes the file`() {
        val commandLog = FileCommandLog(file)
        commandLog.record(entry("c1"))
        commandLog.clear()
        assertTrue(commandLog.entries().isEmpty())
        assertFalse(file.exists())
    }

    @Test
    fun `forgetting a pairing drops the approvals not reported yet`() {
        FakeServer().use { server ->
            val app = FakeApp(answer = { question -> statusAnswer(ResultJson.commandId(question)!!, "c7", "done") })
            val engine = engineFor(server, app)
            engine.addConfirmation("c7")
            engine.forgetConfirmations()
            engine.report()
            assertTrue(app.executed.isEmpty())
        }
    }

    @Test
    fun `a damaged file reads as an empty log and is replaced by the next entry`() {
        file.writeText("not json")
        val commandLog = FileCommandLog(file)
        assertTrue(commandLog.entries().isEmpty())

        commandLog.record(entry("c1"))
        assertEquals(listOf("c1"), commandLog.entries().map { it.id })
    }

    @Test
    fun `fetched commands land in the log with their results, and neither file nor log holds the token`() {
        FakeServer().use { server ->
            val disable = command("c1", "alarm.disable")
            val snapshot = command("c2", "state.snapshot")
            server.commands += listOf(disable, snapshot)
            val app = FakeApp(answer = { if (it == disable) refused(it, "locked") else FakeApp.resultFor(it, "done") })
            val commandLog = FileCommandLog(file)

            engineFor(server, app, commandLog = commandLog).poll()

            val entries = commandLog.entries()
            assertEquals(listOf("c2", "c1"), entries.map { it.id })
            assertEquals(CommandLogEntry(NOW, "c1", "alarm.disable", "claude", "refused", "locked", true), entries[1])
            assertEquals("state.snapshot", entries[0].op)
            assertFalse(file.readText().contains(TEST_TOKEN))
        }
    }

    @Test
    fun `a result the server did not take shows as not delivered`() {
        FakeServer().use { server ->
            server.commands += command("c1", "alarm.enable")
            server.postStatus = 409
            val commandLog = InMemoryCommandLog()

            engineFor(server, FakeApp(), commandLog = commandLog).poll()

            assertFalse(commandLog.entries().single().delivered)
        }
    }

    @Test
    fun `a status question of the server only updates the command it asks about`() {
        FakeServer().use { server ->
            val commandLog = InMemoryCommandLog()
            commandLog.record(entry("c1", op = "alarm.skip_next", status = "waiting_for_phone"))
            server.commands += command("q1", "command.status", JSONObject().put("commandId", "c1"))
            server.commands += command("q2", "command.status", JSONObject().put("commandId", "unknown"))
            val app = FakeApp(answer = { question ->
                val target = ResultJson.statusQuestionTarget(question)!!
                statusAnswer(ResultJson.commandId(question)!!, target, "done")
            })

            engineFor(server, app, commandLog = commandLog).poll()

            val only = commandLog.entries().single()
            assertEquals("c1", only.id)
            assertEquals("alarm.skip_next", only.op)
            assertEquals("done", only.status)
        }
    }

    @Test
    fun `an approval reported later updates the log`() {
        FakeServer().use { server ->
            val commandLog = InMemoryCommandLog()
            commandLog.record(entry("c7", op = "alarm.disable", status = "waiting_for_phone"))
            val app = FakeApp(answer = { question -> statusAnswer(ResultJson.commandId(question)!!, "c7", "refused", "rejected") })
            val engine = engineFor(server, app, commandLog = commandLog)

            engine.addConfirmation("c7")
            engine.report()

            val only = commandLog.entries().single()
            assertEquals("refused" to "rejected", only.status to only.reason)
            assertEquals("alarm.disable", only.op)
        }
    }

    @Test
    fun `the time of the last contact is the last answer the server took, a failure keeps it`() {
        val status = InMemoryStatusStore()
        FakeServer().use { server ->
            engineFor(server, FakeApp(), status = status, clock = { NOW }).poll()
        }
        assertEquals(NOW, status.lastContact())

        engineFor(null, FakeApp(), status = status, clock = { NOW + 1 }).poll()
        assertEquals(BridgeState.SERVER_UNREACHABLE, status.last()!!.first)
        assertEquals(NOW, status.lastContact())

        status.clear()
        assertNull(status.lastContact())
        assertNull(status.last())
    }

    @Test
    fun `the stored status keeps state, time and contact, and forgets them on clear`() {
        val store = PrefsStatusStore(context)
        store.record(BridgeState.UNAUTHORIZED, NOW)
        store.recordContact(NOW - 5)
        val again = PrefsStatusStore(context)
        assertEquals(BridgeState.UNAUTHORIZED to NOW, again.last())
        assertEquals(NOW - 5, again.lastContact())

        again.clear()
        assertNull(store.last())
        assertNull(store.lastContact())
    }

    private fun command(id: String, op: String, args: JSONObject = JSONObject()): String = JSONObject()
        .put("id", id)
        .put("op", op)
        .put("args", args)
        .put("issuedAt", NOW)
        .put("expiresAt", NOW + 60_000)
        .put("client", "claude")
        .toString()

    private fun refused(command: String, reason: String): String = JSONObject(FakeApp.resultFor(command, "refused"))
        .put("reason", reason)
        .toString()

    private fun statusAnswer(questionId: String, target: String, status: String, reason: String? = null): String = JSONObject()
        .put("id", questionId)
        .put("status", "done")
        .put("reason", JSONObject.NULL)
        .put("snapshot", JSONObject.NULL)
        .put(
            "outcome",
            JSONObject().put("commandId", target).put("status", status).put("reason", reason ?: JSONObject.NULL).put("at", NOW),
        )
        .toString()
}
