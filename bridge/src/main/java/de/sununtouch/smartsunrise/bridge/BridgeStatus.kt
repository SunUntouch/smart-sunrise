package de.sununtouch.smartsunrise.bridge

import android.content.Context

/**
 * How the last contact with the server went, for the screen of D2. [code] is stable and may be shown or stored.
 */
enum class BridgeState(val code: String) {
    /** The server answered, everything fetched was handed on. */
    OK("ok"),

    /** No server paired yet. */
    NOT_PAIRED("not_paired"),

    /**
     * Android 17 holds back the home network until `ACCESS_LOCAL_NETWORK` is granted (smart-sunrise#83). Without it no
     * request is tried at all, as it would only end in a silent timeout.
     */
    LOCAL_NETWORK_DENIED("local_network_denied"),

    /** The server refused the token (401): pair again. */
    UNAUTHORIZED("unauthorized"),

    /** No answer from the server, or an unexpected one. */
    SERVER_UNREACHABLE("server_unreachable"),

    /** The app could not be reached (not installed, permission or certificate not accepted). */
    APP_UNREACHABLE("app_unreachable"),
}

/** Remembers the last [BridgeState] and when it was reached. */
interface StatusStore {
    /** Stores [state], reached at [at] (epoch milliseconds). */
    fun record(state: BridgeState, at: Long)

    /** The last state, or null before the first contact. */
    fun last(): Pair<BridgeState, Long>?
}

/** A [StatusStore] in memory, for tests. */
class InMemoryStatusStore : StatusStore {
    private var last: Pair<BridgeState, Long>? = null
    override fun record(state: BridgeState, at: Long) {
        last = state to at
    }
    override fun last(): Pair<BridgeState, Long>? = last
}

/** The real [StatusStore] in private shared preferences. */
class PrefsStatusStore(context: Context) : StatusStore {
    private val prefs = context.getSharedPreferences("status", Context.MODE_PRIVATE)

    override fun record(state: BridgeState, at: Long) {
        prefs.edit().putString(KEY_STATE, state.code).putLong(KEY_AT, at).apply()
    }

    override fun last(): Pair<BridgeState, Long>? {
        val state = BridgeState.entries.firstOrNull { it.code == prefs.getString(KEY_STATE, null) } ?: return null
        return state to prefs.getLong(KEY_AT, 0)
    }

    private companion object {
        const val KEY_STATE = "state"
        const val KEY_AT = "at"
    }
}
