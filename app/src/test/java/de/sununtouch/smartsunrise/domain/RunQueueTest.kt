package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class RunQueueTest {

    private val base = Instant.parse("2026-06-01T05:00:00Z")

    private fun run(id: Long, wakeInMinutes: Long) =
        ScheduledRun(id, ScheduledWake(wakeAt = base.plusSeconds(wakeInMinutes * 60)))

    @Test
    fun `another alarm replaces a ringing run once it has to ring itself`() {
        val queue = RunQueue()
        queue.offer(run(1, 0), keepCurrent = false)
        val other = run(2, 10)

        assertFalse(queue.replacesRinging(other, base.plusSeconds(9 * 60)))
        assertTrue(queue.replacesRinging(other, base.plusSeconds(10 * 60)))
    }

    @Test
    fun `only the system alarm of the current run at its wake-up time is its wake call`() {
        val queue = RunQueue()
        queue.offer(run(1, 10), keepCurrent = false)
        queue.offer(run(2, 20), keepCurrent = false)
        val wakeAt = base.plusSeconds(10 * 60)

        assertFalse("the light starts", queue.isWakeCall(run(1, 10), base))
        assertTrue(queue.isWakeCall(run(1, 10), wakeAt))
        assertTrue("moved to an earlier time", queue.isWakeCall(run(1, 5), base.plusSeconds(5 * 60)))
        assertFalse("another alarm", queue.isWakeCall(run(2, 10), wakeAt))
    }

    @Test
    fun `the system alarm of a snooze is no wake call`() {
        val queue = RunQueue()
        queue.offer(run(1, 0), keepCurrent = false)
        queue.snoozeCurrent()

        assertFalse(queue.isWakeCall(run(1, 0), base))
    }

    @Test
    fun `the backstop of the ringing run does not replace it`() {
        val queue = RunQueue()
        queue.offer(run(1, 0), keepCurrent = false)

        assertFalse(queue.replacesRinging(run(1, 0), base.plusSeconds(60)))
    }

    @Test
    fun `after a takeover the alarm due first runs next`() {
        val queue = RunQueue()
        queue.offer(run(1, 0), keepCurrent = false)
        queue.offer(run(3, 30), keepCurrent = true)
        queue.offer(run(2, 10), keepCurrent = true)

        queue.removeCurrent()

        assertEquals(2L, queue.current?.alarmId)
    }

    @Test
    fun `a new wake-up time keeps the run current but lets earlier alarms go first`() {
        val queue = RunQueue()
        queue.offer(run(1, 0), keepCurrent = false)

        queue.updateCurrentWake(ScheduledWake(wakeAt = base.plusSeconds(20 * 60)))

        assertEquals(1L, queue.current?.alarmId)
        assertTrue(queue.offer(run(2, 10), keepCurrent = false))
        assertEquals(2L, queue.current?.alarmId)
    }

    @Test
    fun `first run becomes current`() {
        val queue = RunQueue()

        assertTrue(queue.offer(run(1, 10), keepCurrent = false))
        assertEquals(1L, queue.current?.alarmId)
    }

    @Test
    fun `later run waits behind the current one`() {
        val queue = RunQueue()
        queue.offer(run(1, 10), keepCurrent = false)

        assertFalse(queue.offer(run(2, 20), keepCurrent = false))
        assertEquals(1L, queue.current?.alarmId)
    }

    @Test
    fun `earlier run takes over from a run in its light phase`() {
        val queue = RunQueue()
        queue.offer(run(1, 60), keepCurrent = false)

        assertTrue(queue.offer(run(2, 30), keepCurrent = false))
        assertEquals(2L, queue.current?.alarmId)
    }

    @Test
    fun `earlier run does not interrupt a ringing run`() {
        val queue = RunQueue()
        queue.offer(run(1, 60), keepCurrent = false)

        assertFalse(queue.offer(run(2, 30), keepCurrent = true))
        assertEquals(1L, queue.current?.alarmId)
    }

    @Test
    fun `backstop of an active run is ignored`() {
        val queue = RunQueue()
        queue.offer(run(1, 10), keepCurrent = false)

        assertFalse(queue.offer(run(1, 10), keepCurrent = false))
        assertEquals(1L, queue.current?.alarmId)
        assertNull(queue.removeCurrent())
    }

    /** Legacy bug: the second of two overlapping alarms did not fire. */
    @Test
    fun `waiting runs follow in order of their wake-up time`() {
        val queue = RunQueue()
        queue.offer(run(1, 10), keepCurrent = true)
        queue.offer(run(3, 30), keepCurrent = true)
        queue.offer(run(2, 20), keepCurrent = true)

        assertEquals(2L, queue.removeCurrent()?.alarmId)
        assertEquals(3L, queue.removeCurrent()?.alarmId)
        assertNull(queue.removeCurrent())
    }

    @Test
    fun `a run snoozes in the service only while no other run waits`() {
        val queue = RunQueue()
        queue.offer(run(1, 0), keepCurrent = false)
        queue.offer(run(2, 5), keepCurrent = true)

        assertFalse(queue.snoozeCurrent())
        assertNull(queue.snoozingAlarmId)

        queue.removeCurrent()
        assertTrue(queue.snoozeCurrent())
        assertEquals(2L, queue.snoozingAlarmId)
    }

    @Test
    fun `an alarm due during a snooze takes over and drops the snoozing run`() {
        // A at 07:00 snoozed to 07:10, then B with its light at 06:45 or its wake-up at 07:05 comes in.
        val queue = RunQueue()
        queue.offer(run(1, 0), keepCurrent = false)
        queue.snoozeCurrent()
        queue.updateCurrentWake(ScheduledWake(base.plusSeconds(10 * 60)))

        assertTrue(queue.offer(run(2, 5), keepCurrent = false))
        assertEquals(2L, queue.current?.alarmId)
        assertNull(queue.snoozingAlarmId)
        queue.removeCurrent()
        assertNull(queue.current)
    }

    @Test
    fun `an alarm due after the snooze takes over as well, as the snooze comes back by itself`() {
        val queue = RunQueue()
        queue.offer(run(1, 0), keepCurrent = false)
        queue.snoozeCurrent()
        queue.updateCurrentWake(ScheduledWake(base.plusSeconds(10 * 60)))

        assertTrue(queue.offer(run(2, 30), keepCurrent = false))
        assertEquals(2L, queue.current?.alarmId)
    }

    @Test
    fun `the snooze of a taken over alarm takes over from the next snooze`() {
        // B took over from A and snoozes past the end of A's snooze, then A's system alarm comes in.
        val queue = RunQueue()
        queue.offer(run(2, 5), keepCurrent = false)
        queue.snoozeCurrent()
        queue.updateCurrentWake(ScheduledWake(base.plusSeconds(15 * 60)))

        assertTrue(queue.offer(run(1, 10), keepCurrent = false))
        assertEquals(1L, queue.current?.alarmId)
        assertNull(queue.snoozingAlarmId)
    }

    @Test
    fun `the system alarm of the snooze is its backstop and changes nothing in the queue`() {
        val queue = RunQueue()
        queue.offer(run(1, 0), keepCurrent = false)
        queue.snoozeCurrent()
        val backstop = run(1, 10)

        assertTrue(queue.isSnoozeBackstop(backstop))
        assertFalse(queue.offer(backstop, keepCurrent = false))
        assertEquals(1L, queue.snoozingAlarmId)
        assertFalse(queue.isSnoozeBackstop(run(2, 10)))
    }

    @Test
    fun `ringing or removing ends the snooze`() {
        val queue = RunQueue()
        queue.offer(run(1, 0), keepCurrent = false)
        queue.snoozeCurrent()
        queue.endSnooze()
        assertNull(queue.snoozingAlarmId)

        queue.snoozeCurrent()
        queue.removeCurrent()
        assertNull(queue.snoozingAlarmId)
        assertFalse(queue.isSnoozeBackstop(run(1, 10)))
    }

    @Test
    fun `a redelivered run is outdated only by a later snooze still ahead`() {
        val now = base.plusSeconds(60)
        val original = run(1, 0)

        assertTrue(RunQueue.isOutdatedBySnooze(original, base.plusSeconds(10 * 60), now))
        assertFalse(RunQueue.isOutdatedBySnooze(original, null, now))
        assertFalse(RunQueue.isOutdatedBySnooze(original, base.plusSeconds(30), now))
        assertFalse(RunQueue.isOutdatedBySnooze(run(1, 10), base.plusSeconds(10 * 60), now))
    }

    @Test
    fun `a redelivered run of a repeating alarm stopped since is outdated by its next day`() {
        val original = run(1, 0)
        val nextDay = base.plusSeconds(24 * 60 * 60)

        assertTrue(RunQueue.isOutdatedByPlanning(original, enabled = true, plannedWakeAt = nextDay, now = base.plusSeconds(60)))
    }

    @Test
    fun `a redelivered run killed during its light still counts`() {
        val original = run(1, 10)

        assertFalse(RunQueue.isOutdatedByPlanning(original, enabled = true, plannedWakeAt = original.wake.wakeAt, now = base))
    }

    @Test
    fun `a redelivered run killed while ringing still counts`() {
        val original = run(1, 0)

        assertFalse(RunQueue.isOutdatedByPlanning(original, enabled = true, plannedWakeAt = original.wake.wakeAt, now = base.plusSeconds(120)))
    }

    @Test
    fun `a redelivered run still counts when the app replanned it as missed while it rang`() {
        val original = run(1, 0)
        // Opening the app at 05:02 planned the missed run for five seconds later, which is over by the kill.
        val replanned = base.plusSeconds(2 * 60 + 5)

        assertFalse(RunQueue.isOutdatedByPlanning(original, enabled = true, plannedWakeAt = replanned, now = base.plusSeconds(4 * 60)))
    }

    @Test
    fun `a redelivered run counts without a planned run or with the alarm off`() {
        val original = run(1, 0)
        val nextDay = base.plusSeconds(24 * 60 * 60)

        assertFalse(RunQueue.isOutdatedByPlanning(original, enabled = true, plannedWakeAt = null, now = base))
        assertFalse(RunQueue.isOutdatedByPlanning(original, enabled = false, plannedWakeAt = nextDay, now = base))
    }

    @Test
    fun `a snooze also outdates a redelivered run by its planning`() {
        val original = run(1, 0)
        val snoozedUntil = base.plusSeconds(10 * 60)
        val now = base.plusSeconds(60)

        assertTrue(RunQueue.isOutdatedBySnooze(original, snoozedUntil, now))
        assertTrue(RunQueue.isOutdatedByPlanning(original, enabled = true, plannedWakeAt = snoozedUntil, now = now))
        // The system alarm of the snooze itself rings.
        val snoozeRun = ScheduledRun(1, ScheduledWake(wakeAt = snoozedUntil))
        assertFalse(RunQueue.isOutdatedByPlanning(snoozeRun, enabled = true, plannedWakeAt = snoozedUntil, now = now))
    }

    @Test
    fun `a stop without an alarm applies to whatever runs`() {
        assertTrue(RunQueue.isStopFor(requestedAlarmId = null, currentAlarmId = 1))
        assertTrue(RunQueue.isStopFor(requestedAlarmId = null, currentAlarmId = null))
    }

    @Test
    fun `a stop for the running alarm applies`() {
        assertTrue(RunQueue.isStopFor(requestedAlarmId = 1, currentAlarmId = 1))
    }

    @Test
    fun `a stop for an ended alarm leaves the next run alone`() {
        // Alarm 1 has just ended, and alarm 2 is current while 1 is still being settled.
        val queue = RunQueue()
        queue.offer(run(1, 0), keepCurrent = false)
        queue.offer(run(2, 10), keepCurrent = true)
        queue.removeCurrent()

        assertFalse(RunQueue.isStopFor(requestedAlarmId = 1, currentAlarmId = queue.current?.alarmId))
        assertFalse(RunQueue.isStopFor(requestedAlarmId = 1, currentAlarmId = null))
    }
}
