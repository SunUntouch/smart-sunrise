package de.sununtouch.smartsunrise.backup

import de.sununtouch.smartsunrise.data.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException

/**
 * Remembers that a backup is being restored, so that the next start of the app can tell if the process ended in between
 * (smart-sunrise#173). The alarms are exchanged in one step, but templates and settings lie in files of their own, so
 * these may come from the backup and the alarms not.
 *
 * @param marker Exists during an import, and after one that was cut off until the user has confirmed the card about it.
 */
class RestoreMark(private val marker: File) {
    private val mutableIsInterrupted = MutableStateFlow(marker.exists())

    /** Whether an import of an earlier process was cut off. One in progress does not count. */
    val isInterrupted: StateFlow<Boolean> = mutableIsInterrupted.asStateFlow()

    /** Called before the first change of an import. Without the file, only the report about an interruption is missing. */
    fun begin() {
        try {
            marker.parentFile?.mkdirs()
            marker.createNewFile()
        } catch (e: IOException) {
            AppLog.w(TAG, "Could not remember that a backup is being restored", e)
        }
    }

    /**
     * Called when an import has ended, however it did.
     *
     * @param isComplete Whether everything was taken over, which also settles an interruption from before.
     */
    fun end(isComplete: Boolean) {
        if (isComplete || !mutableIsInterrupted.value) close()
    }

    /** The user knows, or a backup was restored completely since. */
    fun close() {
        if (marker.exists() && !marker.delete()) AppLog.w(TAG, "Could not forget the import")
        mutableIsInterrupted.value = false
    }

    private companion object {
        const val TAG = "RestoreMark"
    }
}
