package de.sununtouch.smartsunrise.bridge

import com.sun.net.httpserver.HttpServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import java.io.File
import java.net.InetSocketAddress
import java.util.Collections

/** A token as the server makes them (43 URL-safe characters); its appearance in a log line fails [LogCapture.assertClean]. */
const val TEST_TOKEN = "Zq3vX9_kT-4mB7nR2sW8yL1pD6fH0jC5gA9eU3iO7tY"

/** One request the [FakeServer] got. */
data class Recorded(val method: String, val path: String, val authorization: String?, val body: String)

/**
 * A local test server for the endpoints `/bridge/...`, on `com.sun.net.httpserver` (no new dependency). Commands are
 * handed out in the order of [commands], then 204; every request is recorded.
 *
 * @param expectedToken a request without `Bearer <expectedToken>` gets 401.
 */
class FakeServer(private val expectedToken: String = TEST_TOKEN) : AutoCloseable {
    /** Command bodies `GET /bridge/next` hands out, oldest first. */
    val commands: MutableList<String> = Collections.synchronizedList(mutableListOf())

    /** Every request in order. */
    val requests: MutableList<Recorded> = Collections.synchronizedList(mutableListOf())

    /** Status code of `POST /bridge/result` and `/bridge/snapshot`; [NO_ANSWER] drops the connection instead. */
    @Volatile
    var postStatus = 204

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val body = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            val auth = exchange.requestHeaders.getFirst("Authorization")
            requests += Recorded(exchange.requestMethod, exchange.requestURI.path, auth, body)
            val (status, answer) = when {
                auth != "Bearer $expectedToken" -> 401 to """{"error":"unauthorized"}"""
                exchange.requestMethod == "GET" && exchange.requestURI.path == ServerClient.PATH_NEXT ->
                    synchronized(commands) { if (commands.isEmpty()) 204 to null else 200 to commands.removeAt(0) }
                exchange.requestMethod == "POST" -> postStatus to null
                else -> 404 to null
            }
            if (status == NO_ANSWER) {
                exchange.close()
                return@createContext
            }
            val bytes = answer?.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(status, bytes?.size?.toLong() ?: -1L)
            bytes?.let { exchange.responseBody.write(it) }
            exchange.close()
        }
        start()
    }

    /** The base URL of this server. */
    val url: String get() = "http://127.0.0.1:${server.address.port}"

    /** The requests to [path]. */
    fun to(path: String): List<Recorded> = synchronized(requests) { requests.filter { it.path == path } }

    override fun close() = server.stop(0)

    /** Special values. */
    companion object {
        /** A [postStatus] that closes the connection without any answer. */
        const val NO_ANSWER = -1
    }
}

/**
 * A fake of the app: records each command and answers it with [answer]. [snapshotAnswer] is the answer of `snapshot`.
 * [failWith] makes every call throw, as `ContentResolver.call` does when the app is missing.
 */
class FakeApp(
    var answer: (String) -> String? = { command -> resultFor(command, "done") },
    var snapshotAnswer: String? = null,
) : AppGateway {
    /** Commands handed to the app, exactly as received. */
    val executed = mutableListOf<String>()

    /** How often the snapshot was read. */
    var snapshotCalls = 0

    /** When set, every call throws this. */
    var failWith: RuntimeException? = null

    override fun execute(command: String): String? {
        failWith?.let { throw it }
        executed += command
        return answer(command)
    }

    override fun snapshot(): String? {
        failWith?.let { throw it }
        snapshotCalls++
        return snapshotAnswer
    }

    companion object {
        /** A result with the ID of [command], [status], no reason, no snapshot. */
        fun resultFor(command: String, status: String): String = JSONObject()
            .put("id", ResultJson.commandId(command) ?: "")
            .put("status", status)
            .put("reason", JSONObject.NULL)
            .put("snapshot", JSONObject.NULL)
            .put("outcome", JSONObject.NULL)
            .toString()
    }
}

/** Catches every line of [BridgeLog] while installed. */
class LogCapture {
    /** The caught lines, with level and tag. */
    val lines: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val previous = BridgeLog.sink

    init {
        BridgeLog.sink = { level, tag, message, error ->
            lines += "$level $tag $message ${error?.toString().orEmpty()}"
        }
    }

    /** Fails when any caught line holds [secret]. */
    fun assertClean(secret: String = TEST_TOKEN) {
        synchronized(lines) {
            lines.forEach { assertFalse("Log line shows the token: $it", it.contains(secret)) }
        }
    }

    /** Puts the previous sink back. */
    fun uninstall() {
        BridgeLog.sink = previous
    }
}

/** Builds an engine over [server] and [app] with the token store paired to [server]. */
fun engineFor(
    server: FakeServer?,
    app: AppGateway,
    status: StatusStore = InMemoryStatusStore(),
    commandLog: CommandLog = InMemoryCommandLog(),
    localNetworkAllowed: Boolean = true,
    clock: () -> Long = { NOW },
    paired: Boolean = true,
): BridgeEngine = BridgeEngine(
    tokenStore = InMemoryTokenStore(if (paired) Pairing(server?.url ?: "http://127.0.0.1:9", TEST_TOKEN) else null),
    localNetworkAllowed = { localNetworkAllowed },
    app = app,
    status = status,
    commandLog = commandLog,
    clock = clock,
    newQuestionId = { "b-question" },
)

/** A fixed phone clock: 2026-06-18, the time of the examples. */
const val NOW = 1781762401000L

/** The shared example files of the contract. */
val EXAMPLES_DIR = File("../docs/remote-protocol/examples")

/** Turns JSON text into plain Kotlin values, so that two texts compare by content, not by layout or key order. */
fun jsonValue(text: String): Any? = normalize(JSONObject("{\"v\":$text}").get("v"))

private fun normalize(value: Any?): Any? = when (value) {
    is JSONObject -> value.keys().asSequence().associateWith { normalize(value.get(it)) }
    is JSONArray -> (0 until value.length()).map { normalize(value.get(it)) }
    JSONObject.NULL -> null
    is Number -> value.toLong().takeIf { it.toDouble() == value.toDouble() } ?: value.toDouble()
    else -> value
}
