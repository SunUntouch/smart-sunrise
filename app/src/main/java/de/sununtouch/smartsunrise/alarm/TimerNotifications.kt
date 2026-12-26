package de.sununtouch.smartsunrise.alarm

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import android.os.Build
import android.text.format.DateFormat
import java.util.Date
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.data.savingSettings
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.CountdownTimer
import de.sununtouch.smartsunrise.domain.TimerAddAmount
import de.sununtouch.smartsunrise.ui.ROUTE_TIMER
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException

private const val TAG = "TimerSync"
private const val CHANNEL = "timer"
private const val MILLIS_PER_SECOND = 1_000L
private const val EXTRA_TIMER_ID = "timer_id"
private const val ACTION_PAUSE = "de.sununtouch.smartsunrise.action.TIMER_PAUSE"
private const val ACTION_RESUME = "de.sununtouch.smartsunrise.action.TIMER_RESUME"
private const val ACTION_ADD_TIME = "de.sununtouch.smartsunrise.action.TIMER_ADD_TIME"
private const val ACTION_RESET = "de.sununtouch.smartsunrise.action.TIMER_RESET"
private const val ACTION_FIRE = "de.sununtouch.smartsunrise.action.TIMER_FIRE"

/** Leaves a moment for a timer that is already over, so that the system still accepts its alarm. */

/**
 * Makes the system follow the saved timers: one exact system alarm for each running timer and one notification for
 * each that has not ended. Everything else only changes what is saved, so the screen, the notification buttons and a
 * restart all end up here, and this can run at any time and as often as needed.
 *
 * These system alarms are deliberately not alarm clocks: they would show up as the next alarm of the phone, where only
 * real alarms belong. An alarm that has gone off without anything to do simply finds no timer in [TimerReceiver].
 */
internal object TimerSync {
    private var knownIds = emptySet<Long>()

    /**
     * Brings system alarms and notifications in line with [timers], and removes those of timers that are gone.
     *
     * @param isLive Whether the notification is a live update in the status bar, see [AppSettings.timerLiveUpdate].
     * @param ringingIds The timers that ring right now, which get no system alarm again.
     * @param addSeconds What the add button gives, which its short text names, see [AppSettings.timerAddSeconds].
     */
    fun apply(
        context: Context,
        timers: List<CountdownTimer>,
        themeColor: Int?,
        isLive: Boolean,
        ringingIds: Set<Long>,
        addSeconds: Int,
    ) {
        try {
            val manager = context.getSystemService(NotificationManager::class.java)
            val alarms = context.getSystemService(AlarmManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    context.getString(R.string.notification_channel_timer),
                    // Lower importance would hide it on the lock screen, which is where it is wanted.
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    setSound(null, null)
                    enableVibration(false)
                },
            )
            val now = System.currentTimeMillis()
            for (id in knownIds - timers.map { it.id }.toSet()) {
                alarms.cancel(fireIntent(context, id))
                manager.cancel(notificationId(id))
            }
            knownIds = timers.map { it.id }.toSet()

            for (timer in timers) {
                val fireAt = timer.fireAt(now, isRinging = timer.id in ringingIds)
                if (fireAt == null) alarms.cancel(fireIntent(context, timer.id)) else plan(context, alarms, timer.id, fireAt)
                if (timer.hasEndedAt(now)) {
                    manager.cancel(notificationId(timer.id))
                } else {
                    manager.notify(notificationId(timer.id), build(context, timer, themeColor, now, isLive, addSeconds))
                }
            }
        } catch (e: RuntimeException) {
            AppLog.e(TAG, "Could not bring the timers up to date", e)
        }
    }

    /** Takes the running notification away as soon as a timer rings, since the ringing one replaces it. */
    fun cancelNotification(context: Context, id: Long) {
        context.getSystemService(NotificationManager::class.java).cancel(notificationId(id))
    }

    private fun plan(context: Context, alarms: AlarmManager, id: Long, at: Long) {
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fireIntent(context, id))
        } catch (e: SecurityException) {
            // Only possible on Android 12, where the user can take this away. Late is better than never.
            AppLog.w(TAG, "Exact alarms are not allowed, the timer may ring late", e)
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fireIntent(context, id))
        }
    }

    private fun notificationId(id: Long) = NotificationIds.TIMER_BASE + (id % Int.MAX_VALUE.div(2)).toInt()

    private fun fireIntent(context: Context, id: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        id.toInt(),
        Intent(context, TimerReceiver::class.java).setAction(ACTION_FIRE).putExtra(EXTRA_TIMER_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * The same buttons in every layout, with short texts (smart-sunrise#58 WM3, #51 N4, V7): while it runs "+1 min",
     * "Pause" and "Stop", which resets it, and while it is paused "Reset" and "Resume". With a large font a running
     * timer leaves out "Stop", as three plain buttons in a line cut off their texts; it stays in the app.
     */
    private fun build(
        context: Context,
        timer: CountdownTimer,
        themeColor: Int?,
        now: Long,
        isLive: Boolean,
        addSeconds: Int,
    ): Notification {
        val remaining = timer.remainingAt(now)
        val promotes = isLive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA
        val text = if (timer.isRunning) {
            // The layout of a live update shows no counting time on every phone, so it tells when the timer ends.
            if (promotes) {
                context.getString(R.string.timer_ends_at, DateFormat.getTimeFormat(context).format(Date(now + remaining)))
            } else {
                context.getString(R.string.timer_running)
            }
        } else {
            context.getString(R.string.timer_paused_at, CountdownTimer.format(remaining))
        }
        val add = button(context, timer, R.drawable.ic_add, R.string.timer_add_time, ACTION_ADD_TIME, addText(context, addSeconds))
        val main = if (timer.isRunning) {
            button(context, timer, R.drawable.ic_pause, R.string.timer_pause, ACTION_PAUSE, R.string.notification_pause)
        } else {
            button(context, timer, R.drawable.ic_play, R.string.timer_resume, ACTION_RESUME, R.string.notification_resume)
        }
        // The first button, the main one and maybe a third, in this order on both layouts.
        val (side, extra) = if (timer.isRunning) {
            val end = button(context, timer, R.drawable.ic_stop, R.string.timer_reset, ACTION_RESET, R.string.notification_end)
            add to end.takeUnless { isLargeNotificationFont(context) }
        } else {
            button(context, timer, R.drawable.ic_stop, R.string.timer_reset, ACTION_RESET, resetText(context)) to null
        }
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_timer)
            .preferSmallIcon()
            .setColor(notificationAccent(context, themeColor))
            .setContentTitle(timerTitle(context, timer.label))
            .setContentText(text)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setSilent(true)
            .setOngoing(true)
            .setContentIntent(openScreenIntent(context, ROUTE_TIMER, NotificationIds.TIMER_BASE))
            .setShowWhen(timer.isRunning)
            .setUsesChronometer(timer.isRunning)
            .setChronometerCountDown(true)
            .setWhen(now + remaining)
        // A live update sits in the status bar with its time, but only in the layout of the system, so it gives up the
        // round buttons of the own view for plain ones.
        if (promotes) {
            // The system gives plain buttons equal widths on one line and cuts their texts off.
            listOfNotNull(side, main, extra).forEach { builder.addAction(it.icon, it.text(context), it.onClick) }
            // HyperOS has an island of its own, with large buttons like its own clock, which it only draws for a
            // notification that is no live update of Android.
            return if (HyperOsFocus.isAvailable(context)) {
                // The island keeps its own symbols: the cross for reset, as on the clock of HyperOS.
                val islandReset = button(context, timer, R.drawable.ic_close, R.string.timer_reset, ACTION_RESET)
                val focus = HyperOsFocus.timerExtras(
                    context = context,
                    title = timerTitle(context, timer.label),
                    state = context.getString(if (timer.isRunning) R.string.nav_timer else R.string.timer_paused),
                    remainingMillis = remaining,
                    isRunning = timer.isRunning,
                    totalMillis = timer.durationMillis,
                    now = now,
                    accent = notificationAccent(context, themeColor),
                    actions = listOf(
                        HyperOsFocus.Action(add, isAccent = true),
                        HyperOsFocus.Action(main, isAccent = true, hasRing = true),
                        HyperOsFocus.Action(islandReset),
                    ),
                )
                builder.addExtras(focus).build()
            } else {
                builder.setRequestPromotedOngoing(true).build()
            }
        }
        val view = clockNotificationView(
            context = context,
            themeColor = themeColor,
            // The view counts by the time since the phone started, unlike the timer itself.
            base = SystemClock.elapsedRealtime() + remaining,
            isCounting = timer.isRunning,
            countsDown = true,
            text = text,
            side = side,
            main = main,
            isPause = timer.isRunning,
            extra = extra,
        )
        return builder
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomBigContentView(view)
            .build()
    }

    private fun button(
        context: Context,
        timer: CountdownTimer,
        @DrawableRes icon: Int,
        @StringRes label: Int,
        action: String,
        shortText: String? = null,
    ) = ClockButton(
        icon = icon,
        label = label,
        shortText = shortText,
        onClick = PendingIntent.getBroadcast(
            context,
            action.hashCode() + timer.id.toInt(),
            Intent(context, TimerReceiver::class.java).setAction(action).putExtra(EXTRA_TIMER_ID, timer.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ),
    )

    /** A button with [shortText] as the text of a plain button, and [label] as its description. */
    private fun button(
        context: Context,
        timer: CountdownTimer,
        @DrawableRes icon: Int,
        @StringRes label: Int,
        action: String,
        @StringRes shortText: Int,
    ) = button(context, timer, icon, label, action, context.getString(shortText))
}

/** The short text of the add button, such as "+1 min", "+30 s" or "+1:30" (smart-sunrise#51 N4). */
/** The label of a timer, such as "Pizza", or "Timer" for one without (smart-sunrise#94). */
internal fun timerTitle(context: Context, label: String?): String = label ?: context.getString(R.string.nav_timer)

internal fun addText(context: Context, addSeconds: Int): String {
    val amount = TimerAddAmount.of(addSeconds)
    return when (amount.kind) {
        TimerAddAmount.Kind.MINUTES -> context.getString(R.string.notification_add_minutes, amount.minutes)
        TimerAddAmount.Kind.SECONDS -> context.getString(R.string.notification_add_seconds, amount.seconds)
        TimerAddAmount.Kind.MINUTES_AND_SECONDS ->
            context.getString(R.string.notification_add_minutes_seconds, amount.minutes, amount.seconds)
    }
}

/** Changes one saved timer, and removes those a change to null leaves behind. */
internal suspend fun SettingsRepository.updateTimer(id: Long, change: (CountdownTimer) -> CountdownTimer?) {
    setTimers(settings.first().timers.mapNotNull { if (it.id == id) change(it) else it })
}

/**
 * Removes the timers that rang, or lets them go on with added time. A button can also come in after a restart of the
 * app, when the service no longer knows what rang, and only then every timer that has ended counts: otherwise one that is
 * just about to ring would go away silently (smart-sunrise#149). Without readable settings nothing is saved, as that would
 * overwrite the real timers.
 */
internal suspend fun SettingsRepository.saveEndOfRinging(ringingIds: Set<Long>, addTime: Boolean, now: Long) {
    savingSettings("Could not save the timers after the ringing ended") {
        val saved = settings.first()
        val affected = ringingIds.ifEmpty { saved.timers.filter { it.hasEndedAt(now) }.map { it.id }.toSet() }
        setTimers(
            saved.timers.mapNotNull { timer ->
                when {
                    timer.id !in affected -> timer
                    addTime -> timer.withAddedTimeAt(now, saved.timerAddSeconds * MILLIS_PER_SECOND)
                    else -> null
                }
            },
        )
    }
}

/** Receives the end of a timer from the system, and the buttons of its notification. */
class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_TIMER_ID, -1)
        // Right away instead of after reading the settings, as the system only allows this for a short while.
        if (intent.action == ACTION_FIRE) {
            try {
                ContextCompat.startForegroundService(context, TimerRingService.ringIntent(context, id))
            } catch (e: IllegalStateException) {
                // Android 12 refuses this after an inexact alarm, see TimerSync.plan (smart-sunrise#188).
                AppLog.w(TAG, "May not start the ringing of timer $id", e)
                tellRunOut(context, id)
            }
            return
        }

        val repository = (context.applicationContext as SmartSunriseApplication).container.settingsRepository
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val now = System.currentTimeMillis()
                val addMillis = repository.settings.first().timerAddSeconds * MILLIS_PER_SECOND
                repository.updateTimer(id) { timer ->
                    when (intent.action) {
                        ACTION_PAUSE -> timer.pausedAt(now)
                        ACTION_RESUME -> timer.resumedAt(now)
                        ACTION_ADD_TIME -> timer.withAddedTimeAt(now, addMillis)
                        ACTION_RESET -> null
                        else -> timer
                    }
                }
            } catch (e: IOException) {
                AppLog.e(TAG, "Could not handle a button of the timer", e)
            } catch (e: RuntimeException) {
                AppLog.e(TAG, "Could not handle a button of the timer", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun tellRunOut(context: Context, id: Long) {
        val repository = (context.applicationContext as SmartSunriseApplication).container.settingsRepository
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                TimerRunOutNotification.tell(context.applicationContext, repository, id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                AppLog.e(TAG, "Could not tell that timer $id ran out", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
