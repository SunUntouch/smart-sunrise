package de.sununtouch.smartsunrise.ui.alarm

import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseTimeline
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The values the alarm screen keeps per frame of the sunrise (smart-sunrise#15). */
class AlarmScreenTickTest {
    private val start = ZonedDateTime.of(2026, 12, 19, 6, 0, 0, 0, ZoneId.of("Europe/Berlin"))
    private val timeline = SunriseTimeline(ScreenLight(), start.toInstant(), start.plusMinutes(30).toInstant(), 100)

    @Test
    fun `the progress follows the timeline`() {
        assertEquals(0f, progressAt(timeline, start), 0f)
        assertEquals(0.5f, progressAt(timeline, start.plusMinutes(15)), 1e-6f)
        assertEquals(1f, progressAt(timeline, start.plusHours(1)), 0f)
    }

    @Test
    fun `a run without a sunrise counts as over`() {
        assertEquals(1f, progressAt(null, start), 0f)
    }

    @Test
    fun `all frames of a minute keep the same clock value`() {
        val early = start.plusMinutes(7).plusSeconds(1).plusNanos(5_000_000)
        val late = start.plusMinutes(7).plusSeconds(59).plus(Duration.ofMillis(999))
        assertEquals(clockMinute(early), clockMinute(late))
        assertEquals(start.plusMinutes(8), clockMinute(late.plusNanos(1_000_000)))
    }

    @Test
    fun `the clock and the date read the same as for the exact time`() {
        val time = start.plusMinutes(42).plusSeconds(37).plusNanos(123_000_000)
        for (locale in listOf(Locale.GERMANY, Locale.US)) {
            for (formatter in listOf(
                DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT),
                DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL),
            )) {
                assertEquals(time.format(formatter.withLocale(locale)), clockMinute(time).format(formatter.withLocale(locale)))
            }
        }
    }
}
