package de.sununtouch.smartsunrise.backup

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.alarm.NotificationIds
import de.sununtouch.smartsunrise.alarm.notificationAccent
import de.sununtouch.smartsunrise.alarm.openScreenIntent
import de.sununtouch.smartsunrise.alarm.preferSmallIcon
import de.sununtouch.smartsunrise.ui.ROUTE_LIST

/** Tells that all alarms are gone, as nobody would see the card in the alarm list before the next morning stays silent. */
internal object AlarmLossNotification {
    private const val CHANNEL = "alarm_loss"

    /** @param isSilent For showing it again after a restart of the app, which the user has not asked for. */
    fun show(context: Context, isSilent: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.notification_channel_alarm_loss),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val text = context.getString(R.string.alarm_loss_notification_text)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_warning)
            .preferSmallIcon()
            .setColor(notificationAccent(context, themeColor = null))
            .setContentTitle(context.getString(R.string.alarm_loss_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openScreenIntent(context, ROUTE_LIST, NotificationIds.ALARM_LOSS))
            .setSilent(isSilent)
            .build()
        manager.notify(NotificationIds.ALARM_LOSS, notification)
    }

    fun hide(context: Context) =
        context.getSystemService(NotificationManager::class.java).cancel(NotificationIds.ALARM_LOSS)
}
