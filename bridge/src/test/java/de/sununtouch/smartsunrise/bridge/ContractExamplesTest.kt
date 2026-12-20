package de.sununtouch.smartsunrise.bridge

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The bridge against the shared example files of `docs/remote-protocol/examples/` (the contract of app, bridge and
 * server): each command reaches the app byte for byte, each result of the app reaches the server unchanged, and the
 * snapshot and `command.status` answers are read as the contract describes them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContractExamplesTest {
    private val log = LogCapture()

    private val validFiles = EXAMPLES_DIR.listFiles { file -> file.isFile && file.name.endsWith(".json") }.orEmpty().sorted()
    private val invalidFiles = EXAMPLES_DIR.resolve("invalid").listFiles().orEmpty().sorted()

    @After
    fun tearDown() {
        log.assertClean()
        log.uninstall()
    }

    @Test
    fun `the examples are there`() {
        assertTrue("No examples in ${EXAMPLES_DIR.absolutePath}", validFiles.size >= 10)
        assertTrue("No invalid examples", invalidFiles.size >= 5)
    }

    @Test
    fun `every example command goes to the app unchanged and its result to the server unchanged`() {
        for (file in validFiles) {
            val example = JSONObject(file.readText())
            val command = example.getJSONObject("command").toString()
            val result = example.getJSONObject("result").toString()
            FakeServer().use { server ->
                server.commands += command
                val app = FakeApp(answer = { result })

                engineFor(server, app).poll()

                assertEquals(file.name, listOf(command), app.executed)
                val posted = server.to(ServerClient.PATH_RESULT).single().body
                assertEquals(file.name, jsonValue(result), jsonValue(posted))
            }
        }
    }

    @Test
    fun `invalid commands go to the app unchanged, the app decides`() {
        for (file in invalidFiles) {
            val text = file.readText()
            FakeServer().use { server ->
                server.commands += text
                val app = FakeApp(answer = { """{"id":"","status":"refused","reason":"invalid","snapshot":null,"outcome":null}""" })

                engineFor(server, app).poll()

                assertEquals(file.name, listOf(text), app.executed)
                // Reported under the ID the bridge could read; a command without one has nothing to report under.
                val posted = server.to(ServerClient.PATH_RESULT)
                val readableId = ResultJson.commandId(text)
                if (readableId == null) {
                    assertTrue(file.name, posted.isEmpty())
                } else {
                    val body = JSONObject(posted.single().body)
                    assertEquals(file.name, readableId, body.getString("id"))
                    assertEquals(file.name, "invalid", body.getString("reason"))
                }
            }
        }
    }

    @Test
    fun `the snapshot of the snapshot example is what the bridge reports`() {
        val result = JSONObject(EXAMPLES_DIR.resolve("state.snapshot.json").readText()).getJSONObject("result")
        FakeServer().use { server ->
            val app = FakeApp(snapshotAnswer = result.toString())
            engineFor(server, app).report()
            assertEquals(
                jsonValue(result.getJSONObject("snapshot").toString()),
                jsonValue(server.to(ServerClient.PATH_SNAPSHOT).single().body),
            )
        }
    }

    @Test
    fun `the outcome of each command status example becomes the final result of the command asked about`() {
        val files = validFiles.filter { it.name.startsWith("command.status") }
        assertTrue(files.size >= 2)
        for (file in files) {
            val example = JSONObject(file.readText())
            val commandId = example.getJSONObject("command").getJSONObject("args").getString("commandId")
            val result = example.getJSONObject("result")
            val final = ResultJson.finalResultFromStatus(result.toString(), commandId)
            val outcome = result.optJSONObject("outcome")
            if (outcome == null) {
                assertEquals(file.name, null, final)
                continue
            }
            val expected = JSONObject()
                .put("id", commandId)
                .put("status", outcome.getString("status"))
                .put("reason", outcome.get("reason"))
                .put("snapshot", result.get("snapshot"))
                .put("outcome", JSONObject.NULL)
            assertEquals(file.name, jsonValue(expected.toString()), jsonValue(final!!))
        }
    }
}
