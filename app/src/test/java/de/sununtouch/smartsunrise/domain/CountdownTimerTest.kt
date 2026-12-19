package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CountdownTimerTest {

    @Test
    fun `counts down while running and stands still while paused`() {
        val running = CountdownTimer.start(id = 1, durationMillis = 60_000, now = 1_000)
        assertEquals(50_000, running.remainingAt(11_000))

        val paused = running.pausedAt(now = 21_000)
        assertEquals(40_000, paused.remainingAt(99_000))
        assertFalse(paused.isRunning)

        assertEquals(30_000, paused.resumedAt(now = 100_000).remainingAt(110_000))
    }

    @Test
    fun `resuming a running timer changes nothing`() {
        val running = CountdownTimer.start(id = 1, durationMillis = 1_000, now = 0)

        assertEquals(running, running.resumedAt(now = 500))
    }

    @Test
    fun `ends at its time and never goes below zero`() {
        val running = CountdownTimer.start(id = 1, durationMillis = 1_000, now = 0)

        assertFalse(running.hasEndedAt(999))
        assertTrue(running.hasEndedAt(1_000))
        assertEquals(0, running.remainingAt(5_000))
    }

    @Test
    fun `a paused timer does not end`() {
        val paused = CountdownTimer.start(id = 1, durationMillis = 1_000, now = 0).pausedAt(now = 500)

        assertFalse(paused.hasEndedAt(Long.MAX_VALUE))
        assertFalse(paused.isTooLateAt(Long.MAX_VALUE))
    }

    @Test
    fun `a timer that ended long ago is too late`() {
        val running = CountdownTimer.start(id = 1, durationMillis = 1_000, now = 0)

        assertFalse(running.isTooLateAt(30 * 60_000L))
        assertTrue(running.isTooLateAt(1_000 + 30 * 60_000L + 1))
    }

    @Test
    fun `added time counts from now, also after the end`() {
        val running = CountdownTimer.start(id = 1, durationMillis = 1_000, now = 0)

        assertEquals(60_500, running.withAddedTimeAt(now = 500, millis = 60_000).remainingAt(500))
        assertEquals(30_000, running.withAddedTimeAt(now = 9_000, millis = 30_000).remainingAt(9_000))
        assertEquals(61_000, running.withAddedTimeAt(now = 500, millis = 60_000).durationMillis)

        val paused = running.pausedAt(now = 500).withAddedTimeAt(now = 700, millis = 60_000)
        assertEquals(60_500, paused.remainingAt(9_000))
    }

    @Test
    fun `the ring sets what is left, without zero and within the length`() {
        val running = CountdownTimer.start(id = 1, durationMillis = 60_000, now = 0)

        assertEquals(30_000, running.withRemainingAt(now = 5_000, millis = 30_000).remainingAt(5_000))
        assertEquals(1_000, running.withRemainingAt(now = 5_000, millis = 0).remainingAt(5_000))
        assertEquals(60_000, running.withRemainingAt(now = 5_000, millis = 99_000).remainingAt(5_000))
        assertEquals(60_000, running.withRemainingAt(now = 5_000, millis = 30_000).durationMillis)

        val paused = running.pausedAt(now = 1_000).withRemainingAt(now = 2_000, millis = 10_000)
        assertEquals(10_000, paused.remainingAt(99_000))
    }

    @Test
    fun `recent times stay unique, newest first and limited`() {
        assertEquals(listOf(5L, 1L, 2L), CountdownTimer.withRecent(listOf(1L, 5L, 2L), 5L))

        val many = (1L..30L).fold(emptyList<Long>()) { recents, millis -> CountdownTimer.withRecent(recents, millis) }
        assertEquals(12, many.size)
        assertEquals(30L, many.first())
    }

    @Test
    fun `survives as text and broken entries are skipped`() {
        val timers = listOf(
            CountdownTimer.start(id = 1, durationMillis = 2, now = 3),
            CountdownTimer(id = 4, durationMillis = 5, endsAt = null, pausedRemainingMillis = 6),
        )

        assertEquals(timers, CountdownTimer.listFromText(CountdownTimer.listToText(timers)))
        assertEquals(emptyList<CountdownTimer>(), CountdownTimer.listFromText(null))
        assertEquals(timers.take(1), CountdownTimer.listFromText("nonsense,1:2:5:0,x:y:z:0"))
    }

    @Test
    fun `formats rounded up with hours only when there are any`() {
        assertEquals("00:00", CountdownTimer.format(0))
        assertEquals("00:01", CountdownTimer.format(1))
        assertEquals("05:00", CountdownTimer.format(300_000))
        assertEquals("01:00:00", CountdownTimer.format(3_600_000))
    }
    @Test
    fun `a system alarm ends a running timer, but never one that rings`() {
        val running = CountdownTimer.start(id = 1, durationMillis = 10_000, now = 1_000)

        assertEquals(11_000L, running.fireAt(now = 1_000, isRinging = false))
        assertNull(running.fireAt(now = 20_000, isRinging = true))
        assertNull(running.pausedAt(2_000).fireAt(now = 2_000, isRinging = false))
    }

    @Test
    fun `an end that passed unnoticed rings shortly after now`() {
        val running = CountdownTimer.start(id = 1, durationMillis = 10_000, now = 1_000)

        assertEquals(20_500L, running.fireAt(now = 20_000, isRinging = false))
    }

    @Test
    fun `a message from another app becomes the label, and no message leaves a plain timer`() {
        assertEquals("Pizza", CountdownTimer.start(id = 1, durationMillis = 2, now = 3, label = "  Pizza\n").label)
        assertNull(CountdownTimer.start(id = 1, durationMillis = 2, now = 3, label = null).label)
        assertNull(CountdownTimer.start(id = 1, durationMillis = 2, now = 3, label = " \t ").label)
        assertEquals(60, CountdownTimer.labelOf("x".repeat(200))?.length)
        assertEquals("Tee ziehen", CountdownTimer.labelOf("Tee\n\n  ziehen"))
    }

    @Test
    fun `a label survives as text with commas, colons, plus signs and umlauts`() {
        val timers = listOf(
            CountdownTimer.start(id = 1, durationMillis = 2, now = 3, label = "Pizza, Brot: 50% + Käse"),
            CountdownTimer.start(id = 4, durationMillis = 5, now = 6),
        )

        assertEquals(timers, CountdownTimer.listFromText(CountdownTimer.listToText(timers)))
        // Saved before labels existed, the timer is still read, without one.
        assertEquals(listOf(CountdownTimer(7, 8, 9)), CountdownTimer.listFromText("7:8:9:0"))
        // A broken label costs only the label.
        assertEquals(listOf(CountdownTimer(7, 8, 9)), CountdownTimer.listFromText("7:8:9:0:%zz"))
    }

    @Test
    fun `changes keep the label`() {
        val timer = CountdownTimer.start(id = 1, durationMillis = 60_000, now = 0, label = "Pizza")

        assertEquals("Pizza", timer.pausedAt(10_000).resumedAt(20_000).withAddedTimeAt(30_000, 60_000).label)
    }
}
