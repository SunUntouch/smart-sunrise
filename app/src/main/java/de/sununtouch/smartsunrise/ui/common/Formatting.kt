package de.sununtouch.smartsunrise.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.RemainingTime
import de.sununtouch.smartsunrise.domain.dayRuns
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** A time in the 12 or 24 hour format that the phone is set to. */
@Composable
fun formatTime(time: LocalTime): String {
    val is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    return time.format(DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a"))
}

/**
 * The one date format of the app (L5): the short weekday with day and month in the order of the language, such as
 * "Do., 18.12." or "Thu, 12/18", and with the year once the date is not in the current year. Every screen that names a
 * day uses this, so that a date reads the same everywhere.
 */
fun formatDayAndDate(date: LocalDate, today: LocalDate = LocalDate.now()): String {
    val locale = Locale.getDefault()
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, dateSkeleton(date, today))
    return date.format(DateTimeFormatter.ofPattern(pattern, locale))
}

/** The skeleton of [formatDayAndDate]: weekday, day and month, plus the year outside the current one. */
internal fun dateSkeleton(date: LocalDate, today: LocalDate): String =
    if (date.year == today.year) "EEEdM" else "EEEdMy"

/**
 * The time until something, spelled out as people say it (L5): "12 Min.", "7 Std. 12 Min.", "1 Tag 2 Std.", the same on
 * the overview, in the snackbar after saving and wherever else a remaining time is shown.
 */
@Composable
fun remainingText(remaining: RemainingTime): String = when {
    remaining.days > 0 -> stringResource(
        R.string.remaining_days,
        pluralStringResource(R.plurals.remaining_day_count, remaining.days, remaining.days),
        remaining.hours,
    )
    remaining.hours > 0 -> stringResource(R.string.remaining_hours, remaining.hours, remaining.minutes)
    else -> stringResource(R.string.value_minutes, remaining.minutes)
}

/** The short name of a weekday in the language of the phone. */
fun dayName(day: DayOfWeek): String = day.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.getDefault())

/** The full name of a weekday in the language of the phone. */
fun fullDayName(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())

/** All weekdays, starting with the first day of the week in the current locale. */
fun orderedWeekDays(): List<DayOfWeek> {
    val first = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    return (0L until DayOfWeek.entries.size).map(first::plus)
}

/** For example "Once", "Daily", "Mo–Fr" or "Mo, We, Fr": three or more days in a row become a range. */
@Composable
fun repeatSummary(days: Set<DayOfWeek>): String = when (days.size) {
    0 -> stringResource(R.string.alarm_repeat_once)
    DayOfWeek.entries.size -> stringResource(R.string.alarm_repeat_daily)
    else -> dayList(days)
}

/** The short names of [days], such as "Mo–Fr" or "Mo, We, Fr", also outside of a screen. */
fun dayList(days: Set<DayOfWeek>): String = dayRuns(days, orderedWeekDays()).joinToString(", ") { run ->
    if (run.size >= MIN_RANGE_DAYS) {
        "${dayName(run.first())}\u2013${dayName(run.last())}"
    } else {
        run.joinToString(", ", transform = ::dayName)
    }
}

/** From this many days in a row on, the summary names them as a range. */
private const val MIN_RANGE_DAYS = 3

/** Formats a duration in seconds as minutes and seconds. */
fun formatMinutesSeconds(totalSeconds: Int): String =
    "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
