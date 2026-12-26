package de.sununtouch.smartsunrise.remote

import de.sununtouch.smartsunrise.backup.AlarmJson
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.SunriseEffect
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate

/**
 * The state of an alarm before and right after a remote change, for [RemoteCommandExecutor.undo].
 *
 * @property previous The full alarm before the change, or null when the command created it.
 * @property validUntil Until when the change can be undone, in epoch milliseconds.
 * @property after The full alarm as the command left it, or null when the command deleted it.
 * @property isAfterKnown Whether [after] is known. An entry that version 1.2.0 stored has none, and such a change is not
 *   undone, as nobody can tell whether the alarm was changed since. It still counts for the guard window.
 * @property stoppedRunAt When the run in progress would have rung that the command stopped, or null when it stopped none. The
 *   service settles that run only a moment later, so [after] is the alarm without its snooze already, and an undo before
 *   this time brings the run back.
 */
data class UndoEntry(
    val commandId: String,
    val alarmId: Long,
    val previous: Alarm?,
    val validUntil: Long,
    val after: Alarm?,
    val isAfterKnown: Boolean = true,
    val stoppedRunAt: Instant? = null,
)

/**
 * A command that waits for a tap on the phone.
 *
 * @property validUntil Until when it can be approved, in epoch milliseconds.
 * @property runDate For [RemoteOp.ALARM_SKIP_NEXT]: the day of the run it means, or null when it means the run in
 *   progress. Null for all other operations.
 */
data class PendingApproval(val command: RemoteCommand, val validUntil: Long, val runDate: LocalDate? = null)

/**
 * One line of the remote protocol log.
 *
 * @property at When the command was handled, in epoch milliseconds.
 * @property op The operation as written in the JSON, or empty if it could not be read or is unknown.
 */
data class RemoteLogEntry(
    val at: Long,
    val commandId: String,
    val client: String,
    val op: String,
    val status: RemoteStatus,
    val reason: RefusalReason?,
) {
    /**
     * Whether the entry counts among the changing commands, which goes by the operation also for a refused command. One
     * without a known operation counts as reading: it changed nothing, and as nothing limits how many of them come in,
     * they must not push out a change (smart-sunrise#162).
     */
    val isChanging: Boolean get() = RemoteOp.fromWire(op)?.isChanging == true
}

/**
 * Keeps the state of the remote control in two JSON files in [directory], as the Room schema must not change:
 * `remote-state.json` (seen IDs, rate limit, undo data, waiting commands) and `remote-log.json` (the last
 * [MAX_CHANGE_ENTRIES] changing and the last [MAX_READ_ENTRIES] reading commands). A damaged file starts over empty. Not thread-safe; [RemoteCommandExecutor] calls it
 * under its lock.
 */
class RemoteStateStore(private val directory: File) {
    private val stateFile get() = File(directory, STATE_FILE)
    private val logFile get() = File(directory, LOG_FILE)

    /** When each seen command ID was seen, in epoch milliseconds. */
    val seen: MutableMap<String, Long> = mutableMapOf()

    /** When each changing command passed the rate limit, in epoch milliseconds. */
    val changes: MutableList<Long> = mutableListOf()

    /** The changes that can still be undone. */
    val undo: MutableList<UndoEntry> = mutableListOf()

    /** The commands that wait for a tap on the phone. */
    val pending: MutableList<PendingApproval> = mutableListOf()

    init {
        load()
    }

    private fun load() {
        val text = readOrNull(stateFile) ?: return
        try {
            val json = JSONObject(text)
            json.optJSONObject("seen")?.let { seenJson ->
                seenJson.keys().forEach { seen[it] = seenJson.getLong(it) }
            }
            json.optJSONArray("changes")?.let { array -> (0 until array.length()).forEach { changes += array.getLong(it) } }
            json.optJSONArray("undo")?.let { array ->
                (0 until array.length()).map(array::getJSONObject).forEach { entry ->
                    undo += UndoEntry(
                        commandId = entry.getString("commandId"),
                        alarmId = entry.getLong("alarmId"),
                        previous = entry.optJSONObject("previous")?.let(::decodeAlarm),
                        validUntil = entry.getLong("validUntil"),
                        after = entry.optJSONObject("after")?.let(::decodeAlarm),
                        isAfterKnown = entry.has("after"),
                        stoppedRunAt = entry.longOrNull("stoppedRunAt")?.let(Instant::ofEpochMilli),
                    )
                }
            }
            json.optJSONArray("pending")?.let { array ->
                (0 until array.length()).map(array::getJSONObject).forEach { entry ->
                    val parsed = RemoteJson.parseCommand(entry.getJSONObject("command").toString())
                    val runDate = entry.longOrNull("runDate")?.let(LocalDate::ofEpochDay)
                    if (parsed is ParsedCommand.Valid) pending += PendingApproval(parsed.command, entry.getLong("validUntil"), runDate)
                }
            }
        } catch (e: JSONException) {
            logDamage("The remote state was damaged and starts over", e)
            clearMemory()
        } catch (e: IllegalArgumentException) {
            logDamage("The remote state held an invalid alarm and starts over", e)
            clearMemory()
        } catch (e: DateTimeException) {
            logDamage("The remote state held a day that does not exist and starts over", e)
            clearMemory()
        }
    }

    /**
     * Logs only the class of [error]. The messages of `org.json` carry the text they read, which is the whole file with
     * the names and times of the alarms, and the file log can be exported and passed on (smart-sunrise#169).
     */
    private fun logDamage(message: String, error: Exception) = AppLog.w(TAG, "$message: ${error.javaClass.simpleName}")

    private fun clearMemory() {
        seen.clear()
        changes.clear()
        undo.clear()
        pending.clear()
    }

    /** Writes the state to its file. */
    fun save() {
        val json = JSONObject()
            .put("seen", JSONObject(seen as Map<*, *>))
            .put("changes", JSONArray(changes))
            .put(
                "undo",
                JSONArray(
                    undo.map {
                        JSONObject()
                            .put("commandId", it.commandId)
                            .put("alarmId", it.alarmId)
                            .put("previous", it.previous?.let(::encodeAlarm) ?: JSONObject.NULL)
                            .put("validUntil", it.validUntil)
                            .put("stoppedRunAt", it.stoppedRunAt?.toEpochMilli())
                            // Without the key, the state after the command counts as unknown.
                            .apply { if (it.isAfterKnown) put("after", it.after?.let(::encodeAlarm) ?: JSONObject.NULL) }
                    },
                ),
            )
            .put(
                "pending",
                JSONArray(
                    pending.map {
                        JSONObject()
                            .put("command", RemoteJson.commandToJson(it.command))
                            .put("validUntil", it.validUntil)
                            .put("runDate", it.runDate?.toEpochDay() ?: JSONObject.NULL)
                    },
                ),
            )
        write(stateFile, json.toString())
    }

    /** The log, oldest first. */
    fun log(): List<RemoteLogEntry> {
        val text = readOrNull(logFile) ?: return emptyList()
        return try {
            val array = JSONArray(text)
            (0 until array.length()).map(array::getJSONObject).mapNotNull { entry ->
                RemoteLogEntry(
                    at = entry.getLong("at"),
                    commandId = entry.getString("id"),
                    client = entry.getString("client"),
                    op = entry.getString("op"),
                    status = RemoteStatus.fromWire(entry.getString("status")) ?: return@mapNotNull null,
                    reason = entry.optString("reason").takeIf { it.isNotEmpty() }?.let(RefusalReason::fromWire),
                )
            }
        } catch (e: JSONException) {
            logDamage("The remote log was damaged and starts over", e)
            emptyList()
        }
    }

    /**
     * Adds [entry] to the log, which stays one list in the order of time. Changing and reading commands each drop only the
     * oldest of their own, so that no number of reads pushes out the trace of a change, which `command.status` needs too
     * (smart-sunrise#162).
     */
    fun appendLog(entry: RemoteLogEntry) {
        var changes = 0
        var reads = 0
        val newestFirst = (log() + entry).asReversed().filter {
            if (it.isChanging) ++changes <= MAX_CHANGE_ENTRIES else ++reads <= MAX_READ_ENTRIES
        }
        val array = JSONArray(
            newestFirst.asReversed().map {
                JSONObject()
                    .put("at", it.at)
                    .put("id", it.commandId)
                    .put("client", it.client)
                    .put("op", it.op)
                    .put("status", it.status.wire)
                    .put("reason", it.reason?.wire ?: JSONObject.NULL)
            },
        )
        write(logFile, array.toString())
    }

    private fun readOrNull(file: File): String? = try {
        if (file.isFile) file.readText() else null
    } catch (e: IOException) {
        AppLog.w(TAG, "Could not read ${file.name}", e)
        null
    }

    private fun write(file: File, text: String) {
        try {
            directory.mkdirs()
            val temporary = File(directory, "${file.name}.tmp")
            temporary.writeText(text)
            if (!temporary.renameTo(file)) {
                file.writeText(text)
                temporary.delete()
            }
        } catch (e: IOException) {
            AppLog.w(TAG, "Could not write ${file.name}", e)
        }
    }

    /**
     * The backup format leaves out the ID and the state of runs, which an undo has to bring back as well, so they are
     * written next to it.
     */
    private fun encodeAlarm(alarm: Alarm): JSONObject = AlarmJson.encode(alarm)
        .put(KEY_ID, alarm.id)
        .put(KEY_SNOOZED_UNTIL, alarm.snoozedUntil?.toEpochMilli() ?: JSONObject.NULL)
        .put(KEY_WAKE_AFTER_RUN, alarm.wakeAtAfterRun?.toEpochMilli() ?: JSONObject.NULL)
        .put(KEY_UNANSWERED, alarm.unansweredRuns)
        .put(KEY_SNOOZE_COUNT, alarm.snoozeCount)
        .put(KEY_ROTATION_EFFECT, alarm.lastRotationEffect?.name ?: JSONObject.NULL)
        .put(KEY_ROTATION_DAY, alarm.lastRotationDay?.toEpochDay() ?: JSONObject.NULL)
        .put(KEY_SKIPPED_DAY, alarm.skippedDate?.toEpochDay() ?: JSONObject.NULL)

    private fun decodeAlarm(json: JSONObject): Alarm = AlarmJson.decode(json).copy(
        id = json.getLong(KEY_ID),
        snoozedUntil = json.longOrNull(KEY_SNOOZED_UNTIL)?.let(Instant::ofEpochMilli),
        wakeAtAfterRun = json.longOrNull(KEY_WAKE_AFTER_RUN)?.let(Instant::ofEpochMilli),
        unansweredRuns = json.getInt(KEY_UNANSWERED),
        snoozeCount = json.getInt(KEY_SNOOZE_COUNT),
        lastRotationEffect = json.optString(KEY_ROTATION_EFFECT).takeIf { it.isNotEmpty() && !json.isNull(KEY_ROTATION_EFFECT) }
            ?.let(SunriseEffect::valueOf),
        lastRotationDay = json.longOrNull(KEY_ROTATION_DAY)?.let(LocalDate::ofEpochDay),
        skippedDate = json.longOrNull(KEY_SKIPPED_DAY)?.let(LocalDate::ofEpochDay),
    )

    private fun JSONObject.longOrNull(name: String): Long? = if (isNull(name)) null else getLong(name)

    companion object {
        private const val KEY_ID = "undoId"
        private const val KEY_SNOOZED_UNTIL = "undoSnoozedUntil"
        private const val KEY_WAKE_AFTER_RUN = "undoWakeAtAfterRun"
        private const val KEY_UNANSWERED = "undoUnansweredRuns"
        private const val KEY_SNOOZE_COUNT = "undoSnoozeCount"
        private const val KEY_ROTATION_EFFECT = "undoRotationEffect"
        private const val KEY_ROTATION_DAY = "undoRotationDay"
        private const val KEY_SKIPPED_DAY = "undoSkippedDay"
        private const val TAG = "RemoteStateStore"

        /** The file of the state, in the folder given. */
        const val STATE_FILE = "remote-state.json"

        /** The file of the log, in the folder given. */
        const val LOG_FILE = "remote-log.json"

        /** How many changing commands the log keeps. */
        const val MAX_CHANGE_ENTRIES = 200

        /** How many reading commands the log keeps, apart from the changing ones. */
        const val MAX_READ_ENTRIES = 50
    }
}
