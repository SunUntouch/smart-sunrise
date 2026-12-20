package de.sununtouch.smartsunrise.bridge

import android.util.Log

/**
 * The one way the bridge logs. Messages name paths, HTTP status codes and command IDs, never a token or a pairing link
 * (both hold the device token); tests replace [sink] to check exactly that.
 */
object BridgeLog {
    /** A log level. */
    enum class Level { INFO, WARN }

    /** Where log lines go; Logcat by default. */
    @Volatile
    var sink: (level: Level, tag: String, message: String, error: Throwable?) -> Unit = { level, tag, message, error ->
        when (level) {
            Level.INFO -> Log.i(tag, message, error)
            Level.WARN -> Log.w(tag, message, error)
        }
    }

    /** Logs [message] as information. */
    fun i(tag: String, message: String) = sink(Level.INFO, tag, message, null)

    /** Logs [message] as a warning, with the class and message of [error] only, as an exception text could echo input. */
    fun w(tag: String, message: String, error: Throwable? = null) =
        sink(Level.WARN, tag, if (error == null) message else "$message (${error.javaClass.simpleName})", null)
}
