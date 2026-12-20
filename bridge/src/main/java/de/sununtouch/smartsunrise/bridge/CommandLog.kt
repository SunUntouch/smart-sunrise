package de.sununtouch.smartsunrise.bridge

import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * One command the bridge handed to the app, for the screen (smart-sunrise#88). It holds what the command and its result
 * say about themselves, never a token, a pairing link or the arguments of the command.
 *
 * @property at epoch milliseconds of the phone when the result was posted (or the final outcome came in).
 * @property id the command ID of the server.
 * @property op the operation, such as `alarm.skip_next`, or null when it could not be read.
 * @property client who sent the command, such as `claude`, or null.
 * @property status the status of the result, such as `done` or `refused`, or null when unreadable.
 * @property reason the reason of a refusal, or null.
 * @property delivered whether the server took the result (HTTP 2xx).
 */
data class CommandLogEntry(
    val at: Long,
    val id: String,
    val op: String?,
    val client: String?,
    val status: String?,
    val reason: String?,
    val delivered: Boolean,
)

/** The last [CommandLog.MAX_ENTRIES] commands of the bridge, newest first. Never throws: the log must not stop a command. */
interface CommandLog {
    /**
     * Adds [entry] on top. An entry with the same ID is replaced, keeping its [CommandLogEntry.op] and
     * [CommandLogEntry.client] when [entry] has none (a final outcome after an approval knows only the ID).
     */
    fun record(entry: CommandLogEntry)

    /** Whether an entry with [id] is in the log. */
    fun contains(id: String): Boolean = entries().any { it.id == id }

    /** The entries, newest first. */
    fun entries(): List<CommandLogEntry>

    /** Forgets every entry, for a new or removed pairing. */
    fun clear()

    /** Limits shared by every log. */
    companion object {
        /** The number of commands kept. */
        const val MAX_ENTRIES = 10

        /** The list [entries] with [entry] merged in as [record] describes, cut to [MAX_ENTRIES]. */
        fun merge(entries: List<CommandLogEntry>, entry: CommandLogEntry): List<CommandLogEntry> {
            val old = entries.firstOrNull { it.id == entry.id }
            val merged = entry.copy(op = entry.op ?: old?.op, client = entry.client ?: old?.client)
            return (listOf(merged) + entries.filter { it.id != entry.id }).take(MAX_ENTRIES)
        }
    }
}

/** A [CommandLog] in memory, for tests. */
class InMemoryCommandLog : CommandLog {
    private var list = emptyList<CommandLogEntry>()

    @Synchronized
    override fun record(entry: CommandLogEntry) {
        list = CommandLog.merge(list, entry)
    }

    @Synchronized
    override fun entries(): List<CommandLogEntry> = list

    @Synchronized
    override fun clear() {
        list = emptyList()
    }
}

/**
 * The real [CommandLog]: a JSON array in [file] (`command_log.json` in `filesDir`), written whole through an
 * [AtomicFile], so a crash halfway leaves the old list. One lock for the whole process, as the fetch job, the report job
 * and the screen each may use their own instance.
 */
class FileCommandLog(file: File) : CommandLog {
    private val atomic = AtomicFile(file)

    override fun record(entry: CommandLogEntry) {
        synchronized(LOCK) {
            val list = CommandLog.merge(read(), entry)
            val stream = try {
                atomic.startWrite()
            } catch (e: IOException) {
                BridgeLog.w(TAG, "Could not open the command log", e)
                return
            }
            try {
                stream.write(toJson(list).toByteArray(Charsets.UTF_8))
                atomic.finishWrite(stream)
            } catch (e: IOException) {
                BridgeLog.w(TAG, "Could not write the command log", e)
                atomic.failWrite(stream)
            }
        }
    }

    override fun entries(): List<CommandLogEntry> = synchronized(LOCK) { read() }

    override fun clear() {
        synchronized(LOCK) { atomic.delete() }
    }

    private fun read(): List<CommandLogEntry> = try {
        fromJson(String(atomic.readFully(), Charsets.UTF_8))
    } catch (e: IOException) {
        emptyList() // No log yet.
    } catch (e: JSONException) {
        BridgeLog.w(TAG, "The command log is damaged; starting a new one", e)
        emptyList()
    }

    /** The file name and the JSON form of the file. */
    companion object {
        private const val TAG = "CommandLog"
        private val LOCK = Any()

        /** The name of the file in `filesDir`. */
        const val FILE_NAME = "command_log.json"

        /** [list] as the JSON text of the file. */
        fun toJson(list: List<CommandLogEntry>): String = JSONArray().apply {
            list.forEach { entry ->
                put(
                    JSONObject()
                        .put("at", entry.at)
                        .put("id", entry.id)
                        .put("op", entry.op ?: JSONObject.NULL)
                        .put("client", entry.client ?: JSONObject.NULL)
                        .put("status", entry.status ?: JSONObject.NULL)
                        .put("reason", entry.reason ?: JSONObject.NULL)
                        .put("delivered", entry.delivered),
                )
            }
        }.toString()

        /** Reads the JSON text of the file; entries without time or ID are left out. */
        fun fromJson(text: String): List<CommandLogEntry> {
            val array = JSONArray(text)
            return (0 until array.length()).mapNotNull { index ->
                val json = array.optJSONObject(index) ?: return@mapNotNull null
                val id = json.optString("id").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                CommandLogEntry(
                    at = json.optLong("at", -1).takeIf { it >= 0 } ?: return@mapNotNull null,
                    id = id,
                    op = json.stringOrNull("op"),
                    client = json.stringOrNull("client"),
                    status = json.stringOrNull("status"),
                    reason = json.stringOrNull("reason"),
                    delivered = json.optBoolean("delivered", false),
                )
            }.take(CommandLog.MAX_ENTRIES)
        }

        private fun JSONObject.stringOrNull(key: String): String? = opt(key) as? String
    }
}
