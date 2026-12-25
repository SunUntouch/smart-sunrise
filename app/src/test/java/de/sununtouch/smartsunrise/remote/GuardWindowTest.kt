package de.sununtouch.smartsunrise.remote

import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.GuardWindow
import de.sununtouch.smartsunrise.domain.ScreenLight
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Table test of [GuardWindow]: which remote changes need a tap on the phone. */
class GuardWindowTest {

    private class Case(
        val name: String,
        val before: Alarm?,
        val after: Alarm?,
        val now: ZonedDateTime,
        val guardHours: Int,
        val needsApproval: Boolean,
    )

    private val berlin = ZoneId.of("Europe/Berlin")
    private val weekdays = setOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
    )

    /** Monday 1 June 2026. */
    private fun june(hour: Int, minute: Int = 0, day: Int = 1) = ZonedDateTime.of(2026, 6, day, hour, minute, 0, 0, berlin)

    private fun alarm(hour: Int = 7, minute: Int = 0, days: Set<DayOfWeek> = weekdays, enabled: Boolean = true) = Alarm(
        id = 1,
        time = LocalTime.of(hour, minute),
        repeatDays = days,
        enabled = enabled,
        screenLight = ScreenLight(enabled = false),
    )

    /** The weekday alarm with 20 minutes of light, its run of Monday 07:00 stopped during the light. */
    private fun stopped() = alarm().copy(screenLight = ScreenLight(leadMinutes = 20), plannedWakeAt = june(7, day = 2).toInstant())

    private val cases = listOf(
        Case("off, run in 1 h", alarm(), alarm().copy(enabled = false), june(6), 12, true),
        Case("off, guard off", alarm(), alarm().copy(enabled = false), june(6), 0, false),
        Case("off, next run in 23 h", alarm(), alarm().copy(enabled = false), june(8), 12, false),
        Case("off, next run in 23 h, 24 h window", alarm(), alarm().copy(enabled = false), june(8), 24, true),
        Case("deleted", alarm(), null, june(6), 12, true),
        Case("switched on", alarm(enabled = false), alarm(), june(6), 12, false),
        Case("created", null, alarm(), june(6), 12, false),
        Case("later time", alarm(), alarm(hour = 8), june(6), 12, true),
        Case("earlier time", alarm(), alarm(hour = 6, minute = 30), june(6), 12, false),
        Case("exactly 2 h earlier", alarm(hour = 7), alarm(hour = 5), june(22, day = 1), 12, false),
        Case("more than 2 h earlier", alarm(hour = 7), alarm(hour = 4, minute = 59), june(22, day = 1), 12, true),
        Case("the evening before", alarm(hour = 7), alarm(hour = 22, minute = 5), june(22, day = 1), 12, true),
        Case("the evening before, guard off", alarm(hour = 7), alarm(hour = 22, minute = 5), june(22, day = 1), 0, false),
        Case("the evening before, run outside the window", alarm(hour = 7), alarm(hour = 22, minute = 5), june(22, day = 1), 8, false),
        // Monday 08:00, next run Wednesday or Tuesday 07:00: the added day keeps the run of before.
        Case(
            "a day added",
            alarm(days = weekdays - DayOfWeek.TUESDAY),
            alarm(),
            june(8, day = 1),
            24,
            false,
        ),
        Case("one-time, the evening before", alarm(days = emptySet()), alarm(hour = 22, minute = 5, days = emptySet()), june(22), 12, true),
        Case("today's day removed", alarm(), alarm(days = weekdays - DayOfWeek.MONDAY), june(6), 12, true),
        Case("other day removed", alarm(), alarm(days = weekdays - DayOfWeek.FRIDAY), june(6), 12, false),
        Case("skipped", alarm(), alarm().copy(skippedDate = LocalDate.of(2026, 6, 1)), june(6), 12, true),
        Case(
            "already skipped, next run in 25 h, switched off",
            alarm().copy(skippedDate = LocalDate.of(2026, 6, 1)),
            alarm().copy(skippedDate = LocalDate.of(2026, 6, 1), enabled = false),
            june(6),
            24,
            false,
        ),
        Case(
            "skip taken back",
            alarm().copy(skippedDate = LocalDate.of(2026, 6, 1)),
            alarm(),
            june(6),
            12,
            false,
        ),
        Case(
            "snoozing, moved later",
            alarm(hour = 5, minute = 50).copy(snoozedUntil = june(6, 5).toInstant()),
            alarm(hour = 7),
            june(6),
            2,
            true,
        ),
        Case(
            "snoozing, ends in the snooze moment",
            alarm(hour = 5, minute = 50).copy(snoozedUntil = june(6, 5).toInstant()),
            alarm(hour = 5, minute = 50).copy(snoozedUntil = june(6, 5).toInstant()),
            june(6),
            2,
            false,
        ),
        Case(
            "planned run within the window, switched off",
            alarm().copy(plannedWakeAt = june(7).toInstant()),
            alarm(enabled = false).copy(plannedWakeAt = june(7).toInstant()),
            june(6),
            12,
            true,
        ),
        // Stopped at 06:50 for 07:00: the next run is planned for Tuesday 07:00, a day away, not for 07:00 of today.
        Case(
            "stopped during the light, switched off",
            stopped(),
            stopped().copy(enabled = false),
            june(6, 55),
            12,
            false,
        ),
        // The change is planned from now, so the stored run of the alarm before it does not count for the alarm after it.
        Case(
            "earlier time, stored run of the change ignored",
            alarm().copy(plannedWakeAt = june(7).toInstant()),
            alarm(hour = 6, minute = 30).copy(plannedWakeAt = june(7).toInstant()),
            june(6),
            12,
            false,
        ),
        Case("exactly at the edge", alarm(hour = 18), alarm(hour = 18, enabled = false), june(6), 12, true),
        Case("one minute past the edge", alarm(hour = 18, minute = 1), alarm(hour = 18, minute = 1, enabled = false), june(6), 12, false),
        Case("no next run", alarm(days = emptySet(), enabled = false), null, june(6), 12, false),
        Case("invalid window counts as the default", alarm(hour = 17), null, june(6), 1, true),
        // Night of 29 March 2026 loses an hour: 20:00 CET to 07:00 CEST is 10 real hours, 11 on the clock.
        Case(
            "spring forward, real hours count",
            alarm(days = setOf(DayOfWeek.SUNDAY)),
            null,
            ZonedDateTime.of(2026, 3, 28, 20, 0, 0, 0, berlin),
            10,
            true,
        ),
        // Night of 25 October 2026 gains an hour: 20:00 CEST to 07:00 CET is 12 real hours, 11 on the clock.
        Case(
            "fall back, real hours count, outside",
            alarm(days = setOf(DayOfWeek.SUNDAY)),
            null,
            ZonedDateTime.of(2026, 10, 24, 20, 0, 0, 0, berlin),
            11,
            false,
        ),
        Case(
            "fall back, real hours count, edge",
            alarm(days = setOf(DayOfWeek.SUNDAY)),
            null,
            ZonedDateTime.of(2026, 10, 24, 20, 0, 0, 0, berlin),
            12,
            true,
        ),
    )

    @Test
    fun decidesEveryCaseOfTheTable() {
        cases.forEach { case ->
            assertEquals(case.name, case.needsApproval, GuardWindow.needsApproval(case.before, case.after, case.now, case.guardHours))
        }
    }

    @Test
    fun skippingAfterARunStoppedDuringItsLightIsWeakening() {
        // Stopped at 06:50 for 07:00 and planned for Tuesday: skipping moves the next run from Tuesday to Wednesday.
        val stopped = stopped()
        val skipped = stopped.copy(skippedDate = LocalDate.of(2026, 6, 2))

        assertEquals(true, GuardWindow.isWeakening(stopped, skipped, june(6, 55)))
        assertEquals(false, GuardWindow.isWeakening(stopped, stopped.copy(name = "Renamed"), june(6, 55)))
        // alarm.enable on an alarm that is on keeps the planned run.
        assertEquals(false, GuardWindow.isWeakening(stopped, stopped.copy(enabled = true, skippedDate = null), june(6, 55)))
    }

    @Test
    fun aStoredRunFromBeforeAChangeOfTheTimeZoneCountsFromNow() {
        // Planned for 07:00 in Berlin, the phone in Tokyo since, not replanned: 07:00 there is 2 hours away.
        val tokyo = ZoneId.of("Asia/Tokyo")
        val stale = alarm().copy(screenLight = ScreenLight(leadMinutes = 20), plannedWakeAt = june(7).toInstant())
        val now = ZonedDateTime.of(2026, 6, 1, 5, 0, 0, 0, tokyo)

        assertEquals(ZonedDateTime.of(2026, 6, 1, 7, 0, 0, 0, tokyo).toInstant(), GuardWindow.nextRun(stale, now))
        assertEquals(true, GuardWindow.needsApproval(stale, stale.copy(enabled = false), now, 12))
    }

    @Test
    fun sanitizeKeepsOffAndTheRangeOnly() {
        assertEquals(0, GuardWindow.sanitize(0))
        assertEquals(2, GuardWindow.sanitize(2))
        assertEquals(24, GuardWindow.sanitize(24))
        assertEquals(12, GuardWindow.sanitize(1))
        assertEquals(12, GuardWindow.sanitize(25))
        assertEquals(12, GuardWindow.sanitize(-3))
    }
}
