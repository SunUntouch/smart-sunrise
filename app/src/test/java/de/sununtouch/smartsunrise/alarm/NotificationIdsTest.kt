package de.sununtouch.smartsunrise.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationIdsTest {

    @Test
    fun `every fixed notification has its own ID`() {
        assertEquals(NotificationIds.fixed.size, NotificationIds.fixed.toSet().size)
    }

    @Test
    fun `the fixed IDs stay below the ones counted up for timers`() {
        assertTrue(NotificationIds.fixed.all { it < NotificationIds.TIMER_BASE })
    }

    @Test
    fun `the fixed IDs do not reach into the missed alarms`() {
        // Alarm IDs start at 1, so no fixed ID may lie above the base of the missed alarms and below the stopwatch.
        assertTrue(
            NotificationIds.fixed.none { it in (NotificationIds.MISSED_ALARM_BASE + 1)..<NotificationIds.STOPWATCH },
        )
    }
}
