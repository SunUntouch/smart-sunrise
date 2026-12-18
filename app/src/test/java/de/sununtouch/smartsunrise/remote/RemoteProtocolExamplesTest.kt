package de.sununtouch.smartsunrise.remote

import android.app.Application
import de.sununtouch.smartsunrise.domain.Alarm
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalTime
import kotlin.random.Random

/** Checks the example files of `docs/remote-protocol/examples`, which are the contract for bridge and server too. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RemoteProtocolExamplesTest {

    private val harness = RemoteHarness()

    @After
    fun tearDown() = harness.close()

    private val validFiles = EXAMPLES_DIR.listFiles { file -> file.isFile && file.name.endsWith(".json") }.orEmpty().sorted()
    private val invalidFiles = File(EXAMPLES_DIR, "invalid").listFiles().orEmpty().sorted()

    @Test
    fun everyOperationHasAnExample() {
        assertTrue("No examples in ${EXAMPLES_DIR.absolutePath}", validFiles.isNotEmpty())
        val ops = validFiles.map { JSONObject(it.readText()).getJSONObject("command").getString("op") }.toSet()
        assertEquals(RemoteOp.entries.map { it.wire }.toSet(), ops)
    }

    @Test
    fun everyValidExampleIsReadAndWrittenBackTheSame() {
        validFiles.forEach { file ->
            val json = JSONObject(file.readText())
            val commandText = json.getJSONObject("command").toString()
            val parsed = RemoteJson.parseCommand(commandText)
            assertTrue("${file.name}: $parsed", parsed is ParsedCommand.Valid)
            val command = (parsed as ParsedCommand.Valid).command
            assertEquals(file.name, command, (RemoteJson.parseCommand(RemoteJson.commandToJson(command).toString()) as ParsedCommand.Valid).command)

            val result = RemoteJson.parseResult(json.getJSONObject("result").toString())
            assertNotNull("${file.name}: result", result)
            assertEquals(file.name, command.id, result!!.id)
            assertTrue(file.name, result.status != RemoteStatus.NOT_REACHED && result.status != RemoteStatus.EXPIRED)
            assertEquals(file.name, setOf("id", "status", "reason", "snapshot", "outcome"), json.getJSONObject("result").keys().asSequence().toSet())
            assertEquals(file.name, command.op == RemoteOp.COMMAND_STATUS && result.status == RemoteStatus.DONE, result.outcome != null)
        }
    }

    @Test
    fun everyInvalidExampleIsRefusedAndChangesNothing() = runTest {
        assertTrue(invalidFiles.size >= 10)
        harness.controller.create(Alarm(id = 0, time = LocalTime.of(7, 0), enabled = true))
        val before = harness.fingerprint()

        invalidFiles.forEach { file ->
            val text = file.readText()
            assertTrue(file.name, RemoteJson.parseCommand(text) is ParsedCommand.Invalid)
            val result = harness.executor.execute(text)
            assertEquals(file.name, RemoteStatus.REFUSED, result.status)
            assertEquals(file.name, RefusalReason.INVALID, result.reason)
        }

        assertEquals(before, harness.fingerprint())
    }

    /** Randomly broken commands, with a fixed seed so a failure can be reproduced. */
    @Test
    fun brokenJsonNeverThrowsAndNeverChangesAnything() = runTest {
        val id = harness.controller.create(Alarm(time = LocalTime.of(7, 0), enabled = true))
        harness.settings = harness.settings.copy(remoteGroup2Enabled = false, remoteGroup3Enabled = false, remoteGroup4Enabled = false)
        val before = harness.fingerprint()
        val random = Random(SEED)
        val seeds = validFiles.map { JSONObject(it.readText()).getJSONObject("command").toString() } +
            harness.command("alarm.delete", mapOf("alarmId" to id))
        val alphabet = "{}[]\",:0123456789-.eEtruefalsn \\u"

        repeat(FUZZ_ROUNDS) { round ->
            val text = StringBuilder(seeds[random.nextInt(seeds.size)])
            repeat(1 + random.nextInt(4)) {
                val at = random.nextInt(text.length + 1)
                when (random.nextInt(3)) {
                    0 -> if (text.isNotEmpty()) text.deleteCharAt(at.coerceAtMost(text.length - 1))
                    1 -> text.insert(at, alphabet[random.nextInt(alphabet.length)])
                    else -> text.setLength(at)
                }
            }
            val result = harness.executor.execute(text.toString())
            assertTrue("round $round: $result", result.status == RemoteStatus.REFUSED || result.status == RemoteStatus.DONE)
        }

        // Only reading is on, so whatever the fuzzing produced cannot have changed anything.
        assertEquals(before, harness.fingerprint())
    }

    private companion object {
        /** Unit tests run in the folder of the module. */
        val EXAMPLES_DIR = File("../docs/remote-protocol/examples")
        const val SEED = 84L
        const val FUZZ_ROUNDS = 500
    }
}
