package de.sununtouch.smartsunrise.ui.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.os.BundleCompat
import de.sununtouch.smartsunrise.MainActivity
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.NextAlarmWidgetFit
import de.sununtouch.smartsunrise.domain.ReadableColor
import de.sununtouch.smartsunrise.domain.RemainingTime
import de.sununtouch.smartsunrise.domain.RemainingTimeChange
import de.sununtouch.smartsunrise.domain.SunriseVariator
import de.sununtouch.smartsunrise.domain.nextAlarm
import de.sununtouch.smartsunrise.ui.common.formatDayAndDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date
import kotlin.math.roundToInt

private const val TAG = "NextAlarmWidget"
private const val ACTION_TICK = "de.sununtouch.smartsunrise.action.NEXT_ALARM_WIDGET_TICK"
private const val WHITE = 0xFFFFFFFF.toInt()
private const val SECONDS_PER_MINUTE = 60L
private const val LINE_SP = 13

/** The size of the draft, for a launcher that tells none. */
private const val DEFAULT_WIDTH_DP = 328f
private const val DEFAULT_HEIGHT_DP = 150f

/** How far the sun moves from the start color of the alarm towards white, as in the draft (#58 WM2). */
private const val SUN_TOWARD_WHITE = 0.3

/** The color of the sun without an alarm or light, the same as the lower line. */
private const val SUN_WITHOUT_LIGHT = 0xFFD4CDD9.toInt()

/**
 * Shows the next alarm on the home screen on a calm surface: the time beside a sun in its start color, the day with
 * its name, and how long until it rings with the start of the sunrise (smart-sunrise#58 WM2).
 *
 * It changes along with the alarms, and in between only when the remaining time reads differently, through a system
 * alarm that does not wake the phone: while the screen is off, that update waits until it is switched on.
 */
class NextAlarmWidget : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_TICK) updateAsync(context) else super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) = updateAsync(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        updateAsync(context)

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(tickIntent(context))
    }

    private fun updateAsync(context: Context) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val alarms = (context.applicationContext as SmartSunriseApplication).container.alarmRepository.alarms.first()
                updateNextAlarmWidgets(context, alarms)
            } catch (e: RuntimeException) {
                AppLog.e(TAG, "Could not read the alarms for the widget", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * Brings all widgets up to date, off the main thread, and plans the next update for when the remaining time or the day
 * changes. The alarms run in this same process, so a failure here must not get any further: a widget that stays as it
 * was is no harm.
 */
internal fun updateNextAlarmWidgets(context: Context, alarms: List<Alarm>) {
    try {
        // Inside, as the system can refuse it, such as before the first unlock.
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, NextAlarmWidget::class.java))
        val alarm = alarms.nextAlarm()
        val now = Instant.now()
        ids.forEach { id -> manager.updateAppWidget(id, viewsFor(context, alarm, now, manager.getAppWidgetOptions(id))) }
        val wakeAt = alarm?.plannedWakeAt?.takeIf { ids.isNotEmpty() }
        planTick(context, wakeAt?.let { nextTick(now, it) })
    } catch (e: RuntimeException) {
        AppLog.e(TAG, "Could not update the widget", e)
    }
}

/** The earlier of the next change of the remaining time and midnight, when "Tomorrow" becomes "Today". */
private fun nextTick(now: Instant, wakeAt: Instant): Instant? {
    val zone = ZoneId.systemDefault()
    val midnight = now.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()
    return RemainingTimeChange.next(now, wakeAt)?.let { minOf(it, midnight) }
}

/** Plans the next update for exactly when the text changes, without waking the phone, or takes it away with [at] null. */
private fun planTick(context: Context, at: Instant?) {
    val alarms = context.getSystemService(AlarmManager::class.java) ?: return
    val intent = tickIntent(context)
    if (at == null) {
        alarms.cancel(intent)
        return
    }
    try {
        alarms.setExact(AlarmManager.RTC, at.toEpochMilli(), intent)
    } catch (e: SecurityException) {
        // Exact alarms can be taken away on Android 12. The text then changes a little late.
        AppLog.w(TAG, "Exact alarms are not allowed, the widget may update late", e)
        alarms.set(AlarmManager.RTC, at.toEpochMilli(), intent)
    }
}

private fun tickIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
    context,
    0,
    Intent(context, NextAlarmWidget::class.java).setAction(ACTION_TICK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

/**
 * From Android 12 on, the launcher knows all sizes the widget can appear in, such as upright and sideways, and picks the
 * matching view by itself. Before that there are only a smallest and a largest size, of which the upright phone uses
 * the smallest width with the largest height, and sideways the reverse, as in the clock widget.
 */
private fun viewsFor(context: Context, alarm: Alarm?, now: Instant, options: Bundle): RemoteViews {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val sizes = BundleCompat.getParcelableArrayList(options, AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
        if (!sizes.isNullOrEmpty()) {
            return RemoteViews(sizes.associateWith { nextAlarmViews(context, alarm, now, it.width, it.height) })
        }
    }
    val isUpright = context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
    val width = options.getInt(
        if (isUpright) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,
    )
    val height = options.getInt(
        if (isUpright) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,
    )
    // A launcher that tells no size gets the look of the draft.
    return nextAlarmViews(
        context,
        alarm,
        now,
        width.takeIf { it > 0 }?.toFloat() ?: DEFAULT_WIDTH_DP,
        height.takeIf { it > 0 }?.toFloat() ?: DEFAULT_HEIGHT_DP,
    )
}

/**
 * The widget for [alarm] at [now], or with no alarm for null, at a size of [widthDp] x [heightDp], into which it fits
 * itself (see [NextAlarmWidgetFit]). Internal for screenshots in tests.
 */
internal fun nextAlarmViews(context: Context, alarm: Alarm?, now: Instant, widthDp: Float, heightDp: Float): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_next_alarm)
    val openApp = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    views.setOnClickPendingIntent(R.id.widget_root, openApp)

    val fontScale = context.resources.configuration.fontScale
    val wakeAt = alarm?.plannedWakeAt?.atZone(ZoneId.systemDefault())
    if (alarm == null || wakeAt == null) {
        val padding = dpToPx(context, NextAlarmWidgetFit.paddingWithoutAlarm(heightDp, fontScale))
        views.setViewPadding(R.id.widget_root, padding, padding, padding, padding)
        views.setInt(R.id.widget_sun, "setColorFilter", SUN_WITHOUT_LIGHT)
        views.setTextViewText(R.id.widget_time, "")
        views.setViewVisibility(R.id.widget_time, View.GONE)
        views.setTextViewText(R.id.widget_title, context.getString(R.string.alarm_next_none))
        views.setTextViewText(R.id.widget_line, "")
        views.setViewVisibility(R.id.widget_line, View.GONE)
        return views
    }

    val light = SunriseVariator.lightFor(alarm, wakeAt.toLocalDate())
    val sun = if (light.enabled) ReadableColor.mix(light.startColor, WHITE, SUN_TOWARD_WHITE) else SUN_WITHOUT_LIGHT
    views.setInt(R.id.widget_sun, "setColorFilter", sun)
    views.setViewVisibility(R.id.widget_time, View.VISIBLE)
    views.setTextViewText(R.id.widget_time, timeText(context, wakeAt.toInstant()))
    views.setTextViewText(
        R.id.widget_title,
        listOf(dayText(context, wakeAt, now), alarm.name).filter { it.isNotEmpty() }.joinToString(" · "),
    )
    // While it rings, there is no time left to name.
    val remaining = remainingText(context, RemainingTime.between(now, wakeAt.toInstant()))
        .takeIf { wakeAt.toInstant().isAfter(now) }
        ?.let { context.getString(R.string.widget_rings_in, it) }
    // A snooze has had its sunrise already, so only a run still to come names its start.
    val sunriseStart = wakeAt.toInstant().minusSeconds(light.leadMinutes * SECONDS_PER_MINUTE)
        .takeIf { remaining != null && light.enabled && alarm.snoozedUntil == null }
        ?.let { context.getString(R.string.widget_sunrise_from, timeText(context, it)) }
    val fullLine = listOfNotNull(remaining, sunriseStart).joinToString(" · ")

    val fit = NextAlarmWidgetFit.choose(heightDp, fontScale, linesOf(context, fullLine, widthDp))
    val padding = dpToPx(context, fit.paddingDp)
    views.setViewPadding(R.id.widget_root, padding, padding, padding, padding)
    views.setTextViewTextSize(R.id.widget_time, TypedValue.COMPLEX_UNIT_SP, fit.timeSp.toFloat())
    val line = when (fit.line) {
        NextAlarmWidgetFit.Line.FULL -> fullLine
        NextAlarmWidgetFit.Line.REMAINING_ONLY -> remaining.orEmpty()
        NextAlarmWidgetFit.Line.NONE -> ""
    }
    views.setTextViewText(R.id.widget_line, line)
    views.setViewVisibility(R.id.widget_line, if (line.isEmpty()) View.GONE else View.VISIBLE)
    return views
}

/** In how many lines, one or two, [text] wraps at the size of the lower line in a widget [widthDp] wide. */
private fun linesOf(context: Context, text: String, widthDp: Float): Int {
    val density = context.resources.displayMetrics.density
    val paint = Paint().apply {
        textSize = LINE_SP * context.resources.configuration.fontScale * density
    }
    val room = (widthDp - 2 * NextAlarmWidgetFit.STEPS.first().paddingDp) * density
    return if (paint.measureText(text) <= room) 1 else 2
}

private fun dpToPx(context: Context, dp: Int): Int = (dp * context.resources.displayMetrics.density).roundToInt()

private fun timeText(context: Context, at: Instant): String = DateFormat.getTimeFormat(context).format(Date.from(at))

/** "Today", "Tomorrow", or further ahead the date in the one date format of the app. */
private fun dayText(context: Context, wakeAt: ZonedDateTime, now: Instant): String {
    val today = now.atZone(wakeAt.zone).toLocalDate()
    return when (val day = wakeAt.toLocalDate()) {
        today -> context.getString(R.string.widget_today)
        today.plusDays(1) -> context.getString(R.string.widget_tomorrow)
        else -> formatDayAndDate(day, today)
    }
}

/** The same words as `remainingText` of the screens, which needs a composition that a widget does not have. */
private fun remainingText(context: Context, remaining: RemainingTime): String = when {
    remaining.days > 0 -> context.getString(
        R.string.remaining_days,
        context.resources.getQuantityString(R.plurals.remaining_day_count, remaining.days, remaining.days),
        remaining.hours,
    )
    remaining.hours > 0 -> context.getString(R.string.remaining_hours, remaining.hours, remaining.minutes)
    else -> context.getString(R.string.value_minutes, remaining.minutes)
}
