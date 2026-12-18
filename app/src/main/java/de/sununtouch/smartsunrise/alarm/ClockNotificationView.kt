package de.sununtouch.smartsunrise.alarm

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import de.sununtouch.smartsunrise.MainActivity
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.ui.theme.appColorScheme

private const val ROUND_BUTTON_DP = 56
private const val ROUND_BUTTON_INSET_DP = 14

/** From this font scale on, three plain buttons in a line and long button texts get cut off. */
private const val LARGE_FONT_SCALE = 1.3f

/** Whether the font of the phone is so large that notifications use fewer and shorter buttons (#51 V7). */
internal fun isLargeNotificationFont(context: Context): Boolean =
    context.resources.configuration.fontScale >= LARGE_FONT_SCALE

/** "Reset" on a button, in a shorter word where the font is large and the long one gets cut off. */
internal fun resetText(context: Context): String = context.getString(
    if (isLargeNotificationFont(context)) R.string.notification_reset_short else R.string.notification_reset,
)

/** "Snooze" on a button, in a shorter word where the font is large and the long one gets cut off (smart-sunrise#64). */
internal fun snoozeText(context: Context): String = context.getString(
    if (isLargeNotificationFont(context)) R.string.notification_snooze_short else R.string.alarm_snooze,
)

/**
 * A button of the expanded notification of a stopwatch or timer.
 *
 * @property label What the button does, as its description and, without [shortText], as its text.
 * @property shortText A text of its own for a plain button, such as "+1 min" (smart-sunrise#51 N4).
 */
internal class ClockButton(
    @param:DrawableRes val icon: Int,
    @param:StringRes val label: Int,
    val onClick: PendingIntent,
    val shortText: String? = null,
) {
    /** The text of a plain button of the system. */
    fun text(context: Context): String = shortText ?: context.getString(label)
}

/**
 * The expanded notification that stopwatch and timer share: the counting time and a text, with round buttons next to
 * them in one line. The system counts the time by itself, so this costs no power between changes.
 *
 * @param base Where the chronometer of the view counts from, in the time since the phone started.
 * @param isPause Whether the main button pauses. It then has the secondary color, and otherwise the primary one.
 * @param extra A third button after the main one, such as stop for a running timer. Three buttons beside the time
 * leave it too little room, so with it the buttons go into a line below time and text.
 */
internal fun clockNotificationView(
    context: Context,
    themeColor: Int?,
    base: Long,
    isCounting: Boolean,
    countsDown: Boolean,
    text: String,
    side: ClockButton,
    main: ClockButton,
    isPause: Boolean,
    extra: ClockButton? = null,
): RemoteViews {
    val layout = if (extra != null) R.layout.notification_clock_below else R.layout.notification_clock
    val views = RemoteViews(context.packageName, layout)
    views.setChronometer(R.id.clock_time, base, null, isCounting)
    views.setChronometerCountDown(R.id.clock_time, countsDown)
    views.setTextViewText(R.id.clock_text, text)

    val scheme = notificationColorScheme(context, themeColor)
    views.setImageViewBitmap(
        R.id.clock_side_button,
        roundIcon(context, side.icon, scheme.secondaryContainer.toArgb(), scheme.onSecondaryContainer.toArgb()),
    )
    views.setContentDescription(R.id.clock_side_button, context.getString(side.label))
    views.setOnClickPendingIntent(R.id.clock_side_button, side.onClick)

    val fill = if (isPause) scheme.secondary else scheme.primary
    val tint = if (isPause) scheme.onSecondary else scheme.onPrimary
    views.setImageViewBitmap(R.id.clock_main_button, roundIcon(context, main.icon, fill.toArgb(), tint.toArgb()))
    views.setContentDescription(R.id.clock_main_button, context.getString(main.label))
    views.setOnClickPendingIntent(R.id.clock_main_button, main.onClick)

    if (extra != null) {
        views.setImageViewBitmap(
            R.id.clock_extra_button,
            roundIcon(context, extra.icon, scheme.secondaryContainer.toArgb(), scheme.onSecondaryContainer.toArgb()),
        )
        views.setContentDescription(R.id.clock_extra_button, context.getString(extra.label))
        views.setOnClickPendingIntent(R.id.clock_extra_button, extra.onClick)
    }
    return views
}

/** A notification follows the system instead of the theme setting of the app, as its background is up to the system. */
private fun notificationColorScheme(context: Context, themeColor: Int?): ColorScheme {
    val isDark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES
    return appColorScheme(context, themeColor, isDark)
}

/** The color of the theme for the icon and the name of a notification. */
internal fun notificationAccent(context: Context, themeColor: Int?): Int =
    notificationColorScheme(context, themeColor).primary.toArgb()

/** Opens the app at the screen of [route], also if it is already open on another one. */
internal fun openScreenIntent(context: Context, route: String, requestCode: Int): PendingIntent =
    PendingIntent.getActivity(
        context,
        requestCode,
        Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_ROUTE, route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

/** Drawn as a picture, as a notification can only color the background of a button from Android 12 on. */
private fun roundIcon(context: Context, @DrawableRes icon: Int, fill: Int, tint: Int): Bitmap {
    val density = context.resources.displayMetrics.density
    val size = (ROUND_BUTTON_DP * density).toInt()
    val inset = (ROUND_BUTTON_INSET_DP * density).toInt()
    val bitmap = createBitmap(size, size)
    val canvas = Canvas(bitmap)
    canvas.drawCircle(size / 2f, size / 2f, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill })
    requireNotNull(ContextCompat.getDrawable(context, icon)).mutate().apply {
        setTint(tint)
        setBounds(inset, inset, size - inset, size - inset)
        draw(canvas)
    }
    return bitmap
}
