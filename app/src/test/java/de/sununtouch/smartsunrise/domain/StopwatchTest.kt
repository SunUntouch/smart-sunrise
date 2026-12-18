package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StopwatchTest {

    @Test
    fun `counts while running and stands still while paused`() {
        val running = Stopwatch().started(now = 1_000)
        assertEquals(500, running.elapsedAt(1_500))

        val paused = running.paused(now = 3_000)
        assertEquals(2_000, paused.elapsedAt(9_000))
        assertFalse(paused.isRunning)

        assertEquals(2_500, paused.started(now = 10_000).elapsedAt(10_500))
    }

    @Test
    fun `starting twice keeps the first start`() {
        val running = Stopwatch().started(now = 1_000)

        assertEquals(running, running.started(now = 2_000))
    }

    @Test
    fun `a clock set back does not make the time negative`() {
        assertEquals(0, Stopwatch().started(now = 5_000).elapsedAt(1_000))
    }

    @Test
    fun `laps keep their total time`() {
        val watch = Stopwatch().started(now = 0).withLap(now = 1_000).withLap(now = 2_500)

        assertEquals(listOf(1_000L, 2_500L), watch.laps)
    }

    @Test
    fun `only a stopwatch without any time counts as reset`() {
        assertTrue(Stopwatch().isReset)
        assertFalse(Stopwatch().started(now = 0).isReset)
        assertFalse(Stopwatch(storedMillis = 1).isReset)
    }

    @Test
    fun `survives as text and broken text gives zero`() {
        val watches = listOf(
            Stopwatch(),
            Stopwatch(storedMillis = 12, runningSince = 34, laps = listOf(5, 6)),
            Stopwatch(storedMillis = 12),
        )

        for (watch in watches) assertEquals(watch, Stopwatch.fromText(watch.toText()))
        assertEquals(Stopwatch(), Stopwatch.fromText(null))
        assertEquals(Stopwatch(), Stopwatch.fromText("nonsense"))
    }

    @Test
    fun `formats with hours only when there are any`() {
        assertEquals("00:00.00", Stopwatch.format(0))
        assertEquals("01:23.45", Stopwatch.format(83_450))
        assertEquals("01:00:00.00", Stopwatch.format(3_600_000))
    }
}
