package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalTime

class HeroAlarmTest {

    private fun alarm(id: Long, wakeAt: Long?, enabled: Boolean = true) = Alarm(
        id = id,
        time = LocalTime.of(7, 0),
        enabled = enabled,
        plannedWakeAt = wakeAt?.let(Instant::ofEpochSecond),
    )

    private fun running(id: Long, kind: RunStatusKind, at: Long = 50) =
        RunningAlarm(id, "", RunStatus.of(kind, Instant.ofEpochSecond(at)), needsTask = false)

    @Test
    fun `without a run the hero names the next alarm`() {
        val hero = heroAlarm(listOf(alarm(1, 200), alarm(2, 100)), running = null)

        assertEquals(2L, hero?.alarm?.id)
        assertEquals(Instant.ofEpochSecond(100), hero?.wakeAt)
        assertFalse(hero!!.isRinging)
    }

    @Test
    fun `a ringing alarm has its banner, so the hero names the one after it`() {
        val hero = heroAlarm(listOf(alarm(1, 100), alarm(2, 200)), running(1, RunStatusKind.RINGING))

        assertEquals(2L, hero?.alarm?.id)
    }

    @Test
    fun `while the only alarm rings the hero names it as ringing instead of no alarm`() {
        // A one-time alarm that rings is no longer planned.
        val hero = heroAlarm(listOf(alarm(1, null, enabled = false)), running(1, RunStatusKind.RINGING, at = 50))

        assertEquals(1L, hero?.alarm?.id)
        assertTrue(hero!!.isRinging)
        assertEquals(Instant.ofEpochSecond(50), hero.wakeAt)
    }

    @Test
    fun `during the light or a snooze the running alarm is named with the time its run counts to`() {
        // Already planned for its next day, as a repeating alarm can be while its run is in progress.
        val alarms = listOf(alarm(1, 90_000), alarm(2, 200))
        for (kind in RunStatusKind.entries - RunStatusKind.RINGING) {
            val hero = heroAlarm(alarms, running(1, kind, at = 150))

            assertEquals(kind.name, 1L, hero?.alarm?.id)
            assertEquals(kind.name, Instant.ofEpochSecond(150), hero?.wakeAt)
            assertFalse(kind.name, hero!!.isRinging)
        }
    }

    @Test
    fun `a snoozed one-time alarm is still named, though it is no longer planned`() {
        val hero = heroAlarm(listOf(alarm(1, null, enabled = false)), running(1, RunStatusKind.SNOOZED, at = 300))

        assertEquals(1L, hero?.alarm?.id)
        assertEquals(Instant.ofEpochSecond(300), hero?.wakeAt)
    }

    @Test
    fun `an alarm planned before the end of a snooze comes first`() {
        val hero = heroAlarm(listOf(alarm(1, 90_000), alarm(2, 200)), running(1, RunStatusKind.SNOOZED, at = 600))

        assertEquals(2L, hero?.alarm?.id)
    }

    @Test
    fun `without any planned alarm and no run there is nothing to name`() {
        assertNull(heroAlarm(listOf(alarm(1, null, enabled = false)), running = null))
        assertNull(heroAlarm(emptyList(), running(1, RunStatusKind.RINGING)))
    }
}
