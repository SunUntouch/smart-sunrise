package de.sununtouch.smartsunrise.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.SmartSunriseApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Replans all alarms when system alarms were lost or local time changed. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in HANDLED_ACTIONS) return
        AppLog.i(TAG, "Replanning all alarms after ${intent.action}")

        val container = (context.applicationContext as SmartSunriseApplication).container
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // After a change of the clock or the time zone, a stored moment may be the wrong one.
                container.alarmController.rescheduleAll(keepPlannedRuns = intent.action !in TIME_ACTIONS)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "RescheduleReceiver"

        val HANDLED_ACTIONS = setOf(
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
        val TIME_ACTIONS = setOf(Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
    }
}
