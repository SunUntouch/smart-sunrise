package de.sununtouch.smartsunrise.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import de.sununtouch.smartsunrise.R

/**
 * A short, plain notification while an alarm or a timer rings, for a fitness watch to pass on. The apps of the watches
 * skip ongoing notifications, as with Mi Fitness and the Poco Watch, and all other notifications of a run are ongoing.
 * It makes no sound of its own, as the phone already rings, and goes away when the ringing ends. Its button stops the
 * ringing, as it pushes the other notifications down on the phone.
 */
object WearableAlert {
    private const val CHANNEL = "wearable_alert"

    fun showAlarm(context: Context, name: String, stop: PendingIntent) =
        show(context, NotificationIds.WEARABLE_ALARM, name, context.getString(R.string.wearable_alert_alarm), R.drawable.ic_alarm, stop)

    /** @param group Bundles it with other notifications of the ringing timer on the phone. */
    fun showTimer(context: Context, stop: PendingIntent, group: String? = null, label: String? = null) = show(
        context,
        NotificationIds.WEARABLE_TIMER,
        timerTitle(context, label),
        context.getString(R.string.wearable_alert_timer),
        R.drawable.ic_timer,
        stop,
        group,
    )

    fun cancelAlarm(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(NotificationIds.WEARABLE_ALARM)

    fun cancelTimer(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(NotificationIds.WEARABLE_TIMER)

    private fun show(context: Context, id: Int, title: String, text: String, icon: Int, stop: PendingIntent, group: String? = null) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.notification_channel_wearable), NotificationManager.IMPORTANCE_DEFAULT)
                .apply {
                    setSound(null, null)
                    enableVibration(false)
                },
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(icon)
            .preferSmallIcon()
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.alarm_stop), stop)
            .setGroup(group)
            .build()
        manager.notify(id, notification)
    }
}
