package de.sununtouch.smartsunrise.bridge

import java.util.UUID

/**
 * The logic of the bridge, without Android around it: fetching commands ([poll]) and reporting changes and approvals
 * ([report]). Each call runs to its end on the calling thread (a job); nothing is retried, every failure is reported or
 * logged and leaves the alarms as they are (the app decides on every command, also on expired ones).
 *
 * @param tokenStore the pairing with the server.
 * @param localNetworkAllowed whether Android lets the bridge into the home network (`ACCESS_LOCAL_NETWORK`); when not,
 *   no request is made.
 * @param clientFor builds the HTTP client for a pairing.
 * @param app the provider of the app.
 * @param status where the outcome of each call is kept for the screen of D2.
 * @param clock epoch milliseconds of the phone.
 * @param newQuestionId IDs for the `command.status` questions of the bridge.
 */
class BridgeEngine(
    private val tokenStore: TokenStore,
    private val localNetworkAllowed: () -> Boolean,
    private val clientFor: (Pairing) -> ServerClient = { ServerClient(it.serverUrl, it.token) },
    private val app: AppGateway,
    private val status: StatusStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newQuestionId: () -> String = { "b-" + UUID.randomUUID().toString() },
) {
    private val confirmationsLock = Any()
    private val pendingConfirmations = LinkedHashSet<String>()

    /**
     * Fetches the waiting commands one by one (at most [MAX_COMMANDS_PER_POLL]), hands each to the app and posts its
     * result. Returns and records the state.
     */
    fun poll(): BridgeState {
        val client = when (val gate = openClient()) {
            is Gate.Open -> gate.client
            is Gate.Closed -> return record(gate.state)
        }
        var state = BridgeState.OK
        repeat(MAX_COMMANDS_PER_POLL) {
            when (val fetch = client.next()) {
                is ServerClient.Fetch.Command -> {
                    val handled = handle(client, fetch.body)
                    if (handled != BridgeState.OK && state == BridgeState.OK) state = handled
                    if (handled == BridgeState.UNAUTHORIZED) return record(handled)
                }
                ServerClient.Fetch.Empty -> return record(state)
                ServerClient.Fetch.Unauthorized -> return record(BridgeState.UNAUTHORIZED)
                ServerClient.Fetch.Failed -> return record(BridgeState.SERVER_UNREACHABLE)
            }
        }
        BridgeLog.w(TAG, "Stopped after $MAX_COMMANDS_PER_POLL commands; the next poke fetches the rest")
        return record(state)
    }

    /** Hands one command to the app and posts the answer; returns the state this part ended in. */
    private fun handle(client: ServerClient, command: String): BridgeState {
        val commandId = ResultJson.commandId(command)
        var state = BridgeState.OK
        val answer = try {
            app.execute(command)
        } catch (e: RuntimeException) {
            BridgeLog.w(TAG, "App not reachable for command ${commandId ?: "?"}", e)
            state = BridgeState.APP_UNREACHABLE
            null
        }
        // The answer of the app goes on as it is. An answer without ID (the app could not read the command) goes under
        // the ID the bridge read; without any answer the server learns "failed" (the alarm stays as it was).
        val answerId = ResultJson.resultId(answer)
        val result = when {
            answer != null && !answerId.isNullOrEmpty() -> answer
            answer != null && answerId == "" && commandId != null -> ResultJson.withId(answer, commandId)
            else -> commandId?.let(ResultJson::failed)
        }
        if (result == null) {
            BridgeLog.w(TAG, "Command without a readable ID; nothing to report")
            return state
        }
        return when (post(client.postResult(result), "result")) {
            BridgeState.UNAUTHORIZED -> BridgeState.UNAUTHORIZED
            else -> state
        }
    }

    /** Notes that the waiting command [commandId] was approved or rejected; [report] tells the server. */
    fun addConfirmation(commandId: String) {
        if (commandId.isEmpty() || commandId.length > 64) return
        synchronized(confirmationsLock) { pendingConfirmations += commandId }
    }

    /**
     * Reports to the server what changed in the app: first the final result of each approved or rejected command
     * ([addConfirmation]), read with `command.status`, then the current snapshot. Returns and records the state.
     */
    fun report(): BridgeState {
        val confirmations = synchronized(confirmationsLock) {
            pendingConfirmations.toList().also { pendingConfirmations.clear() }
        }
        val client = when (val gate = openClient()) {
            is Gate.Open -> gate.client
            is Gate.Closed -> return record(gate.state)
        }
        var state = BridgeState.OK
        try {
            for (commandId in confirmations) {
                val question = ResultJson.commandStatusCommand(newQuestionId(), commandId, clock())
                val final = ResultJson.finalResultFromStatus(app.execute(question), commandId)
                if (final == null) {
                    BridgeLog.i(TAG, "No final outcome yet for $commandId")
                    continue
                }
                if (post(client.postResult(final), "outcome") == BridgeState.UNAUTHORIZED) {
                    return record(BridgeState.UNAUTHORIZED)
                }
            }
            val snapshot = ResultJson.snapshotOf(app.snapshot())
            if (snapshot == null) {
                BridgeLog.i(TAG, "No snapshot to report (reading switched off in the app?)")
            } else {
                state = post(client.postSnapshot(snapshot), "snapshot")
            }
        } catch (e: RuntimeException) {
            BridgeLog.w(TAG, "App not reachable for the report", e)
            state = BridgeState.APP_UNREACHABLE
        }
        return record(state)
    }

    /** Whether a request may be made: a client, or the state that forbids it. */
    private sealed interface Gate {
        data class Open(val client: ServerClient) : Gate
        data class Closed(val state: BridgeState) : Gate
    }

    /** Checks pairing and network permission before any request. */
    private fun openClient(): Gate {
        val pairing = tokenStore.load() ?: return Gate.Closed(BridgeState.NOT_PAIRED)
        if (!localNetworkAllowed()) return Gate.Closed(BridgeState.LOCAL_NETWORK_DENIED)
        return Gate.Open(clientFor(pairing))
    }

    /** Maps the HTTP status of a post to a state; a refused result (400/404/409) is logged, it changes nothing here. */
    private fun post(httpStatus: Int?, what: String): BridgeState = when {
        httpStatus == null -> BridgeState.SERVER_UNREACHABLE
        httpStatus == 401 -> BridgeState.UNAUTHORIZED
        httpStatus in 200..299 -> BridgeState.OK
        else -> {
            BridgeLog.w(TAG, "Server did not take the $what: HTTP $httpStatus")
            BridgeState.OK
        }
    }

    private fun record(state: BridgeState): BridgeState {
        status.record(state, clock())
        return state
    }

    /** Limits of one call. */
    companion object {
        private const val TAG = "BridgeEngine"

        /** At most this many commands per poke; the rate limit of the app allows 20 changing ones per hour anyway. */
        const val MAX_COMMANDS_PER_POLL = 30
    }
}
