package de.sununtouch.smartsunrise.bridge

import org.json.JSONException
import org.json.JSONObject

/**
 * The little JSON the bridge reads and writes itself. Commands and results pass through unchanged: the app checks
 * commands (expired ones too, it decides), the server checks results. The bridge only needs IDs, the snapshot of a
 * result and, for approvals, the outcome of `command.status`.
 */
object ResultJson {
    /** Longest command ID by the contract. */
    private const val MAX_ID_LENGTH = 64

    /** The `id` of the command JSON [command], or null when the text is no object or has no valid ID. */
    fun commandId(command: String): String? = idOf(command)?.takeIf { it.isNotEmpty() }

    /** The `id` of the result JSON [result] ("" for a command the app could not read), or null when unreadable. */
    fun resultId(result: String?): String? = result?.let(::idOf)

    /** The `op` of the command JSON [command], or null when it is missing or no operation name. */
    fun opOf(command: String): String? = word(parse(command)?.opt("op"))

    /** The `client` of the command JSON [command], or null when it is missing or too long. */
    fun clientOf(command: String): String? =
        (parse(command)?.opt("client") as? String)?.takeIf { it.length in 1..MAX_ID_LENGTH }

    /** The `status` of the result JSON [result], or null when unreadable. */
    fun statusOf(result: String): String? = word(parse(result)?.opt("status"))

    /** The `reason` of the result JSON [result], or null when there is none. */
    fun reasonOf(result: String): String? = word(parse(result)?.opt("reason"))

    /** The command a `command.status` command [command] asks about (`args.commandId`), or null for any other command. */
    fun statusQuestionTarget(command: String): String? {
        val json = parse(command) ?: return null
        if (json.opt("op") != OP_COMMAND_STATUS) return null
        val target = json.optJSONObject("args")?.opt("commandId") as? String ?: return null
        return target.takeIf { it.length in 1..MAX_ID_LENGTH }
    }

    /** [value] when it is a plain lower-case name as the contract uses them, else null. */
    private fun word(value: Any?): String? = (value as? String)?.takeIf(WORD::matches)

    private val WORD = Regex("[a-z][a-z0-9_.]{0,63}")

    private fun idOf(json: String): String? {
        val id = parse(json)?.opt("id") as? String ?: return null
        return id.takeIf { it.length <= MAX_ID_LENGTH }
    }

    /** [result] with its `id` set to [commandId]; [result] unchanged when it cannot be read. */
    fun withId(result: String, commandId: String): String =
        parse(result)?.put("id", commandId)?.toString() ?: result

    /** The result the bridge reports for [commandId] when the app could not be reached: `failed`, nothing changed. */
    fun failed(commandId: String): String = result(commandId, "failed", null, JSONObject.NULL)

    /**
     * The snapshot of the result JSON [result] as JSON text, when it is `done` and has one; else null (for example
     * `refused` with `group_disabled` while reading is off).
     */
    fun snapshotOf(result: String?): String? {
        val json = result?.let(::parse) ?: return null
        if (json.opt("status") != "done") return null
        return (json.opt("snapshot") as? JSONObject)?.toString()
    }

    /**
     * A `command.status` command for [commandId], made by the bridge itself after the app reported an approval. It
     * reads only (group 1) and does not count for the rate limit.
     *
     * @param id the ID of this question, unique.
     * @param now epoch milliseconds of the phone.
     */
    fun commandStatusCommand(id: String, commandId: String, now: Long): String = JSONObject()
        .put("id", id)
        .put("op", OP_COMMAND_STATUS)
        .put("args", JSONObject().put("commandId", commandId))
        .put("issuedAt", now)
        .put("expiresAt", now + STATUS_TTL_MS)
        .put("client", CLIENT)
        .toString()

    /**
     * Turns the answer [statusResult] of a `command.status` question about [commandId] into the final result of that
     * waiting command, which the server takes as its second result. Null while the outcome is still
     * `waiting_for_phone`, or when the answer has none (refused question, unknown command).
     */
    fun finalResultFromStatus(statusResult: String?, commandId: String): String? {
        val json = statusResult?.let(::parse) ?: return null
        if (json.opt("status") != "done") return null
        val outcome = json.opt("outcome") as? JSONObject ?: return null
        if (outcome.opt("commandId") != commandId) return null
        val status = outcome.opt("status") as? String ?: return null
        if (status == "waiting_for_phone") return null
        val snapshot = json.opt("snapshot") as? JSONObject
        val reason = outcome.opt("reason") as? String
        return result(commandId, status, reason, snapshot ?: JSONObject.NULL)
    }

    /** The five keys of a result, in the order of the contract; null values are written as JSON null. */
    private fun result(id: String, status: String, reason: String?, snapshot: Any): String = JSONObject()
        .put("id", id)
        .put("status", status)
        .put("reason", reason ?: JSONObject.NULL)
        .put("snapshot", snapshot)
        .put("outcome", JSONObject.NULL)
        .toString()

    private fun parse(json: String): JSONObject? = try {
        JSONObject(json)
    } catch (e: JSONException) {
        null
    }

    /** The operation that asks for the outcome of another command. */
    const val OP_COMMAND_STATUS = "command.status"

    /** The client name of commands the bridge makes itself; shown in the log of the app. */
    const val CLIENT = "bridge"

    /** Lifetime of a question of the bridge; well inside the 90 s of the contract. */
    const val STATUS_TTL_MS = 60_000L
}
