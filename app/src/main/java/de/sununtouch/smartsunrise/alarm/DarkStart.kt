package de.sununtouch.smartsunrise.alarm

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.ui.alarm.AlarmActivity
import java.time.Duration
import java.time.Instant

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

    /** Whether it can be tried now: only with the permission, and only while the display is off. Never throws. */
    fun isPossible(): Boolean = try {
        isAllowed(context) && !context.getSystemService(PowerManager::class.java).isInteractive
    } catch (e: RuntimeException) {
        AppLog.w(TAG, "Could not ask whether the screen may start dark", e)
        false
    }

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

        /** Both steps and the alert of a failed start fit in here, with time to spare. */
        private val TIME_NEEDED = Duration.ofSeconds(5)

        /**
         * Whether all of it is over before the alarm rings at [wakeAt]. An alarm without a light before it, one that
         * starts late and one after a snooze ring at once, and there the alert has to open the screen as ever.
         */
        fun hasTime(now: Instant, wakeAt: Instant): Boolean = !wakeAt.isBefore(now.plus(TIME_NEEDED))

        /** Only set by the test alarms of the debug build, to see the fallback: this step does nothing. */
        @Volatile
        var brokenStep: Step? = null

        private const val TAG = "DarkStart"

        /** Whether the app may show over other apps, which the user allows in the settings of the system. */
        fun isAllowed(context: Context): Boolean = Settings.canDrawOverlays(context)
    }
}
