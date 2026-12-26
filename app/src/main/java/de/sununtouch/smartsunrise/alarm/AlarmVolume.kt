package de.sununtouch.smartsunrise.alarm

import android.media.AudioManager
import de.sununtouch.smartsunrise.data.AppLog
import java.io.File
import java.io.IOException

/**
 * Raises the alarm volume of the phone to its maximum while something plays, and puts the volume of the user back after it.
 *
 * There is one for the whole process, as an alarm, a timer and a preview share that volume: the first of them raises it,
 * and only the last one to end puts it back. The volume before is kept in a file as well, so that it comes back even if the
 * process ends while an alarm rings (smart-sunrise#153). Never throws, as an alarm must ring at any volume.
 *
 * @param file Holds the volume before while it is raised. In device-protected storage, as alarms ring before the first
 * unlock.
 */
class AlarmVolume(private val audioManager: AudioManager, private val file: File) {
    private val owners = mutableSetOf<Any>()
    private var volumeBefore: Int? = null

    /** Raises the volume for [owner] until it calls [restore]. Calling it again only raises the volume again. */
    @Synchronized
    fun raise(owner: Any) {
        shielded(TAG, "Could not raise the alarm volume") {
            if (owners.isEmpty()) {
                val current = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
                // A volume left over from a process that ended is still the one of the user, unless they changed it since.
                val before = leftOver()?.takeIf { current == maxVolume() } ?: current
                volumeBefore = before
                remember(before)
            }
            owners += owner
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxVolume(), 0)
        }
    }

    /** Puts the volume back once nobody needs it raised any more. Does nothing for an [owner] that did not raise it. */
    @Synchronized
    fun restore(owner: Any) {
        if (!owners.remove(owner) || owners.isNotEmpty()) return
        val before = volumeBefore ?: return
        volumeBefore = null
        putBack(before)
    }

    /**
     * Puts back what a process that ended while something played has left raised. Call it when the process starts, before
     * anything can play. A volume that is not at its maximum any more was changed by the user since and stays.
     */
    @Synchronized
    fun recover() {
        if (owners.isNotEmpty()) return
        val before = leftOver() ?: return
        shielded(TAG, "Could not look at the alarm volume") {
            if (audioManager.getStreamVolume(AudioManager.STREAM_ALARM) == maxVolume()) {
                AppLog.i(TAG, "Putting the alarm volume back to $before, which a process that ended had raised")
                putBack(before)
            } else {
                forget()
            }
        }
    }

    /** Keeps the file if it fails, so that the next start of the process tries again. */
    private fun putBack(volume: Int) {
        shielded(TAG, "Could not restore the alarm volume") {
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, volume, 0)
            forget()
        }
    }

    private fun maxVolume() = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)

    private fun leftOver(): Int? = try {
        if (file.exists()) file.readText().trim().toIntOrNull() else null
    } catch (e: IOException) {
        AppLog.w(TAG, "Could not read the alarm volume from before", e)
        null
    }

    private fun remember(volume: Int) {
        try {
            file.writeText(volume.toString())
        } catch (e: IOException) {
            AppLog.w(TAG, "Could not remember the alarm volume", e)
        }
    }

    private fun forget() {
        if (file.exists() && !file.delete()) AppLog.w(TAG, "Could not forget the alarm volume from before")
    }

    private companion object {
        const val TAG = "AlarmVolume"
    }
}
