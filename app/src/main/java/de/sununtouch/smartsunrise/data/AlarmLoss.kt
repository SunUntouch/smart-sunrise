package de.sununtouch.smartsunrise.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException

/**
 * Remembers that the file with the alarms was damaged and replaced by an empty one, until the user has answered the card
 * about it or restored alarms (smart-sunrise#151). Meanwhile planned runs ring without their alarm, and the daily backup
 * pauses, so that the last good files stay.
 *
 * @param marker Exists while the loss is open. A file of its own, as the database is the very thing that broke, and the
 * settings could be damaged by the same event. In device-protected storage, as alarms ring before the first unlock.
 */
class AlarmLoss(private val marker: File) {
    private val mutableIsOpen = MutableStateFlow(marker.exists())
    val isOpen: StateFlow<Boolean> = mutableIsOpen.asStateFlow()

    /** Whether the loss was found since this process started, so that the user has not been told before. */
    @Volatile
    var isNew = false
        private set

    /** Called while the database opens. Without the file, the loss is at least known until the process ends. */
    fun report() {
        try {
            marker.parentFile?.mkdirs()
            marker.createNewFile()
        } catch (e: IOException) {
            AppLog.w(TAG, "Could not remember the loss of the alarms", e)
        }
        isNew = true
        mutableIsOpen.value = true
    }

    /** The user knows, or the alarms are back. */
    fun close() {
        if (!mutableIsOpen.value) return
        if (marker.exists() && !marker.delete()) AppLog.w(TAG, "Could not forget the loss of the alarms")
        AppLog.i(TAG, "The loss of the alarms is settled")
        isNew = false
        mutableIsOpen.value = false
    }

    private companion object {
        const val TAG = "AlarmLoss"
    }
}
