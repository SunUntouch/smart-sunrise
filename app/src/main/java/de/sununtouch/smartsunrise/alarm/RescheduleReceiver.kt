package de.sununtouch.smartsunrise.alarm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.SmartSunriseApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Replans all alarms when system alarms were lost or local time changed. Android 12 drops them with the permission for exact
 * alarms and tells when it is back.
 */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in HANDLED_ACTIONS) return
        AppLog.i(TAG, "Replanning all alarms after ${intent.action}")

        val container = (context.applicationContext as SmartSunriseApplication).container
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // After a change of the clock or the time zone, a stored moment may be the wrong one.
                shielded(TAG, "Could not replan the alarms") {
                    container.alarmController.rescheduleAll(keepPlannedRuns = intent.action !in TIME_ACTIONS)
                }
                // The process may have gone on while the permission came back, and then nothing else takes the warning away.
                shielded(TAG, "Could not bring the warning about exact alarms up to date") {
                    ExactAlarmNotification.refresh(context, container.alarmRepository.alarms.first().any { it.enabled })
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "RescheduleReceiver"

        // Only a name, which older versions of Android never send.
        @SuppressLint("InlinedApi")
        val HANDLED_ACTIONS = setOf(
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
        val TIME_ACTIONS = setOf(Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
    }
}
