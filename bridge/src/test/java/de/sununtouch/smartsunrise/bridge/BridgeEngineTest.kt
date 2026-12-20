package de.sununtouch.smartsunrise.bridge

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Fetching and reporting against a local test HTTP server. Robolectric only for `org.json`. Every test also checks that
 * the token never reached the log.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BridgeEngineTest {
    private val log = LogCapture()
    private val server = FakeServer()

    @After
    fun tearDown() {
        server.close()
        log.assertClean()
        log.uninstall()
    }

    private fun command(id: String, op: String = "alarm.enable", expiresAt: Long = NOW + 60_000): String =
        """{"id":"$id","op":"$op","args":{"alarmId":65},"issuedAt":${expiresAt - 90_000},"expiresAt":$expiresAt,"client":"claude"}"""

    @Test
    fun `poll hands every command to the app and posts each result, until the server has none`() {
        server.commands += listOf(command("c-1"), command("c-2"))
        val app = FakeApp()
        val status = InMemoryStatusStore()

        assertEquals(BridgeState.OK, engineFor(server, app, status).poll())

        assertEquals(listOf(command("c-1"), command("c-2")), app.executed)
        val results = server.to(ServerClient.PATH_RESULT).map { JSONObject(it.body).getString("id") }
        assertEquals(listOf("c-1", "c-2"), results)
        assertEquals(3, server.to(ServerClient.PATH_NEXT).size)
        assertEquals(BridgeState.OK to NOW, status.last())
        assertTrue(server.requests.all { it.authorization == "Bearer $TEST_TOKEN" })
    }

    @Test
    fun `the result of the app goes to the server unchanged`() {
        val answer = """{"id":"c-1","status":"refused","reason":"locked","snapshot":null,"outcome":null}"""
        server.commands += command("c-1")
        engineFor(server, FakeApp(answer = { answer })).poll()
        assertEquals(answer, server.to(ServerClient.PATH_RESULT).single().body)
    }

    @Test
    fun `an expired command is handed on, the app decides`() {
        val expired = command("c-old", expiresAt = NOW - 300_000)
        server.commands += expired
        val app = FakeApp()
        engineFor(server, app).poll()
        assertEquals(listOf(expired), app.executed)
    }

    @Test
    fun `an app that cannot be reached is reported as failed, nothing retried`() {
        server.commands += command("c-1")
        val app = FakeApp().apply { failWith = SecurityException("caller not allowed") }

        assertEquals(BridgeState.APP_UNREACHABLE, engineFor(server, app).poll())

        val posted = JSONObject(server.to(ServerClient.PATH_RESULT).single().body)
        assertEquals("c-1", posted.getString("id"))
        assertEquals("failed", posted.getString("status"))
        assertTrue(posted.isNull("reason") && posted.isNull("snapshot") && posted.isNull("outcome"))
        assertEquals(1, server.to(ServerClient.PATH_RESULT).size)
    }

    @Test
    fun `an answer without ID goes under the ID the bridge read`() {
        server.commands += command("c-1")
        val refused = """{"id":"","status":"refused","reason":"invalid","snapshot":null,"outcome":null}"""
        engineFor(server, FakeApp(answer = { refused })).poll()
        val posted = JSONObject(server.to(ServerClient.PATH_RESULT).single().body)
        assertEquals("c-1", posted.getString("id"))
        assertEquals("invalid", posted.getString("reason"))
    }

    @Test
    fun `a token the server refuses stops at once`() {
        FakeServer(expectedToken = "another-token-the-server-has-now-00000000000").use { other ->
            other.commands += command("c-1")
            val app = FakeApp()
            assertEquals(BridgeState.UNAUTHORIZED, engineFor(other, app).poll())
            assertTrue(app.executed.isEmpty())
            assertEquals(1, other.requests.size)
        }
    }

    @Test
    fun `without the local network permission no request is made`() {
        server.commands += command("c-1")
        val app = FakeApp()
        val status = InMemoryStatusStore()

        val engine = engineFor(server, app, status, localNetworkAllowed = false)
        assertEquals(BridgeState.LOCAL_NETWORK_DENIED, engine.poll())
        assertEquals(BridgeState.LOCAL_NETWORK_DENIED, engine.report())

        assertTrue(server.requests.isEmpty())
        assertTrue(app.executed.isEmpty())
        assertEquals(BridgeState.LOCAL_NETWORK_DENIED to NOW, status.last())
    }

    @Test
    fun `without a pairing nothing happens`() {
        val app = FakeApp()
        assertEquals(BridgeState.NOT_PAIRED, engineFor(server, app, paired = false).poll())
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun `a server that cannot be reached is a state, not an endless wait`() {
        val app = FakeApp()
        val start = System.nanoTime()
        assertEquals(BridgeState.SERVER_UNREACHABLE, engineFor(null, app).poll())
        assertTrue("took too long", System.nanoTime() - start < 11_000_000_000L)
        assertTrue(app.executed.isEmpty())
    }

    @Test
    fun `a result the server refuses is not sent again`() {
        server.postStatus = 409
        server.commands += command("c-1")
        assertEquals(BridgeState.OK, engineFor(server, FakeApp()).poll())
        assertEquals(1, server.to(ServerClient.PATH_RESULT).size)
    }

    @Test
    fun `a result that does not reach the server is never ready`() {
        for (status in listOf(FakeServer.NO_ANSWER, 500, 503, 403)) {
            server.postStatus = status
            server.commands += command("c-$status")
            assertEquals("HTTP $status", BridgeState.SERVER_UNREACHABLE, engineFor(server, FakeApp()).poll())
        }
    }

    @Test
    fun `a snapshot the server fails on is no ready state`() {
        server.postStatus = 502
        val app = FakeApp(snapshotAnswer = """{"id":"","status":"done","reason":null,"snapshot":{"alarms":[]},"outcome":null}""")
        assertEquals(BridgeState.SERVER_UNREACHABLE, engineFor(server, app).report())
    }

    @Test
    fun `poll stops after the limit of commands`() {
        repeat(BridgeEngine.MAX_COMMANDS_PER_POLL + 5) { server.commands += command("c-$it") }
        val app = FakeApp()
        engineFor(server, app).poll()
        assertEquals(BridgeEngine.MAX_COMMANDS_PER_POLL, app.executed.size)
    }

    @Test
    fun `report posts the snapshot of the app`() {
        val snapshot = """{"alarms":[],"run":null,"takenAt":$NOW}"""
        val app = FakeApp(snapshotAnswer = """{"id":"","status":"done","reason":null,"snapshot":$snapshot,"outcome":null}""")

        assertEquals(BridgeState.OK, engineFor(server, app).report())

        assertEquals(jsonValue(snapshot), jsonValue(server.to(ServerClient.PATH_SNAPSHOT).single().body))
    }

    @Test
    fun `report posts nothing while reading is switched off in the app`() {
        val app = FakeApp(snapshotAnswer = """{"id":"","status":"refused","reason":"group_disabled","snapshot":null,"outcome":null}""")
        assertEquals(BridgeState.OK, engineFor(server, app).report())
        assertTrue(server.requests.isEmpty())
        assertEquals(1, app.snapshotCalls)
    }

    @Test
    fun `an approval is asked with command status and posted as the final result of the waiting command`() {
        val snapshot = """{"alarms":[],"run":null,"takenAt":$NOW}"""
        val app = FakeApp(
            answer = {
                """{"id":"b-question","status":"done","reason":null,"snapshot":$snapshot,""" +
                    """"outcome":{"commandId":"c-4","status":"refused","reason":"rejected","at":$NOW}}"""
            },
        )
        val engine = engineFor(server, app)
        engine.addConfirmation("c-4")

        engine.report()

        val question = JSONObject(app.executed.single())
        assertEquals("command.status", question.getString("op"))
        assertEquals("c-4", question.getJSONObject("args").getString("commandId"))
        assertEquals(ResultJson.CLIENT, question.getString("client"))
        assertEquals(NOW, question.getLong("issuedAt"))
        assertEquals(NOW + ResultJson.STATUS_TTL_MS, question.getLong("expiresAt"))

        val final = jsonValue(server.to(ServerClient.PATH_RESULT).single().body)
        val expected = """{"id":"c-4","status":"refused","reason":"rejected","snapshot":$snapshot,"outcome":null}"""
        assertEquals(jsonValue(expected), final)

        // Asked once: a second report does not ask again.
        engine.report()
        assertEquals(1, app.executed.size)
    }

    @Test
    fun `an approval still waiting posts no result`() {
        val app = FakeApp(
            answer = {
                """{"id":"b-question","status":"done","reason":null,"snapshot":null,""" +
                    """"outcome":{"commandId":"c-4","status":"waiting_for_phone","reason":null,"at":$NOW}}"""
            },
        )
        val engine = engineFor(server, app)
        engine.addConfirmation("c-4")
        engine.report()
        assertTrue(server.to(ServerClient.PATH_RESULT).isEmpty())
    }

    @Test
    fun `a missing app during the report is a state`() {
        val app = FakeApp().apply { failWith = IllegalArgumentException("Unknown authority") }
        assertEquals(BridgeState.APP_UNREACHABLE, engineFor(server, app).report())
        assertNull(server.requests.firstOrNull())
    }
}
