package de.sununtouch.smartsunrise.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Throttling of the pokes and bundling of the changes, on a fake clock: `sleep` moves the clock on, and [arrivals] lets
 * requests arrive at given times while the drain waits or runs.
 */
class CoalescerTest {
    private var now = 0L

    /** Requests that arrive once the clock reaches their time. */
    private val arrivals = sortedMapOf<Long, Int>()

    private lateinit var coalescer: Coalescer

    private fun make(leadMs: Long, minGapMs: Long) {
        coalescer = Coalescer(leadMs, minGapMs, clock = { now }, sleep = { advanceTo(now + it) })
    }

    /** Moves the clock to [time], letting the requests due on the way arrive. */
    private fun advanceTo(time: Long) {
        while (arrivals.isNotEmpty() && arrivals.firstKey() <= time) {
            val at = arrivals.firstKey()
            now = at
            repeat(arrivals.remove(at)!!) { coalescer.request() }
        }
        now = time
    }

    /** Runs a drain where each round takes [roundMs] and returns the start times of the rounds. */
    private fun drain(roundMs: Long = 100): List<Long> {
        val starts = mutableListOf<Long>()
        assertTrue(coalescer.tryStartDrain())
        coalescer.drain {
            starts += now
            advanceTo(now + roundMs)
        }
        return starts
    }

    @Test
    fun `a poke fetches at once`() {
        make(leadMs = 0, minGapMs = 5_000)
        assertEquals(listOf(0L), drain())
    }

    @Test
    fun `pokes within 5 s give one more fetch after the gap, none is lost`() {
        make(leadMs = 0, minGapMs = 5_000)
        arrivals[1_000] = 1
        arrivals[2_000] = 3
        arrivals[4_000] = 1
        // The fetch takes 4.5 s, so the pokes arrive while it runs.
        assertEquals(listOf(0L, 5_000L), drain(roundMs = 4_500))
    }

    @Test
    fun `a poke after the gap fetches without waiting`() {
        make(leadMs = 0, minGapMs = 5_000)
        assertEquals(listOf(0L), drain())
        now = 7_000
        assertEquals(listOf(7_000L), drain())
    }

    @Test
    fun `fetches never start closer than 5 s`() {
        make(leadMs = 0, minGapMs = 5_000)
        assertEquals(listOf(0L), drain())
        now = 1_000
        assertEquals(listOf(5_000L), drain())
    }

    @Test
    fun `a clock that went back does not hold the next fetch for longer than the gap`() {
        make(leadMs = 0, minGapMs = 5_000)
        now = 10 * 3_600_000L
        assertEquals(listOf(10 * 3_600_000L), drain())
        now = 7 * 3_600_000L
        assertEquals(listOf(7 * 3_600_000L + 5_000L), drain())
    }

    @Test
    fun `changes within 5 s are reported once, 5 s after the first`() {
        make(leadMs = 5_000, minGapMs = 0)
        arrivals[1_000] = 1
        arrivals[3_000] = 2
        arrivals[4_900] = 1
        assertEquals(listOf(5_000L), drain())
    }

    @Test
    fun `a change during the report gives one more report`() {
        make(leadMs = 5_000, minGapMs = 0)
        arrivals[5_050] = 2
        assertEquals(listOf(5_000L, 10_100L), drain())
    }

    @Test
    fun `a request during a drain is taken by it, after the drain the caller starts one`() {
        make(leadMs = 0, minGapMs = 0)
        assertTrue(coalescer.tryStartDrain())
        assertTrue("drain active: it takes the request", coalescer.request())
        assertFalse("second job start while a drain runs", coalescer.tryStartDrain())
        var rounds = 0
        coalescer.drain { rounds++ }
        assertEquals(1, rounds)
        assertFalse("no drain any more: the caller schedules the job", coalescer.request())
    }

    @Test
    fun `a job that outlived its process still runs once`() {
        make(leadMs = 0, minGapMs = 5_000)
        // No request() in this process: the job was scheduled by a process that is gone.
        assertEquals(listOf(0L), drain())
    }

    @Test
    fun `a failing round does not stop the drain`() {
        val log = LogCapture()
        make(leadMs = 0, minGapMs = 0)
        assertTrue(coalescer.tryStartDrain())
        var rounds = 0
        coalescer.drain {
            rounds++
            if (rounds == 1) {
                coalescer.request()
                throw IllegalStateException("boom")
            }
        }
        assertEquals(2, rounds)
        assertTrue(coalescer.tryStartDrain())
        assertTrue(log.lines.single().contains("IllegalStateException"))
        log.uninstall()
    }
}
