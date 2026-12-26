package de.sununtouch.smartsunrise.remote

import de.sununtouch.smartsunrise.domain.NextAlarmCalculator
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.Locale

/** What reading a command gave: the command, or the ID of a command that is not well-formed (empty if unreadable). */
sealed interface ParsedCommand {
    /** A well-formed command. */
    data class Valid(val command: RemoteCommand) : ParsedCommand

    /** A command that has to be refused as `invalid`, with its ID and its operation if they could be read, else empty. */
    data class Invalid(val id: String, val op: String = "") : ParsedCommand
}

/**
 * Reads and writes the JSON of the remote protocol, with `org.json` like the backup. Reading never throws: anything
 * that does not match `docs/remote-protocol.md` exactly gives [ParsedCommand.Invalid].
 */
object RemoteJson {
    /** How long a command may live, from `issuedAt` to `expiresAt`. */
    const val MAX_TTL_MILLIS = 90_000L

    /** The longest ID and client name accepted. */
    const val MAX_ID_LENGTH = 64

    /** The longest alarm name accepted. */
    const val MAX_NAME_LENGTH = 100

    /** The lead minutes accepted for the light. */
    val LEAD_MINUTES_RANGE = 0..NextAlarmCalculator.MAX_LEAD_MINUTES

    private val TIME_PATTERN = Regex("""([01]\d|2[0-3]):[0-5]\d""")
    private val FIELD_NAMES = setOf("time", "days", "name", "light", "leadMinutes")

    /** Reads one command from [text]. */
    fun parseCommand(text: String): ParsedCommand {
        val json = try {
            JSONObject(text)
        } catch (e: JSONException) {
            return ParsedCommand.Invalid("")
        }
        return try {
            parseCommand(json)
        } catch (e: RuntimeException) {
            // Any surprise in a value counts as a broken command, never as a crash.
            ParsedCommand.Invalid(json.opt("id") as? String ?: "", opOf(json)?.wire.orEmpty())
        }
    }

    private fun opOf(json: JSONObject): RemoteOp? = (json.opt("op") as? String)?.let(RemoteOp::fromWire)

    private fun parseCommand(json: JSONObject): ParsedCommand {
        val op = opOf(json)
        val id = json.opt("id") as? String
        if (id.isNullOrBlank() || id.length > MAX_ID_LENGTH) return ParsedCommand.Invalid("", op?.wire.orEmpty())
        val invalid = ParsedCommand.Invalid(id, op?.wire.orEmpty())
        if (op == null) return invalid
        val issuedAt = json.integer("issuedAt") ?: return invalid
        val expiresAt = json.integer("expiresAt") ?: return invalid
        if (expiresAt <= issuedAt || expiresAt - issuedAt > MAX_TTL_MILLIS) return invalid
        val client = json.opt("client") as? String
        if (client.isNullOrBlank() || client.length > MAX_ID_LENGTH) return invalid
        val args = when (val raw = json.opt("args")) {
            null -> JSONObject()
            is JSONObject -> raw
            else -> return invalid
        }

        val allowed = when (op) {
            RemoteOp.STATE_SNAPSHOT -> emptySet()
            RemoteOp.COMMAND_STATUS -> setOf("commandId")
            RemoteOp.ALARM_CREATE -> FIELD_NAMES
            RemoteOp.ALARM_UPDATE -> FIELD_NAMES + "alarmId"
            else -> setOf("alarmId")
        }
        if (args.keys().asSequence().any { it !in allowed }) return invalid

        val alarmId = if (op.needsAlarmId) {
            args.integer("alarmId")?.takeIf { it > 0 } ?: return invalid
        } else {
            null
        }
        val fields = if (op == RemoteOp.ALARM_CREATE || op == RemoteOp.ALARM_UPDATE) {
            parseFields(args) ?: return invalid
        } else {
            AlarmFields()
        }
        if (op == RemoteOp.ALARM_CREATE && fields.time == null) return invalid
        if (op == RemoteOp.ALARM_UPDATE && fields.isEmpty) return invalid
        val targetId = if (op == RemoteOp.COMMAND_STATUS) {
            (args.opt("commandId") as? String)?.takeIf { it.isNotBlank() && it.length <= MAX_ID_LENGTH } ?: return invalid
        } else {
            null
        }
        return ParsedCommand.Valid(RemoteCommand(id, op, alarmId, fields, issuedAt, expiresAt, client, targetId))
    }

    /** The alarm fields in [args], or null when one of them has the wrong type or value. */
    private fun parseFields(args: JSONObject): AlarmFields? {
        val time = if (args.has("time")) {
            val text = args.opt("time") as? String ?: return null
            if (!TIME_PATTERN.matches(text)) return null
            LocalTime.parse(text)
        } else {
            null
        }
        val days = if (args.has("days")) {
            val array = args.opt("days") as? JSONArray ?: return null
            val numbers = (0 until array.length()).map { index ->
                array.opt(index).asInteger()?.takeIf { it in 1L..7L } ?: return null
            }
            if (numbers.toSet().size != numbers.size) return null
            numbers.map { DayOfWeek.of(it.toInt()) }.toSet()
        } else {
            null
        }
        val name = if (args.has("name")) {
            (args.opt("name") as? String)?.takeIf { it.length <= MAX_NAME_LENGTH } ?: return null
        } else {
            null
        }
        val light = if (args.has("light")) args.opt("light") as? Boolean ?: return null else null
        val lead = if (args.has("leadMinutes")) {
            args.integer("leadMinutes")?.takeIf { it in LEAD_MINUTES_RANGE.first..LEAD_MINUTES_RANGE.last } ?: return null
        } else {
            null
        }
        return AlarmFields(time, days, name, light, lead?.toInt())
    }

    /** A whole number under [name], or null for any other type, also for a number given as text or with a fraction. */
    private fun JSONObject.integer(name: String): Long? = opt(name).asInteger()

    private fun Any?.asInteger(): Long? = when (this) {
        is Int -> toLong()
        is Long -> this
        else -> null
    }

    /** Writes [command] as JSON. */
    fun commandToJson(command: RemoteCommand): JSONObject {
        val args = JSONObject()
        command.alarmId?.let { args.put("alarmId", it) }
        val fields = command.fields
        fields.time?.let { args.put("time", String.format(Locale.ROOT, "%02d:%02d", it.hour, it.minute)) }
        fields.days?.let { days -> args.put("days", JSONArray(days.map { it.value }.sorted())) }
        fields.name?.let { args.put("name", it) }
        fields.light?.let { args.put("light", it) }
        fields.leadMinutes?.let { args.put("leadMinutes", it) }
        command.targetId?.let { args.put("commandId", it) }
        return JSONObject()
            .put("id", command.id)
            .put("op", command.op.wire)
            .put("args", args)
            .put("issuedAt", command.issuedAt)
            .put("expiresAt", command.expiresAt)
            .put("client", command.client)
    }

    /** Writes [result] as JSON. Absent values are written as `null`, so every key is always there. */
    fun resultToJson(result: RemoteResult): JSONObject = JSONObject()
        .put("id", result.id)
        .put("status", result.status.wire)
        .put("reason", result.reason?.wire ?: JSONObject.NULL)
        .put("snapshot", result.snapshot?.let(::snapshotToJson) ?: JSONObject.NULL)
        .put("outcome", result.outcome?.let(::outcomeToJson) ?: JSONObject.NULL)

    private fun outcomeToJson(outcome: CommandOutcome): JSONObject = JSONObject()
        .put("commandId", outcome.commandId)
        .put("status", outcome.status.wire)
        .put("reason", outcome.reason?.wire ?: JSONObject.NULL)
        .put("at", outcome.at)

    /** Writes [snapshot] as JSON. */
    fun snapshotToJson(snapshot: RemoteSnapshot): JSONObject = JSONObject()
        .put("alarms", JSONArray(snapshot.alarms.map(::alarmToJson)))
        .put("run", snapshot.run?.let(::runToJson) ?: JSONObject.NULL)
        .put("takenAt", snapshot.takenAt)

    private fun alarmToJson(alarm: SnapshotAlarm): JSONObject = JSONObject()
        .put("id", alarm.id)
        .put("name", alarm.name)
        .put("time", alarm.time)
        .put("days", JSONArray(alarm.days))
        .put("enabled", alarm.enabled)
        .put("skippedDate", alarm.skippedDate ?: JSONObject.NULL)
        .put("lock", alarm.lock)
        .put("leadMinutes", alarm.leadMinutes)
        .put("light", alarm.light)
        .put("hasTask", alarm.hasTask)
        .put(
            "nextRun",
            alarm.nextRun?.let {
                JSONObject().put("lightStart", it.lightStart ?: JSONObject.NULL).put("alarmTime", it.alarmTime)
            } ?: JSONObject.NULL,
        )

    private fun runToJson(run: SnapshotRun): JSONObject = JSONObject()
        .put("alarmId", run.alarmId)
        .put("phase", run.phase)
        .put("snoozeCount", run.snoozeCount)
        .put("snoozeUntil", run.snoozeUntil ?: JSONObject.NULL)
        .put("taskRequired", run.taskRequired)

    /**
     * Reads a result, as the bridge and the server do; the app itself only writes them. Returns null for anything that
     * is not a result. The snapshot is only checked for being an object or null.
     */
    fun parseResult(text: String): RemoteResult? = try {
        val json = JSONObject(text)
        val id = json.getString("id")
        val status = RemoteStatus.fromWire(json.getString("status"))
        val reasonValue = json.opt("reason")
        val reason = if (reasonValue == null || reasonValue == JSONObject.NULL) null else RefusalReason.fromWire(reasonValue as String)
        val snapshot = json.opt("snapshot")
        val outcomeValue = json.opt("outcome")
        val outcome = if (outcomeValue == null || outcomeValue == JSONObject.NULL) null else parseOutcome(outcomeValue as JSONObject)
        when {
            status == null -> null
            (status == RemoteStatus.REFUSED) != (reason != null) -> null
            snapshot != null && snapshot != JSONObject.NULL && snapshot !is JSONObject -> null
            outcomeValue != null && outcomeValue != JSONObject.NULL && outcome == null -> null
            else -> RemoteResult(id, status, reason, outcome = outcome)
        }
    } catch (e: JSONException) {
        null
    } catch (e: ClassCastException) {
        null
    }

    /** The outcome of `command.status`, or null when it breaks the rules of the protocol. */
    private fun parseOutcome(json: JSONObject): CommandOutcome? {
        val status = RemoteStatus.fromWire(json.getString("status")) ?: return null
        val reasonValue = json.opt("reason")
        val reason = if (reasonValue == null || reasonValue == JSONObject.NULL) null else RefusalReason.fromWire(reasonValue as String)
        if ((status == RemoteStatus.REFUSED) != (reason != null)) return null
        val at = json.integer("at") ?: return null
        return CommandOutcome(json.getString("commandId"), status, reason, at)
    }
}
