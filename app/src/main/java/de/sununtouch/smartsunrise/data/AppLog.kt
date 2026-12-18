package de.sununtouch.smartsunrise.data

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import de.sununtouch.smartsunrise.domain.DEFAULT_FILE_LOGGING

/**
 * A log file of limited size. When it is full, it becomes the old one and a new one starts, so that the
 * most recent lines always survive and it can never fill up the phone.
 *
 * @param directory Where the two files are kept.
 * @param maxBytes The size at which a file is replaced, so that both together stay below twice this.
 */
class LogFile(directory: File, private val maxBytes: Long = DEFAULT_MAX_BYTES) {
    private val current = File(directory, "log.txt")
    private val old = File(directory, "log.old.txt")

    @Synchronized
    fun append(line: String) {
        current.parentFile?.mkdirs()
        if (current.length() >= maxBytes) {
            old.delete()
            current.renameTo(old)
        }
        current.appendText(line + "\n")
    }

    /** Everything that is still there, from the oldest line to the newest. */
    @Synchronized
    fun read(): String = listOf(old, current).filter { it.exists() }.joinToString("") { it.readText() }

    private companion object {
        const val DEFAULT_MAX_BYTES = 256L * 1024
    }
}

/**
 * Logs to the system log and also to a file, which survives a restart and can be exported from the settings.
 * It is what tells afterwards why an alarm was late or silent.
 *
 * Nothing here may ever get in the way of an alarm: writing takes place on a thread of its own, and a failure
 * to write is only reported to the system log. Before [init], as in unit tests, there is only the system log.
 */
object AppLog {
    private val writer = Executors.newSingleThreadExecutor { task ->
        Thread(task, "AppLog").apply { isDaemon = true }
    }
    private val timeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")

    @Volatile
    private var file: LogFile? = null

    /** Follows the setting in the app, and starts with its default (on in debug builds) until that is known, to also cover the start. */
    @Volatile
    var isEnabled = DEFAULT_FILE_LOGGING

    /** Uses the device-protected storage, as an alarm also has to log before the first unlock. */
    fun init(context: Context) {
        val storage = context.createDeviceProtectedStorageContext()
        file = LogFile(File(storage.filesDir, "logs"))

        // A crash is the most important thing to know about, so it is written before the process ends.
        val systemHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            writeNow(format("E", "Crash", "Uncaught in ${thread.name}", error))
            systemHandler?.uncaughtException(thread, error)
        }
    }

    /** For what happens normally, such as a planned alarm or a started run. */
    fun i(tag: String, message: String) {
        system { Log.i(tag, message) }
        write("I", tag, message, null)
    }

    /** For a problem with a fallback, such as a sound that could not be played. */
    fun w(tag: String, message: String, error: Throwable? = null) {
        system { Log.w(tag, message, error) }
        write("W", tag, message, error)
    }

    /** For a failure that the user may notice. */
    fun e(tag: String, message: String, error: Throwable? = null) {
        system { Log.e(tag, message, error) }
        write("E", tag, message, error)
    }

    /**
     * The log of the system, which a log must never make fail. On the plain JVM of unit tests it does not exist, as
     * the code that calls the log there, such as the settings, does not depend on Android otherwise.
     */
    @Suppress("TooGenericExceptionCaught")
    private inline fun system(write: () -> Unit) {
        try {
            write()
        } catch (e: RuntimeException) {
            // Nothing to do, the file below still records it.
        }
    }

    /** Everything recorded so far, or an empty text if nothing can be read. */
    fun read(): String = try {
        file?.read().orEmpty()
    } catch (e: IOException) {
        Log.w(TAG, "Could not read the log file", e)
        ""
    }

    private fun write(level: String, tag: String, message: String, error: Throwable?) {
        if (!isEnabled || file == null) return
        val line = format(level, tag, message, error)
        writer.execute { writeNow(line) }
    }

    private fun format(level: String, tag: String, message: String, error: Throwable?): String {
        val text = "${LocalDateTime.now().format(timeFormat)} $level $tag: $message"
        return if (error == null) text else "$text\n${Log.getStackTraceString(error)}"
    }

    private fun writeNow(line: String) {
        try {
            file?.append(line)
        } catch (e: IOException) {
            Log.w(TAG, "Could not write to the log file", e)
        }
    }

    private const val TAG = "AppLog"
}
