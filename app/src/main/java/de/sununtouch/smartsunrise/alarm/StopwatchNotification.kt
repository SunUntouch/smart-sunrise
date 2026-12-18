package de.sununtouch.smartsunrise.alarm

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
import androidx.core.app.NotificationCompat
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.Stopwatch
import de.sununtouch.smartsunrise.ui.ROUTE_STOPWATCH
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException

private const val TAG = "StopwatchNotification"
private const val CHANNEL = "stopwatch"
private const val ACTION_LAP = "de.sununtouch.smartsunrise.action.STOPWATCH_LAP"
private const val ACTION_PAUSE = "de.sununtouch.smartsunrise.action.STOPWATCH_PAUSE"
private const val ACTION_RESUME = "de.sununtouch.smartsunrise.action.STOPWATCH_RESUME"
private const val ACTION_RESET = "de.sununtouch.smartsunrise.action.STOPWATCH_RESET"

/**
 * Shows a stopwatch that is not at zero in the status bar and on the lock screen, with its buttons. The system counts
 * the time in this notification by itself, so it costs no power and needs no service. Like the screen, it only follows
 * the saved [Stopwatch], and a failure stays in here, as this process also runs the alarms.
 */
internal object StopwatchNotification {

    /** Shows the state of [watch], or takes the notification away if it is at zero. Can run at any time. */
    fun refresh(context: Context, watch: Stopwatch, themeColor: Int?, isLive: Boolean) {
        try {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (watch.isReset) {
                manager.cancel(NotificationIds.STOPWATCH)
                return
            }
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    context.getString(R.string.notification_channel_stopwatch),
                    // Lower importance would hide it on the lock screen, which is where it is wanted.
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    setSound(null, null)
                    enableVibration(false)
                },
            )
            manager.notify(NotificationIds.STOPWATCH, build(context, watch, themeColor, isLive))
        } catch (e: RuntimeException) {
            AppLog.e(TAG, "Could not update the notification of the stopwatch", e)
        }
    }

    /**
     * The collapsed notification is the standard one, and the expanded one has its buttons next to the text. A live
     * update sits in the status bar with its time, but only in the layout of the system, so it has plain buttons. On
     * HyperOS it becomes a focus notification instead, which HyperOS draws on its island like its own stopwatch, see
     * [HyperOsFocus].
     */
    private fun build(context: Context, watch: Stopwatch, themeColor: Int?, isLive: Boolean): Notification {
        val now = System.currentTimeMillis()
        val elapsed = watch.elapsedAt(now)
        val text = if (watch.isRunning) {
            lapsOrRunning(context, watch)
        } else {
            context.getString(R.string.stopwatch_paused_at, Stopwatch.format(elapsed))
        }
        val side = if (watch.isRunning) {
            button(context, R.drawable.ic_flag, R.string.stopwatch_lap, ACTION_LAP)
        } else {
            button(context, R.drawable.ic_reset, R.string.stopwatch_reset, ACTION_RESET, resetText(context))
        }
        val main = if (watch.isRunning) {
            button(context, R.drawable.ic_pause, R.string.stopwatch_pause, ACTION_PAUSE)
        } else {
            button(context, R.drawable.ic_play, R.string.stopwatch_resume, ACTION_RESUME, R.string.notification_resume)
        }
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stopwatch)
            .preferSmallIcon()
            .setColor(notificationAccent(context, themeColor))
            .setContentTitle(context.getString(R.string.nav_stopwatch))
            .setContentText(text)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setSilent(true)
            .setOngoing(true)
            .setContentIntent(openScreenIntent(context, ROUTE_STOPWATCH, NotificationIds.STOPWATCH))
            .setShowWhen(watch.isRunning)
            .setUsesChronometer(watch.isRunning)
            .setWhen(now - elapsed)
        if (isLive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            builder
                .addAction(side.icon, side.text(context), side.onClick)
                .addAction(main.icon, main.text(context), main.onClick)
            // HyperOS has an island of its own, like for its own clock, which it only draws for a notification that is
            // no live update of Android.
            return if (HyperOsFocus.isAvailable(context)) {
                val focus = HyperOsFocus.stopwatchExtras(
                    context = context,
                    title = context.getString(R.string.nav_stopwatch),
                    state = if (watch.isRunning) text else context.getString(R.string.timer_paused),
                    elapsedMillis = elapsed,
                    isRunning = watch.isRunning,
                    now = now,
                    accent = notificationAccent(context, themeColor),
                    actions = listOf(HyperOsFocus.Action(main, isAccent = true), HyperOsFocus.Action(side)),
                )
                builder.addExtras(focus).build()
            } else {
                builder.setRequestPromotedOngoing(true).build()
            }
        }
        val view = clockNotificationView(
            context = context,
            themeColor = themeColor,
            // The view counts by the time since the phone started, unlike the stopwatch itself.
            base = SystemClock.elapsedRealtime() - elapsed,
            isCounting = watch.isRunning,
            countsDown = false,
            text = text,
            side = side,
            main = main,
            isPause = watch.isRunning,
        )
        return builder
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomBigContentView(view)
            .build()
    }

    private fun lapsOrRunning(context: Context, watch: Stopwatch): String = if (watch.laps.isEmpty()) {
        context.getString(R.string.stopwatch_running)
    } else {
        context.resources.getQuantityString(R.plurals.stopwatch_laps, watch.laps.size, watch.laps.size)
    }

    /** A button with [label] as its description and, without [shortText], as its text. */
    private fun button(
        context: Context,
        @DrawableRes icon: Int,
        @StringRes label: Int,
        action: String,
        @StringRes shortText: Int? = null,
    ) = button(context, icon, label, action, shortText?.let(context::getString))

    private fun button(
        context: Context,
        @DrawableRes icon: Int,
        @StringRes label: Int,
        action: String,
        shortText: String?,
    ) = ClockButton(
        icon = icon,
        label = label,
        shortText = shortText,
        onClick = PendingIntent.getBroadcast(
            context,
            action.hashCode(),
            Intent(context, StopwatchActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ),
    )
}

/** Handles the buttons of the notification. The screen and the notification both follow what is saved here. */
class StopwatchActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repository = (context.applicationContext as SmartSunriseApplication).container.settingsRepository
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val watch = repository.settings.first().stopwatch
                val now = System.currentTimeMillis()
                when (intent.action) {
                    ACTION_LAP -> repository.setStopwatch(watch.withLap(now))
                    ACTION_PAUSE -> repository.setStopwatch(watch.paused(now))
                    ACTION_RESUME -> repository.setStopwatch(watch.started(now))
                    ACTION_RESET -> repository.setStopwatch(Stopwatch())
                }
            } catch (e: IOException) {
                AppLog.e(TAG, "Could not handle a button of the stopwatch", e)
            } catch (e: RuntimeException) {
                AppLog.e(TAG, "Could not handle a button of the stopwatch", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
