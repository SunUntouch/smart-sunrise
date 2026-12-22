package de.sununtouch.smartsunrise.alarm

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.VisibleForTesting
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.ui.alarm.AlarmActivity

/**
 * Opens the alarm screen on a sleeping device without the moment at the brightness of the system (smart-sunrise#132).
 *
 * The full-screen intent of the alert lets Android turn the display on first, with the lock screen on top. As long as
 * that is there, the brightness of the alarm screen does not count, which took 0.4 to 0.7 s on a Poco F5 Pro. So this
 * opens the alarm screen behind the dark display first, and turns the display on once the lock screen has made way.
 *
 * An app may only open a screen from the background with the permission to show over other apps. The alert stays the
 * fallback for everything that goes wrong here, and the sound does not depend on either.
 */
class DarkStart(private val context: Context) {

    /** Whether it can be tried now: only with the permission, and only while the display is off. */
    fun isPossible(): Boolean =
        isAllowed(context) && !context.getSystemService(PowerManager::class.java).isInteractive

    /** Opens the alarm screen behind the dark display. Returns false if Android refuses, and never throws. */
    fun openScreen(): Boolean = brokenStep != Step.OPEN && start(AlarmActivity.EXTRA_KEEPS_DISPLAY_OFF)

    /** Turns the display on with the alarm screen in front, at least [LOCK_SCREEN_MILLIS] after [openScreen]. */
    fun turnDisplayOn(): Boolean = brokenStep != Step.TURN_ON && start(extra = null)

    private fun start(extra: String?): Boolean = try {
        val intent = Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (extra != null) intent.putExtra(extra, true)
        context.startActivity(intent)
        true
    } catch (e: RuntimeException) {
        // Whatever a vendor throws here, the alert opens the screen then.
        AppLog.w(TAG, "Could not open the alarm screen directly", e)
        false
    }

    /** The two steps, of which a test can break one. */
    enum class Step { OPEN, TURN_ON }

    companion object {
        /** How long the lock screen gets to make way for the alarm screen. It took up to 0.15 s on the phone. */
        const val LOCK_SCREEN_MILLIS = 600L

        /** How long the alarm screen then has to come into view before the alert opens it. */
        const val TIMEOUT_MILLIS = 1_500L

        const val CHECK_MILLIS = 50L

        /** For tests of the fallback: this step does nothing. */
        @VisibleForTesting
        @Volatile
        var brokenStep: Step? = null

        private const val TAG = "DarkStart"

        /** Whether the app may show over other apps, which the user allows in the settings of the system. */
        fun isAllowed(context: Context): Boolean = Settings.canDrawOverlays(context)
    }
}
