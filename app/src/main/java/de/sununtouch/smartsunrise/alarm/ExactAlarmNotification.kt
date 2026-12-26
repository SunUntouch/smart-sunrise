package de.sununtouch.smartsunrise.alarm

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.ui.ROUTE_LIST
import java.io.File
import java.io.IOException

/**
 * Tells that no alarm can ring, as the user has taken away the permission for exact alarms. That is only possible on
 * Android 12 and 12L (smart-sunrise#146).
 *
 * Android ends the app then and drops all its system alarms, without telling it. So this shows as soon as the process
 * runs again for any reason, such as after a restart of the phone. The alarm list has a card about it as well, but nobody
 * would see that before the next morning stays silent.
 */
internal object ExactAlarmNotification {
    private const val TAG = "ExactAlarmNotification"
    private const val CHANNEL = "exact_alarms"

    /** Exists while the notification is due, so that it only makes a sound once and not with every start of the process. */
    private const val MARKER = "exact-alarms.missing"

    /** Shows or hides it. @param hasEnabledAlarm Whether any alarm is on, as there is nothing to miss otherwise. */
    fun refresh(context: Context, hasEnabledAlarm: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val marker = File(context.createDeviceProtectedStorageContext().filesDir, MARKER)
        if (!hasEnabledAlarm || areExactAlarmsAllowed(context)) {
            if (marker.exists() && !marker.delete()) AppLog.w(TAG, "Could not forget the missing permission")
            manager.cancel(NotificationIds.EXACT_ALARMS_MISSING)
            return
        }
        val isNew = try {
            marker.createNewFile()
        } catch (e: IOException) {
            AppLog.w(TAG, "Could not remember the missing permission", e)
            true
        }
        AppLog.w(TAG, "No alarm can ring, as exact alarms are not allowed")
        show(context, manager, isSilent = !isNew)
    }

    private fun show(context: Context, manager: NotificationManager, isSilent: Boolean) {
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.notification_channel_exact_alarms),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val text = context.getString(R.string.exact_alarms_notification_text)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_warning)
            .preferSmallIcon()
            .setColor(notificationAccent(context, themeColor = null))
            .setContentTitle(context.getString(R.string.exact_alarms_notification_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openScreenIntent(context, ROUTE_LIST, NotificationIds.EXACT_ALARMS_MISSING))
            .setSilent(isSilent)
            .build()
        manager.notify(NotificationIds.EXACT_ALARMS_MISSING, notification)
    }
}

/** Whether Android lets the app set exact alarms, which it needs for ringing. Always so except on Android 12 and 12L. */
fun areExactAlarmsAllowed(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
    context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
