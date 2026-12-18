package de.sununtouch.smartsunrise.ui.widget

import android.app.LocaleManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.icu.text.TimeZoneNames
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.Spannable
import android.text.SpannableString
import android.text.format.DateFormat
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.util.SizeF
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.IdRes
import androidx.core.graphics.createBitmap
import androidx.core.os.BundleCompat
import de.sununtouch.smartsunrise.MainActivity
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.alarm.openScreenIntent
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.ClockWidgetAlignment
import de.sununtouch.smartsunrise.domain.ClockWidgetDate
import de.sununtouch.smartsunrise.domain.ClockWidgetLook
import de.sununtouch.smartsunrise.domain.ClockWidgetNotePosition
import de.sununtouch.smartsunrise.domain.ClockWidgetStyle
import de.sununtouch.smartsunrise.domain.ClockWidgetText
import de.sununtouch.smartsunrise.domain.ClockWidgetWidths
import de.sununtouch.smartsunrise.domain.WorldClock
import de.sununtouch.smartsunrise.ui.ROUTE_WORLD_CLOCK
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.io.IOException

private const val TAG = "ClockWidget"
private const val FULL_ALPHA = 255
private const val FORMAT_24_HOUR = "HH:mm"
private const val FORMAT_12_HOUR = "h:mm"
private const val SHORT_DATE_SKELETON = "EEEdMMM"
private const val LONG_DATE_SKELETON = "EEEEdMMMM"

/** Measuring in a large size is more exact, as the widths of letters get rounded in small ones. */
private const val MEASURING_TEXT_SIZE = 100f

/** The widest digits and the day of the month with two of them. */
private val WIDEST_TIMES = listOf("00:00", "23:59", "12:34")
private const val WIDEST_DAY_OF_MONTH = 28
private const val DAYS_PER_WEEK = 7
private const val MONTHS_PER_YEAR = 12
private const val TENTHS_PER_UNIT = 10f

/** The padding of a world clock on both sides together. */
private const val WORLD_SIDE_PADDING = 8f
private const val WORLD_CLOCK_REQUEST = 7310
private const val MAX_GRADIENT_SIDE = 200f

/** The same as in the drawable of the single color. */
private const val CORNER_RADIUS = 24f

/**
 * A clock for the home screen, which adapts to any size the user drags it to. See [ClockWidgetLook] for what it shows
 * at which size, and [ClockWidgetStyle] for its look. The system keeps the time of a `TextClock` up to date by itself,
 * so this needs no timer and costs no power, and it only runs again when the size, the look or the language changes.
 * A failure in here goes no further than leaving the widget as it was.
 */
class ClockWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) = updateAsync(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        updateAsync(context)

    private fun updateAsync(context: Context) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val container = (context.applicationContext as SmartSunriseApplication).container
                val settings = container.settingsRepository.settings.first()
                updateClockWidgets(context, settings.clockWidgetStyle, settings.clockWidgetNote, settings.worldClocks)
            } catch (e: IOException) {
                AppLog.e(TAG, "Could not read the look of the clock widget", e)
            } catch (e: RuntimeException) {
                AppLog.e(TAG, "Could not read the look of the clock widget", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/** Brings all clock widgets up to date, whenever their size or their look has changed. */
internal fun updateClockWidgets(context: Context, style: ClockWidgetStyle, note: String, zones: List<String>) {
    try {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, ClockWidget::class.java))
        if (ids.isEmpty()) return
        val widths = measureWidths(style, launcherLocale(context))
        val content = ClockWidgetContent(style, note, zones, widths)
        ids.forEach { id ->
            manager.updateAppWidget(id, viewsFor(context, manager.getAppWidgetOptions(id), content))
        }
    } catch (e: RuntimeException) {
        AppLog.e(TAG, "Could not update the clock widget", e)
    }
}

/**
 * How wide the texts get in the fonts in use, each with the widest it can show, so that the time does not change size
 * from minute to minute and no later date gets cut off. This runs here, in the app, as the launcher that shows the
 * widget has the same fonts of the system.
 */
private fun measureWidths(style: ClockWidgetStyle, locale: Locale): ClockWidgetWidths {
    val timePaint = paintFor(style.time)
    val datePaint = paintFor(style.date)
    return ClockWidgetWidths(
        time = WIDEST_TIMES.maxOf(timePaint::measureText) / MEASURING_TEXT_SIZE,
        shortDate = widestDate(datePaint, SHORT_DATE_SKELETON, locale) / MEASURING_TEXT_SIZE,
        longDate = widestDate(datePaint, LONG_DATE_SKELETON, locale) / MEASURING_TEXT_SIZE,
    )
}

private fun paintFor(text: ClockWidgetText) = Paint().apply {
    textSize = MEASURING_TEXT_SIZE
    typeface = Typeface.create(text.font.family, if (text.isBold) Typeface.BOLD else Typeface.NORMAL)
}

/**
 * The language the launcher's TextClock fills in the names of days and months with: the one of the system, which can
 * differ from the app's own language (Android 13 and later). The date pattern must come from the same language, or a
 * German pattern gets English names ("Wed, 16. Dec"). With an own app language, even Resources.getSystem() in this
 * process reports that one, so only the LocaleManager knows the language of the system.
 */
private fun launcherLocale(context: Context): Locale {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val systemLocales = context.getSystemService(LocaleManager::class.java)?.systemLocales
        if (systemLocales != null && !systemLocales.isEmpty) return systemLocales[0]
    }
    return Locale.getDefault()
}

/** The longest name of a weekday and of a month need not fall on the same day, so this tries all of them. */
private fun widestDate(paint: Paint, skeleton: String, locale: Locale): Float {
    val format = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
    val calendar = Calendar.getInstance()
    return (0 until MONTHS_PER_YEAR).maxOf { month ->
        (0 until DAYS_PER_WEEK).maxOf { day ->
            calendar.set(calendar.get(Calendar.YEAR), month, WIDEST_DAY_OF_MONTH - day)
            paint.measureText(format.format(calendar.time))
        }
    }
}

/**
 * From Android 12 on, the launcher knows all sizes the widget can appear in, such as upright and sideways, and picks
 * the matching view by itself. Before that, or with a launcher that does not tell, there are only a smallest and a
 * largest size, of which the upright phone uses the smallest width with the largest height, and sideways the reverse.
 */
private fun viewsFor(context: Context, options: Bundle, content: ClockWidgetContent): RemoteViews {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val sizes = BundleCompat.getParcelableArrayList(
            options,
            AppWidgetManager.OPTION_APPWIDGET_SIZES,
            SizeF::class.java,
        )
        if (!sizes.isNullOrEmpty()) {
            return RemoteViews(sizes.associateWith { viewsForSize(context, it.width, it.height, content) })
        }
    }
    val isUpright = context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
    val width = options.getInt(
        if (isUpright) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,
    )
    val height = options.getInt(
        if (isUpright) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,
    )
    return viewsForSize(context, width.toFloat(), height.toFloat(), content)
}

/** The widget at one size of [width] x [height] dp, as [updateClockWidgets] makes it; for screenshots in tests. */
internal fun clockWidgetViews(
    context: Context,
    width: Float,
    height: Float,
    style: ClockWidgetStyle,
    note: String = "",
    zones: List<String> = emptyList(),
): RemoteViews = viewsForSize(context, width, height, ClockWidgetContent(style, note, zones, measureWidths(style, launcherLocale(context))))

/** What all sizes of the widget have in common. */
private class ClockWidgetContent(
    val style: ClockWidgetStyle,
    val note: String,
    val zones: List<String>,
    val widths: ClockWidgetWidths,
)

private fun viewsForSize(context: Context, width: Float, height: Float, content: ClockWidgetContent): RemoteViews {
    val style = content.style
    val note = content.note
    val widths = content.widths
    val position = style.notePosition
    val showsNote = note.isNotBlank() && ClockWidgetLook.hasRoomForNote(width, height, position)
    val isNoteBeside = position == ClockWidgetNotePosition.LEFT || position == ClockWidgetNotePosition.RIGHT
    // What is left for time and date, and for the world clocks after the text of the user.
    var clockWidth = if (showsNote && isNoteBeside) width - ClockWidgetLook.NOTE_SIDE_WIDTH else width
    var clockHeight = if (showsNote && !isNoteBeside) height - ClockWidgetLook.noteHeight(style.noteSize) else height
    val worldsPosition = style.worldsPosition
    val isWorldsBeside = worldsPosition == ClockWidgetNotePosition.LEFT || worldsPosition == ClockWidgetNotePosition.RIGHT
    // A place holds only one of them, which the settings make sure of, and the text of the user wins should they not.
    val showsWorlds = style.showsWorldClocks && content.zones.isNotEmpty() && worldsPosition != position &&
        ClockWidgetLook.hasRoomForNote(clockWidth, clockHeight, worldsPosition)
    val cities = if (showsWorlds) content.zones.map(::worldCityName) else emptyList()
    val worldCount = if (!showsWorlds) {
        0
    } else if (isWorldsBeside) {
        clockWidth -= ClockWidgetLook.NOTE_SIDE_WIDTH
        ((clockHeight - ClockWidgetLook.PADDING) / ClockWidgetLook.noteHeight(style.worldsSize)).toInt()
    } else {
        clockHeight -= ClockWidgetLook.noteHeight(style.worldsSize)
        worldsFittingInLine(cities, style, clockWidth - ClockWidgetLook.PADDING)
    }.coerceIn(0, cities.size)
    val look = ClockWidgetLook.forSize(clockWidth, clockHeight, widths, style.dateSize, style.timeSize)
    val layout = if (look.isSideBySide) R.layout.widget_clock_side else R.layout.widget_clock
    val views = RemoteViews(context.packageName, layout)

    if (style.hasGradient) {
        views.setImageViewBitmap(R.id.widget_clock_background, gradientPicture(context, width, height, style))
        // Fully transparent, as the view is reused and would otherwise keep the tint of a single color.
        views.setInt(R.id.widget_clock_background, "setColorFilter", Color.TRANSPARENT)
    } else {
        views.setImageViewResource(R.id.widget_clock_background, R.drawable.widget_clock_background)
        views.setInt(R.id.widget_clock_background, "setColorFilter", style.backgroundColor or (FULL_ALPHA shl 24))
    }
    views.setInt(R.id.widget_clock_background, "setImageAlpha", style.backgroundOpacityPercent * FULL_ALPHA / 100)

    // Without the 12 hour mark, which would only take room from the time.
    val isAboveDate = !look.isSideBySide && look.date != ClockWidgetDate.NONE
    views.showClock(TIME_VIEWS, style.time, FORMAT_24_HOUR, FORMAT_12_HOUR, isAboveDate)

    val density = context.resources.displayMetrics.density
    val (freeWidth, freeHeight) = look.timeFramePadding(clockWidth, clockHeight, widths, style.timeSize)
    val side = (freeWidth * density).toInt()
    // On the side the time is aligned to, it keeps to the edge, so that the free room lies all on the other side.
    val (left, right) = when (style.time.alignment) {
        ClockWidgetAlignment.START -> 0 to side * 2
        ClockWidgetAlignment.CENTER -> side to side
        ClockWidgetAlignment.END -> side * 2 to 0
    }
    val vertical = (freeHeight * density).toInt()
    views.setViewPadding(R.id.widget_clock_time_frame, left, vertical, right, vertical)

    if (look.date == ClockWidgetDate.NONE) {
        DATE_VIEWS.all.forEach { views.setViewVisibility(it, View.GONE) }
    } else {
        val skeleton = if (look.date == ClockWidgetDate.LONG) LONG_DATE_SKELETON else SHORT_DATE_SKELETON
        val pattern = DateFormat.getBestDateTimePattern(launcherLocale(context), skeleton)
        views.showClock(DATE_VIEWS, style.date, pattern, pattern, isAboveDate = false)
        DATE_VIEWS.all.forEach { views.setTextViewTextSize(it, TypedValue.COMPLEX_UNIT_DIP, look.dateSize) }
    }

    if (!look.isSideBySide) {
        val padding = (look.groupPadding(clockHeight, style.timeSize) * density).toInt()
        views.setViewPadding(R.id.widget_clock_group, 0, padding, 0, padding)
    }

    // Each place in turn, as the launcher reuses the views of a widget, on which an earlier choice would stay visible.
    NOTE_VIEWS.values.flatMap { it.all }.forEach { views.setViewVisibility(it, View.GONE) }
    if (showsNote) {
        val noteViews = NOTE_VIEWS.getValue(position)
        noteViews.all.forEach { view ->
            views.setInt(view, "setGravity", gravityOf(style.note.alignment))
            views.setTextViewTextSize(view, TypedValue.COMPLEX_UNIT_DIP, style.noteSize.toFloat())
        }
        views.setTextViewText(noteViews.main, styled(note, style.note))
        views.setTextColor(noteViews.main, style.note.visibleColor)
        views.setViewVisibility(noteViews.main, View.VISIBLE)
        if (style.note.hasOutline) {
            views.setOutlineWidth(noteViews, style.note)
            noteViews.outlines.forEach { view ->
                views.setTextViewText(view, withoutEmojis(styled(note, style.note), note))
                views.setTextColor(view, style.note.visibleOutlineColor)
                views.setViewVisibility(view, View.VISIBLE)
            }
        }
    }

    // Each place in turn as well, for the same reason.
    WORLD_CONTAINERS.values.forEach { container ->
        views.setViewVisibility(container, View.GONE)
        views.removeAllViews(container)
    }
    if (worldCount > 0) {
        val container = WORLD_CONTAINERS.getValue(worldsPosition)
        views.setViewVisibility(container, View.VISIBLE)
        // On the group, as each clock is only as wide as its text, where an alignment of its own would change nothing.
        views.setInt(container, "setGravity", gravityOf(style.worlds.alignment))
        views.setOnClickPendingIntent(container, openScreenIntent(context, ROUTE_WORLD_CLOCK, WORLD_CLOCK_REQUEST))
        for (index in 0 until worldCount) {
            views.addView(container, worldClockView(context, content.zones[index], cities[index], style))
        }
    }

    views.setOnClickPendingIntent(
        R.id.widget_clock_root,
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ),
    )
    return views
}

/** One world clock, with the time first, as the end of a line that is too long gets cut off. */
private fun worldClockView(context: Context, zone: String, city: String, style: ClockWidgetStyle): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_clock_world_item)
    val quoted = city.replace("'", "''")
    views.showClock(WORLD_ITEM_VIEWS, style.worlds, "HH:mm '$quoted'", "h:mm '$quoted'", isAboveDate = false)
    WORLD_ITEM_VIEWS.all.forEach { view ->
        views.setString(view, "setTimeZone", WorldClock.zoneOf(zone))
        views.setTextViewTextSize(view, TypedValue.COMPLEX_UNIT_DIP, style.worldsSize.toFloat())
    }
    return views
}

/** How many world clocks fit next to each other, measured with their font and names. */
private fun worldsFittingInLine(cities: List<String>, style: ClockWidgetStyle, width: Float): Int {
    val paint = paintFor(style.worlds).apply { textSize = style.worldsSize.toFloat() }
    var used = 0f
    return cities.takeWhile { city ->
        used += paint.measureText("23:59 $city") + WORLD_SIDE_PADDING
        used <= width
    }.size
}

/** The name of the city in the language of the phone, which the system knows, or else the name in the ID of the zone. */
private fun worldCityName(clock: String): String = WorldClock.customName(clock)
    ?: TimeZoneNames.getInstance(Locale.getDefault()).getExemplarLocationName(WorldClock.zoneOf(clock))
    ?: WorldClock.cityOf(clock)

/**
 * The gradient in the proportions of the widget, as stretching a single picture would distort its round corners. It is
 * small, as the launcher limits the memory of a widget and a gradient has no details that would need more.
 */
private fun gradientPicture(context: Context, width: Float, height: Float, style: ClockWidgetStyle): Bitmap {
    val density = context.resources.displayMetrics.density
    val scale = minOf(density, MAX_GRADIENT_SIDE / maxOf(width, height, 1f))
    val pictureWidth = (width * scale).toInt().coerceAtLeast(1)
    val pictureHeight = (height * scale).toInt().coerceAtLeast(1)
    val picture = createBitmap(pictureWidth, pictureHeight)
    val gradient = style.gradient
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            gradient.startX * pictureWidth,
            gradient.startY * pictureHeight,
            gradient.endX * pictureWidth,
            gradient.endY * pictureHeight,
            style.backgroundColor or (FULL_ALPHA shl 24),
            style.backgroundColor2 or (FULL_ALPHA shl 24),
            Shader.TileMode.CLAMP,
        )
    }
    val corner = CORNER_RADIUS * scale
    Canvas(picture).drawRoundRect(0f, 0f, pictureWidth.toFloat(), pictureHeight.toFloat(), corner, corner, paint)
    return picture
}

private fun gravityOf(alignment: ClockWidgetAlignment): Int = when (alignment) {
    ClockWidgetAlignment.START -> Gravity.START
    ClockWidgetAlignment.CENTER -> Gravity.CENTER_HORIZONTAL
    ClockWidgetAlignment.END -> Gravity.END
} or Gravity.CENTER_VERTICAL

/**
 * A widget cannot be told a font, as the launcher refuses that method. The format of a `TextClock` can carry formatting
 * though, which stays on the text that the clock makes of it, so font and weight travel that way.
 *
 * @param isAboveDate Whether the date stands right below, for which the text keeps to the bottom of its room.
 */
private fun RemoteViews.showClock(
    views: TextViews,
    text: ClockWidgetText,
    format24Hour: String,
    format12Hour: String,
    isAboveDate: Boolean,
) {
    val horizontal = gravityOf(text.alignment) and Gravity.HORIZONTAL_GRAVITY_MASK
    val gravity = horizontal or if (isAboveDate) Gravity.BOTTOM else Gravity.CENTER_VERTICAL
    views.all.forEach { view ->
        setCharSequence(view, "setFormat24Hour", styled(format24Hour, text))
        setCharSequence(view, "setFormat12Hour", styled(format12Hour, text))
        setInt(view, "setGravity", gravity)
    }
    setTextColor(views.main, text.visibleColor)
    setViewVisibility(views.main, View.VISIBLE)
    views.outlines.forEach { view ->
        setTextColor(view, text.visibleOutlineColor)
        setViewVisibility(view, if (text.hasOutline) View.VISIBLE else View.GONE)
    }
    if (text.hasOutline) setOutlineWidth(views, text)
}

/**
 * Moves the copies to the corners by the width of the outline. Margins of a widget can only change from Android 12 on,
 * and before that the copies keep the width of the layouts.
 */
private fun RemoteViews.setOutlineWidth(views: TextViews, text: ClockWidgetText) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val width = text.outlineWidthTenths / TENTHS_PER_UNIT
    views.outlines.forEachIndexed { index, view ->
        val x = if (index % 2 == 0) -width else width
        val y = if (index < 2) -width else width
        setViewLayoutMargin(view, RemoteViews.MARGIN_LEFT, x, TypedValue.COMPLEX_UNIT_DIP)
        setViewLayoutMargin(view, RemoteViews.MARGIN_RIGHT, -x, TypedValue.COMPLEX_UNIT_DIP)
        setViewLayoutMargin(view, RemoteViews.MARGIN_TOP, y, TypedValue.COMPLEX_UNIT_DIP)
        setViewLayoutMargin(view, RemoteViews.MARGIN_BOTTOM, -y, TypedValue.COMPLEX_UNIT_DIP)
    }
}

/** Colored symbols keep their colors in a colored text, so a copy behind the text can only make them see-through. */
private fun withoutEmojis(formatted: CharSequence, text: String): CharSequence = SpannableString(formatted).apply {
    ClockWidgetText.emojiRanges(text).forEach { range ->
        setSpan(ForegroundColorSpan(Color.TRANSPARENT), range.first, range.last + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}

private fun styled(format: String, text: ClockWidgetText): CharSequence = SpannableString(format).apply {
    setSpan(TypefaceSpan(text.font.family), 0, length, Spannable.SPAN_INCLUSIVE_INCLUSIVE)
    if (text.isBold) setSpan(StyleSpan(Typeface.BOLD), 0, length, Spannable.SPAN_INCLUSIVE_INCLUSIVE)
}
