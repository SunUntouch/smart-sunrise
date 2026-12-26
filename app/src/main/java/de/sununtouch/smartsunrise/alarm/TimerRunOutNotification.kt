package de.sununtouch.smartsunrise.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.data.savingSettings
import de.sununtouch.smartsunrise.ui.ROUTE_TIMER

/**
 * Tells that a timer has run out when [TimerRingService] may not be started for it (smart-sunrise#188). Only Android 12
 * and 12L come here, without the permission for exact alarms: the end then arrives through an inexact alarm, which does
 * not let an app in the background start a foreground service.
 *
 * Nothing rings then, so the notification makes the sound itself, with the alarm sound of the system on the alarm
 * volume. It has a channel of its own, as the one of the ringing timer is silent and a channel cannot get a sound later.
 * There are no buttons, as there is no ringing to stop, and the timer is removed: a timer left behind would get a new
 * system alarm with every start of the process.
 */
internal object TimerRunOutNotification {
    private const val TAG = "TimerRunOut"
    private const val CHANNEL = "timer_run_out"

    /** For the system alarm of the timer [id]. An outdated one changes nothing, as with the service. */
    suspend fun tell(context: Context, repository: SettingsRepository, id: Long) {
        val read = repository.readForRinging()
        val now = System.currentTimeMillis()
        val timer = timerForSystemAlarm(read, id, now)
        if (timer == null || !timer.hasEndedAt(now + DUE_TOLERANCE_MILLIS)) return
        TimerSync.cancelNotification(context, id)
        if (!timer.isTooLateAt(now)) show(context, id, timer.label, read.settings.themeColor)
        savingSettings("Could not remove the timer that ran out") { repository.updateTimer(id) { null } }
    }

    private fun show(context: Context, id: Long, label: String?, themeColor: Int?) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.notification_channel_timer_run_out),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                enableVibration(true)
            },
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_timer)
            .preferSmallIcon()
            .setColor(notificationAccent(context, themeColor))
            .setContentTitle(timerTitle(context, label))
            .setContentText(context.getString(R.string.timer_finished))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(openScreenIntent(context, ROUTE_TIMER, NotificationIds.TIMER_RUN_OUT))
            // A second system alarm for the same timer must not sound again.
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .build()
        AppLog.i(TAG, "Timer $id ran out and may not ring, telling with a notification")
        manager.notify(id.toString(), NotificationIds.TIMER_RUN_OUT, notification)
    }
}
