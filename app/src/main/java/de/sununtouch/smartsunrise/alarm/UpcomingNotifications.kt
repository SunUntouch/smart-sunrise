package de.sununtouch.smartsunrise.alarm

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import de.sununtouch.smartsunrise.MainActivity
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.UpcomingAlarms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.Date
import java.io.IOException

private const val TAG = "UpcomingNotifications"
private const val CHANNEL = "alarm_upcoming"
private const val ACTION_SKIP = "de.sununtouch.smartsunrise.action.SKIP"
private const val EXTRA_ALARM_ID = "alarmId"

/**
 * Shows the notification about the next alarm, if it rings within the hour or, for the lock screen, within
 * the next hours, as a notification is the only way for an app to show anything there.
 *
 * All of this is an extra on top of the alarms. It has its own system alarm, and a failure stays in here, so that
 * it can never affect a run. The channel has importance without any sound, as this comes while people sleep.
 */
internal object UpcomingNotifications {

    /** What was logged last, so that the log only tells about changes. */
    private var lastDecision = ""

    /** Brings everything up to date. It can run at any time and as often as needed. */
    fun refresh(context: Context, alarms: List<Alarm>, settings: AppSettings, runningAlarmId: Long?) {
        try {
            val upcoming = UpcomingAlarms.at(
                now = Instant.now(),
                alarms = alarms,
                showReminders = settings.reminderNotification,
                showLockScreen = settings.lockScreenAlarms,
                runningAlarmId = runningAlarmId,
            )
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    context.getString(R.string.notification_channel_upcoming),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    setSound(null, null)
                    enableVibration(false)
                },
            )
            val shown = show(context, manager, upcoming, settings.themeColor)
            planNextRefresh(context, upcoming.nextChangeAt)
            val decision = "Coming alarm shown: ${shown?.id ?: "none"}, next look at ${upcoming.nextChangeAt ?: "no time"}"
            if (decision != lastDecision) {
                lastDecision = decision
                AppLog.i(TAG, decision)
            }
        } catch (e: RuntimeException) {
            AppLog.e(TAG, "Could not update the notifications about coming alarms", e)
        }
    }

    /**
     * Shows only the next alarm in one notification, which keeps it clear and takes just one step to open. It
     * can be swiped away unless it serves as the entry for the lock screen, which should stay.
     */
    private fun show(context: Context, manager: NotificationManager, upcoming: UpcomingAlarms, themeColor: Int?): Alarm? {
        val alarm = (upcoming.lockScreen + upcoming.reminders).minByOrNull { it.plannedWakeAt ?: Instant.MAX }
        if (alarm == null) {
            manager.cancel(NotificationIds.UPCOMING)
            return null
        }
        // Without its next run, a one-time alarm has nothing left, so for that one it means switching off.
        val action = if (alarm.repeatDays.isEmpty()) R.string.notification_reminder_off else R.string.notification_reminder_skip
        val notification = baseBuilder(context)
            .setColor(notificationAccent(context, themeColor))
            .setContentTitle(context.getString(R.string.notification_reminder_title, timeOf(context, alarm)))
            .setContentText(alarm.name.ifEmpty { context.getString(R.string.alarm_default_name) })
            .setOngoing(upcoming.lockScreen.isNotEmpty())
            .setOnlyAlertOnce(true)
            .addAction(0, context.getString(action), skipIntent(context, alarm.id))
            .build()
        manager.notify(NotificationIds.UPCOMING, notification)
        return alarm
    }

    private fun baseBuilder(context: Context) = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_alarm)
        .preferSmallIcon()
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setSilent(true)
        .setContentIntent(
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )

    private fun timeOf(context: Context, alarm: Alarm): String =
        alarm.plannedWakeAt?.let { DateFormat.getTimeFormat(context).format(Date.from(it)) }.orEmpty()

    private fun skipIntent(context: Context, alarmId: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        alarmId.toInt(),
        Intent(context, UpcomingReceiver::class.java).setAction(ACTION_SKIP).putExtra(EXTRA_ALARM_ID, alarmId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * Not an alarm clock of its own, as it is no alarm, but exact, as an inexact one came late enough that the
     * notification an hour before was missing when looked for.
     */
    private fun planNextRefresh(context: Context, moment: Instant?) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val operation = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, UpcomingReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (moment == null) {
            alarmManager.cancel(operation)
        } else {
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, moment.toEpochMilli(), operation)
            } catch (e: SecurityException) {
                // Only possible on Android 12, where the user can take this away.
                AppLog.w(TAG, "Exact alarms are not allowed, the coming alarm may show late", e)
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, moment.toEpochMilli(), operation)
            }
        }
    }

    /** Tells the button of the notification apart from the planned update, which has no action. */
    fun isSkipAction(intent: Intent) = intent.action == ACTION_SKIP

    /** The alarm that the button of the notification belongs to. */
    fun alarmIdOf(intent: Intent) = intent.getLongExtra(EXTRA_ALARM_ID, -1L)
}

/** Updates the notifications at the planned moment, and skips a run from the button of a reminder. */
class UpcomingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as SmartSunriseApplication).container
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (UpcomingNotifications.isSkipAction(intent)) {
                    val alarmId = UpcomingNotifications.alarmIdOf(intent)
                    // Its run has begun while the button was still up, so it means this run, which would otherwise ring.
                    if (container.alarmRunStore.runningAlarmId.value == alarmId) {
                        SunriseService.stop(context, alarmId)
                    } else {
                        container.alarmController.dropNextRun(alarmId)
                    }
                }
                UpcomingNotifications.refresh(
                    context,
                    container.alarmRepository.alarms.first(),
                    container.settingsRepository.settings.first(),
                    container.alarmRunStore.runningAlarmId.value,
                )
            } catch (e: IOException) {
                AppLog.e(TAG, "Could not handle a coming alarm", e)
            } catch (e: RuntimeException) {
                AppLog.e(TAG, "Could not handle a coming alarm", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
