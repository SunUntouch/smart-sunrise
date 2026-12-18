package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalTime

class UpcomingAlarmsTest {

    private val now = Instant.parse("2026-11-02T06:00:00Z")

    private fun alarm(id: Long, minutesAhead: Long, enabled: Boolean = true, snoozed: Boolean = false): Alarm {
        val wakeAt = now.plus(Duration.ofMinutes(minutesAhead))
        return Alarm(
            id = id,
            time = LocalTime.of(7, 0),
            enabled = enabled,
            plannedWakeAt = wakeAt,
            snoozedUntil = wakeAt.takeIf { snoozed },
        )
    }

    private fun at(alarms: List<Alarm>, reminders: Boolean = true, lockScreen: Boolean = true) =
        UpcomingAlarms.at(now, alarms, reminders, lockScreen)

    @Test
    fun `a reminder starts one hour before`() {
        val upcoming = at(listOf(alarm(1, 60), alarm(2, 61)))

        assertEquals(listOf(1L), upcoming.reminders.map { it.id })
    }

    @Test
    fun `the lock screen covers twelve hours in order of time`() {
        val upcoming = at(listOf(alarm(1, 720), alarm(2, 30), alarm(3, 721)))

        assertEquals(listOf(2L, 1L), upcoming.lockScreen.map { it.id })
    }

    @Test
    fun `the running alarm is no coming one, and the next moves up`() {
        val upcoming = UpcomingAlarms.at(now, listOf(alarm(1, 10), alarm(2, 40)), true, true, runningAlarmId = 1)

        assertEquals(listOf(2L), upcoming.reminders.map { it.id })
        assertEquals(listOf(2L), upcoming.lockScreen.map { it.id })
        assertEquals(now.plus(Duration.ofMinutes(40)), upcoming.nextChangeAt)
    }

    @Test
    fun `switched off and passed alarms do not count`() {
        val upcoming = at(listOf(alarm(1, 30, enabled = false), alarm(2, -5)))

        assertTrue(upcoming.reminders.isEmpty())
        assertTrue(upcoming.lockScreen.isEmpty())
        assertNull(upcoming.nextChangeAt)
    }

    @Test
    fun `a snoozed alarm gets no reminder but stays on the lock screen`() {
        val upcoming = at(listOf(alarm(1, 5, snoozed = true)))

        assertTrue(upcoming.reminders.isEmpty())
        assertEquals(listOf(1L), upcoming.lockScreen.map { it.id })
    }

    @Test
    fun `settings that are off show nothing and need no later check`() {
        val upcoming = at(listOf(alarm(1, 30)), reminders = false, lockScreen = false)

        assertTrue(upcoming.reminders.isEmpty())
        assertTrue(upcoming.lockScreen.isEmpty())
        assertNull(upcoming.nextChangeAt)
    }

    @Test
    fun `the next check is the earliest coming change`() {
        val upcoming = at(listOf(alarm(1, 90)), lockScreen = false)

        assertEquals(now.plus(Duration.ofMinutes(30)), upcoming.nextChangeAt)
    }

    @Test
    fun `an alarm within its window is checked again when it rings`() {
        val upcoming = at(listOf(alarm(1, 10)))

        assertEquals(now.plus(Duration.ofMinutes(10)), upcoming.nextChangeAt)
    }
}
