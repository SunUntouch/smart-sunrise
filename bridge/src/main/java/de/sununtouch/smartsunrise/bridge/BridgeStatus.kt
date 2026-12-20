package de.sununtouch.smartsunrise.bridge

import android.content.Context
import androidx.core.content.edit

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

/** Remembers the last [BridgeState] and when it was reached, and the last answer of the server. */
interface StatusStore {
    /** Stores [state], reached at [at] (epoch milliseconds). */
    fun record(state: BridgeState, at: Long)

    /** The last state, or null before the first call. */
    fun last(): Pair<BridgeState, Long>?

    /** Stores that the server took a request at [at] (epoch milliseconds): a fetch, a result or a snapshot. */
    fun recordContact(at: Long)

    /** When the server last took a request, or null before the first time. */
    fun lastContact(): Long?

    /** Forgets everything, for a new or removed pairing. */
    fun clear()
}

/** A [StatusStore] in memory, for tests. */
class InMemoryStatusStore : StatusStore {
    private var last: Pair<BridgeState, Long>? = null
    private var contact: Long? = null
    override fun record(state: BridgeState, at: Long) {
        last = state to at
    }
    override fun last(): Pair<BridgeState, Long>? = last
    override fun recordContact(at: Long) {
        contact = at
    }
    override fun lastContact(): Long? = contact
    override fun clear() {
        last = null
        contact = null
    }
}

/** The real [StatusStore] in private shared preferences; the screen watches them ([PREFS]) to update itself. */
class PrefsStatusStore(context: Context) : StatusStore {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun record(state: BridgeState, at: Long) {
        prefs.edit { putString(KEY_STATE, state.code).putLong(KEY_AT, at) }
    }

    override fun last(): Pair<BridgeState, Long>? {
        val state = BridgeState.entries.firstOrNull { it.code == prefs.getString(KEY_STATE, null) } ?: return null
        return state to prefs.getLong(KEY_AT, 0)
    }

    override fun recordContact(at: Long) {
        prefs.edit { putLong(KEY_CONTACT, at) }
    }

    override fun lastContact(): Long? = if (prefs.contains(KEY_CONTACT)) prefs.getLong(KEY_CONTACT, 0) else null

    override fun clear() {
        prefs.edit { clear() }
    }

    /** The name of the preferences file. */
    companion object {
        /** The name of the shared preferences that hold the status. */
        const val PREFS = "status"
        private const val KEY_STATE = "state"
        private const val KEY_AT = "at"
        private const val KEY_CONTACT = "contact"
    }
}
