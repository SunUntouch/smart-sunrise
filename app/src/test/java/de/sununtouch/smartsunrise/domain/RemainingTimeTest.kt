package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalTime

class RemainingTimeTest {

    private val now = Instant.parse("2026-06-01T05:00:00Z")

    private fun remainingAfter(seconds: Long) = RemainingTime.between(now, now.plusSeconds(seconds))

    @Test
    fun `splits into days, hours and minutes`() {
        assertEquals(RemainingTime(1, 2, 3), remainingAfter(26 * 3600L + 3 * 60))
    }

    @Test
    fun `seconds round up to a full minute`() {
        assertEquals(RemainingTime(0, 0, 1), remainingAfter(1))
        assertEquals(RemainingTime(0, 0, 1), remainingAfter(60))
        assertEquals(RemainingTime(0, 0, 2), remainingAfter(61))
    }

    @Test
    fun `rounding up carries over into the hours`() {
        assertEquals(RemainingTime(0, 1, 0), remainingAfter(3599))
    }

    @Test
    fun `moment in the past counts as no time left`() {
        assertEquals(RemainingTime(0, 0, 0), remainingAfter(-500))
    }

    private fun alarm(enabled: Boolean, wakeAt: Instant?) =
        Alarm(time = LocalTime.of(7, 0), enabled = enabled, plannedWakeAt = wakeAt)

    @Test
    fun `next wake-up time is the earliest of the enabled alarms`() {
        val alarms = listOf(
            alarm(enabled = true, wakeAt = now.plusSeconds(200)),
            alarm(enabled = false, wakeAt = now.plusSeconds(50)),
            alarm(enabled = true, wakeAt = now.plusSeconds(100)),
        )

        assertEquals(now.plusSeconds(100), alarms.nextWakeAt())
    }

    @Test
    fun `no next wake-up time without an enabled alarm`() {
        assertNull(listOf(alarm(enabled = false, wakeAt = now)).nextWakeAt())
        assertNull(emptyList<Alarm>().nextWakeAt())
    }
}
