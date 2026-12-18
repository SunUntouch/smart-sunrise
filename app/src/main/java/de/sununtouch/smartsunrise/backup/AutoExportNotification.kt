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
import de.sununtouch.smartsunrise.domain.SettingsPage
import de.sununtouch.smartsunrise.ui.ROUTE_SETTINGS

/** The silent notification that the daily backup has failed for days, which nobody would notice otherwise. */
internal object AutoExportNotification {
    private const val CHANNEL = "backup"

    fun show(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.notification_channel_backup),
                // Without any sound, as the job of the backup may come while people sleep.
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        val text = context.getString(R.string.auto_export_failed_text)
        val route = "$ROUTE_SETTINGS?page=${SettingsPage.BACKUP.key}"
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_backup)
            .preferSmallIcon()
            .setColor(notificationAccent(context, themeColor = null))
            .setContentTitle(context.getString(R.string.auto_export_failed_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openScreenIntent(context, route, NotificationIds.BACKUP_FAILED))
            .setAutoCancel(true)
            .build()
        manager.notify(NotificationIds.BACKUP_FAILED, notification)
    }

    fun hide(context: Context) =
        context.getSystemService(NotificationManager::class.java).cancel(NotificationIds.BACKUP_FAILED)
}
