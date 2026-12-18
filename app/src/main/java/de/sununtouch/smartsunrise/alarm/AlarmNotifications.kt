package de.sununtouch.smartsunrise.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import de.sununtouch.smartsunrise.MainActivity
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.RunButton
import de.sununtouch.smartsunrise.domain.RunStatus
import de.sununtouch.smartsunrise.domain.RunStatusKind
import de.sununtouch.smartsunrise.ui.alarm.AlarmActivity
import java.util.Date

/**
 * Builds the notifications of a run.
 *
 * There are two, because they appear at different times. The one of the service exists from the start of
 * the run, as a foreground service requires it, and tells what the run does. The alert appears when the
 * screen has to light up: on a locked or sleeping device its full-screen intent opens the alarm screen,
 * which an app in the background could not do by itself. While the alert is up, it tells the status and
 * the other one folds away, so that there is one set of buttons only.
 */
class AlarmNotifications(private val context: Context) {

    private val notificationManager = context.getSystemService(NotificationManager::class.java)

    /**
     * The alarm whose run the buttons belong to. Snooze carries it, so that a late second press cannot snooze the
     * alarm that runs next.
     */
    var runAlarmId: Long? = null

    /** Safe to call often, as the system ignores a channel it already knows. */
    fun createChannels() {
        notificationManager.deleteNotificationChannel(OLD_CHANNEL_RUNNING)
        notificationManager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    CHANNEL_RUNNING,
                    context.getString(R.string.notification_channel_running),
                    // Stays folded away, as the alert already shows everything while the alarm is on the screen.
                    NotificationManager.IMPORTANCE_MIN,
                ),
                // For those who want to see the run on the lock screen and in the list of notifications.
                NotificationChannel(
                    CHANNEL_STATUS,
                    context.getString(R.string.notification_channel_running_visible),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    setSound(null, null)
                    enableVibration(false)
                },
                // The service plays sound and vibration itself, on the alarm stream.
                NotificationChannel(
                    CHANNEL_ALERT,
                    context.getString(R.string.notification_channel_alert),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setBypassDnd(true)
                },
                NotificationChannel(
                    CHANNEL_MISSED,
                    context.getString(R.string.notification_channel_missed),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            ),
        )
    }

    /**
     * The folded notification of the service before the run is set up. While the alert is up, the service shows that
     * one instead, so that the run has one entry only (smart-sunrise#49, N1).
     */
    fun quiet(name: String): Notification = serviceBuilder(CHANNEL_RUNNING, name)
        .setContentText(context.getString(R.string.notification_running_text))
        .setContentIntent(alarmScreenIntent())
        .addAction(0, context.getString(R.string.alarm_stop), stopServiceIntent())
        .build()

    /**
     * The notification of the service with what the run does, a counting time and its buttons.
     *
     * @param isVisible Whether it shows like any other notification, or stays folded away.
     * @param hasScreen Whether there is an alarm screen to open, which there is none after an ended light.
     * @param needsTask Whether stopping needs the dismiss task.
     * @param isLive Whether it also sits in the status bar, which only a visible one can.
     */
    fun running(
        name: String,
        status: RunStatus,
        isVisible: Boolean,
        hasScreen: Boolean,
        needsTask: Boolean,
        themeColor: Int?,
        isLive: Boolean,
    ): Notification {
        val builder = serviceBuilder(if (isVisible) CHANNEL_STATUS else CHANNEL_RUNNING, name)
            .setColor(notificationAccent(context, themeColor))
            .setContentIntent(if (hasScreen) alarmScreenIntent() else appIntent())
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .tell(status, needsTask)
        return if (isLive && isVisible) builder.buildLive(name, status, needsTask, themeColor) else builder.build()
    }

    /**
     * Puts the notification into the status bar: on the island of HyperOS, and elsewhere as a live update of Android.
     * Both are extras, so if one fails, the plain notification is posted.
     */
    private fun NotificationCompat.Builder.buildLive(
        name: String,
        status: RunStatus,
        needsTask: Boolean,
        themeColor: Int?,
    ): Notification {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return build()
        return runCatching {
            if (HyperOsFocus.isAvailable(context)) {
                val focus = HyperOsFocus.alarmExtras(
                    context = context,
                    title = name.ifEmpty { context.getString(R.string.alarm_default_name) },
                    state = textOf(status),
                    countsTo = status.countsTo.toEpochMilli(),
                    countsFrom = status.countsFrom.toEpochMilli(),
                    countsDown = status.countsDown,
                    now = System.currentTimeMillis(),
                    accent = notificationAccent(context, themeColor),
                    actions = status.buttons.map { button ->
                        val isStop = button == RunButton.STOP
                        HyperOsFocus.Action(clockButton(button, needsTask), isAccent = isStop, hasRing = isStop && status.countsDown)
                    },
                )
                // Into a copy, so that a plain notification is still left if the island cannot be built.
                build().apply { extras.putAll(focus) }
            } else {
                setRequestPromotedOngoing(true).build()
            }
        }.getOrElse {
            AppLog.w(TAG, "The run could not be put into the status bar", it)
            build()
        }
    }

    private fun serviceBuilder(channel: String, name: String) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_alarm)
        .preferSmallIcon()
        .setContentTitle(name.ifEmpty { context.getString(R.string.alarm_default_name) })
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        // A lead with sound only has no alarm screen yet, so this is the only way to stop it on a locked phone.
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setOngoing(true)

    /** Adds the text, the counting time and the buttons of a [status]. The system counts the time by itself. */
    private fun NotificationCompat.Builder.tell(status: RunStatus, needsTask: Boolean) = apply {
        setContentText(textOf(status))
        setShowWhen(true)
        setWhen(status.countsTo.toEpochMilli())
        setUsesChronometer(true)
        setChronometerCountDown(status.countsDown)
        for (button in status.buttons) {
            val action = clockButton(button, needsTask)
            addAction(action.icon, action.text(context), action.onClick)
        }
    }

    private fun clockButton(button: RunButton, needsTask: Boolean): ClockButton = when (button) {
        RunButton.STOP -> ClockButton(R.drawable.ic_stop, R.string.alarm_stop, stopIntent(needsTask))
        RunButton.END_LIGHT ->
            ClockButton(R.drawable.ic_light_off, R.string.notification_end_light, serviceIntent(SunriseService.ACTION_END_LIGHT))
        RunButton.SNOOZE ->
            ClockButton(R.drawable.ic_snooze, R.string.alarm_snooze, snoozeIntent(), snoozeText(context))
    }

    private fun textOf(status: RunStatus): String = runStatusText(context, status)

    /**
     * The alert, which opens the alarm screen on a locked or sleeping device, or else shows as a heads-up. With
     * [needsTask], its Stop button opens the alarm screen with the task, as stopping needs it.
     *
     * The service posts it as its own notification while it is up, in place of the notification of the service, so
     * that the run has one entry only (smart-sunrise#49, N1).
     *
     * @param status What the run does, which also decides the buttons. Without it, there are Stop and, with [canSnooze],
     * Snooze.
     * @param isUpdate Whether this only brings an alert that is up to date, without announcing it again.
     * @param isSilent Whether it neither shows as a heads-up nor opens the alarm screen, as that is in view already. A
     * heads-up that is up goes away.
     * @param isLive Whether it sits in the status bar. Only for a device in use, which gets no full-screen alarm screen
     * anyway, so that on a sleeping or locked one the alert stays exactly the one that opens the screen.
     */
    fun alert(
        name: String,
        canSnooze: Boolean,
        needsTask: Boolean,
        status: RunStatus?,
        isUpdate: Boolean = false,
        isSilent: Boolean = false,
        isLive: Boolean = false,
        themeColor: Int? = null,
    ): Notification {
        // Before Android 9, only a less important channel keeps a notification from showing as a heads-up.
        val isQuietChannel = isSilent && Build.VERSION.SDK_INT < Build.VERSION_CODES.P
        val builder = NotificationCompat.Builder(context, if (isQuietChannel) CHANNEL_STATUS else CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_alarm)
            .preferSmallIcon()
            .setContentTitle(name)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(alarmScreenIntent())
            .setFullScreenIntent(alarmScreenIntent(), true)
            .setOnlyAlertOnce(isUpdate)
            .setSilent(isSilent)
            .setDeleteIntent(serviceIntent(SunriseService.ACTION_ALERT_DISMISSED))
            // As the notification of the service, it must show at once and not after the delay Android allows itself.
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (status != null) {
            builder.tell(status, needsTask)
        } else {
            builder.addAction(0, context.getString(R.string.alarm_stop), stopIntent(needsTask))
            if (canSnooze) {
                builder.addAction(
                    0,
                    snoozeText(context),
                    snoozeIntent(),
                )
            }
        }
        return if (isLive && status != null) {
            builder.setColor(notificationAccent(context, themeColor)).buildLive(name, status, needsTask, themeColor)
        } else {
            builder.build()
        }
    }

    /** Posts [notification] plainly, for when the service cannot show it as its own. */
    fun post(id: Int, notification: Notification) {
        notificationManager.notify(id, notification)
    }

    /**
     * Removes the alert. The service takes it away by going back to its own notification, so this is only for one
     * that is no longer the notification of the service.
     */
    fun cancelAlert() {
        notificationManager.cancel(NotificationIds.ALARM_ALERT)
    }

    /** Stays visible after an alarm rang out with all its repeats, so that it does not go unnoticed. */
    fun showMissed(alarmId: Long, name: String) {
        val notification = NotificationCompat.Builder(context, CHANNEL_MISSED)
            .setSmallIcon(R.drawable.ic_alarm)
            .preferSmallIcon()
            .setContentTitle(context.getString(R.string.notification_missed_title))
            .setContentText(name)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(appIntent())
            .build()
        notificationManager.notify(NotificationIds.MISSED_ALARM_BASE + alarmId.toInt(), notification)
    }

    /** Stops the run, or opens the alarm screen with the task if stopping [needsTask]. */
    fun stopIntent(needsTask: Boolean): PendingIntent = if (needsTask) {
        PendingIntent.getActivity(
            context,
            REQUEST_TASK,
            Intent(context, AlarmActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(AlarmActivity.EXTRA_SHOW_TASK, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    } else {
        stopServiceIntent()
    }

    /** Stops the run of [runAlarmId] only, so that a button left over from it cannot stop the next run. */
    private fun stopServiceIntent(): PendingIntent = PendingIntent.getService(
        context,
        SunriseService.ACTION_STOP.hashCode(),
        SunriseService.stopIntent(context, runAlarmId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun alarmScreenIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun appIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun snoozeIntent(): PendingIntent = PendingIntent.getService(
        context,
        SunriseService.ACTION_SNOOZE.hashCode(),
        SunriseService.snoozeIntent(context, runAlarmId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun serviceIntent(action: String): PendingIntent = PendingIntent.getService(
        context,
        action.hashCode(),
        Intent(context, SunriseService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        /** Channels cannot get less important later on, so the quiet one has a new ID and replaces the old one. */
        private const val OLD_CHANNEL_RUNNING = "run_status"
        private const val TAG = "AlarmNotifications"
        private const val REQUEST_TASK = 1

        private const val CHANNEL_RUNNING = "run_status_quiet"
        private const val CHANNEL_STATUS = "run_status_visible"
        private const val CHANNEL_ALERT = "alarm_alert"
        private const val CHANNEL_MISSED = "alarm_missed"
    }
}

/** What a run does, in the words of its notification, such as "Snoozing until 07:10". */
internal fun runStatusText(context: Context, status: RunStatus): String {
    val time = DateFormat.getTimeFormat(context).format(Date.from(status.countsTo))
    return when (status.kind) {
        RunStatusKind.WAITING -> context.getString(R.string.notification_run_waiting, time)
        RunStatusKind.LIGHT -> context.getString(R.string.notification_run_light, time)
        RunStatusKind.LIGHT_ENDED -> context.getString(R.string.notification_run_light_ended, time)
        RunStatusKind.RINGING -> context.getString(R.string.notification_run_ringing)
        RunStatusKind.SNOOZED_WITH_LIGHT, RunStatusKind.SNOOZED -> context.getString(R.string.notification_run_snoozed, time)
    }
}
