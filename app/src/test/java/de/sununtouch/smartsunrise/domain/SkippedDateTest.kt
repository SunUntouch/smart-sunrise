package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class SkippedDateTest {

    private val monday = LocalDate.of(2026, 11, 2)
    private val zone = ZoneId.of("Europe/Berlin")
    private val now = ZonedDateTime.of(monday.atTime(6, 0), zone)

    private fun nextDate(alarm: Alarm) = NextAlarmCalculator.next(alarm, now).wakeAt.atZone(zone).toLocalDate()

    private fun alarm(days: Set<DayOfWeek>, skipped: LocalDate?) =
        Alarm(time = LocalTime.of(7, 0), enabled = true, repeatDays = days, skippedDate = skipped)

    @Test
    fun `a skipped day moves on to the next chosen day`() {
        assertEquals(monday.plusDays(1), nextDate(alarm(DayOfWeek.entries.toSet(), skipped = monday)))
    }

    @Test
    fun `a skipped run of a single weekday waits a whole week`() {
        assertEquals(monday.plusWeeks(1), nextDate(alarm(setOf(DayOfWeek.MONDAY), skipped = monday)))
    }

    @Test
    fun `a skipped run of a single weekday is two weeks away once the alarm of today has rung`() {
        val alarm = alarm(setOf(DayOfWeek.MONDAY), skipped = monday.plusWeeks(1))

        val next = NextAlarmCalculator.next(alarm, ZonedDateTime.of(monday.atTime(8, 0), zone))

        assertEquals(monday.plusWeeks(2), next.wakeAt.atZone(zone).toLocalDate())
    }

    @Test
    fun `skipping again names the same day, not the one after it`() {
        val alarm = alarm(DayOfWeek.entries.toSet(), skipped = monday)

        assertEquals(monday, NextAlarmCalculator.nextRunDate(alarm, now))
    }

    @Test
    fun `a skipped day that has passed changes nothing`() {
        assertEquals(monday, nextDate(alarm(setOf(DayOfWeek.MONDAY), skipped = monday.minusWeeks(1))))
    }

    @Test
    fun `an alarm without a skipped day rings as usual`() {
        assertEquals(monday, nextDate(alarm(setOf(DayOfWeek.MONDAY), skipped = null)))
    }
}
