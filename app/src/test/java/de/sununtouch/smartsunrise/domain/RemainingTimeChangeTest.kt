package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class RemainingTimeChangeTest {

    private val target = Instant.parse("2026-06-02T06:30:00Z")

    private fun before(seconds: Long): Instant = target.minusSeconds(seconds)

    @Test
    fun `under a day the text changes at the next whole minute left`() {
        // 7 h 12 min shown from 7:11:01 to 7:12:00 left; it turns into 7 h 11 min with 7:11:00 left.
        assertEquals(before(7 * 3600L + 11 * 60), RemainingTimeChange.next(before(7 * 3600L + 11 * 60 + 30), target))
        assertEquals(before(7 * 3600L + 11 * 60), RemainingTimeChange.next(before(7 * 3600L + 12 * 60), target))
    }

    @Test
    fun `the text really differs at the moment returned and not before`() {
        listOf(59L, 60L, 61L, 3599L, 3600L, 86_399L, 86_400L, 86_401L, 90_000L, 200_000L).forEach { left ->
            val now = before(left)
            val change = requireNotNull(RemainingTimeChange.next(now, target))
            val shown = text(RemainingTime.between(now, target))
            assertEquals("unchanged just before, $left s left", shown, text(RemainingTime.between(change.minusSeconds(1), target)))
            assertNotEquals("changed at the moment, $left s left", shown, text(RemainingTime.between(change, target)))
        }
    }

    @Test
    fun `from one day on it changes with the hours`() {
        // With 25 h 30 min left it reads "1 day 1 h" down to 25 h 0 min left, and "1 day 0 h" from 24 h 59 min on.
        assertEquals(before(24 * 3600L + 59 * 60), RemainingTimeChange.next(before(25 * 3600L + 30 * 60), target))
        // Exactly one day left: the next minute already reads 23 h 59 min.
        assertEquals(before(23 * 3600L + 59 * 60), RemainingTimeChange.next(before(24 * 3600L), target))
    }

    @Test
    fun `nothing is left to change once the target has come`() {
        assertNull(RemainingTimeChange.next(target, target))
        assertNull(RemainingTimeChange.next(target.plusSeconds(5), target))
    }

    /** What the widget shows: days and hours from one day on, else hours and minutes. */
    private fun text(time: RemainingTime) = if (time.days > 0) "${time.days}d ${time.hours}h" else "${time.hours}h ${time.minutes}m"
}
