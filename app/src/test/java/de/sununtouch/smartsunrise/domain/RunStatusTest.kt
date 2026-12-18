package de.sununtouch.smartsunrise.domain

import de.sununtouch.smartsunrise.domain.RunButton.END_LIGHT
import de.sununtouch.smartsunrise.domain.RunButton.SNOOZE
import de.sununtouch.smartsunrise.domain.RunButton.STOP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class RunStatusTest {

    private val wakeAt = Instant.parse("2026-12-03T06:00:00Z")

    private fun of(kind: RunStatusKind, canSnooze: Boolean = false) = RunStatus.of(kind, wakeAt, canSnooze)

    @Test
    fun `every status can be stopped and counts from the wake-up time`() {
        for (kind in RunStatusKind.entries) {
            assertEquals(STOP, of(kind).buttons.first())
            assertEquals(wakeAt, of(kind).countsTo)
        }
    }

    @Test
    fun `a countdown keeps where it began`() {
        val start = wakeAt.minusSeconds(600)

        assertEquals(start, RunStatus.of(RunStatusKind.LIGHT, wakeAt, countsFrom = start).countsFrom)
        assertEquals(wakeAt, of(RunStatusKind.LIGHT).countsFrom)
    }

    @Test
    fun `only a ringing alarm counts up`() {
        for (kind in RunStatusKind.entries - RunStatusKind.RINGING) assertTrue(of(kind).countsDown)
        assertFalse(of(RunStatusKind.RINGING).countsDown)
    }

    @Test
    fun `the light can be ended while it is on`() {
        assertEquals(listOf(STOP, END_LIGHT), of(RunStatusKind.LIGHT).buttons)
        assertEquals(listOf(STOP, END_LIGHT), of(RunStatusKind.SNOOZED_WITH_LIGHT).buttons)
        assertEquals(listOf(STOP), of(RunStatusKind.WAITING).buttons)
        assertEquals(listOf(STOP), of(RunStatusKind.LIGHT_ENDED).buttons)
    }

    @Test
    fun `snoozing is offered only while ringing and only if the alarm allows it`() {
        assertEquals(listOf(STOP, SNOOZE), of(RunStatusKind.RINGING, canSnooze = true).buttons)
        assertEquals(listOf(STOP), of(RunStatusKind.RINGING).buttons)
        assertEquals(listOf(STOP, END_LIGHT), of(RunStatusKind.LIGHT, canSnooze = true).buttons)
    }

    @Test
    fun `a snooze in the dark offers only Stop`() {
        assertEquals(listOf(STOP), of(RunStatusKind.SNOOZED).buttons)
        assertEquals(listOf(STOP), of(RunStatusKind.SNOOZED, canSnooze = true).buttons)
    }

    @Test
    fun `a snooze always shows its notification, everything else only when chosen`() {
        assertTrue(of(RunStatusKind.SNOOZED).showsVisibly(isChosen = false))
        assertTrue(of(RunStatusKind.SNOOZED_WITH_LIGHT).showsVisibly(isChosen = false))
        for (kind in RunStatusKind.entries - RunStatusKind.SNOOZED - RunStatusKind.SNOOZED_WITH_LIGHT) {
            assertFalse(of(kind).showsVisibly(isChosen = false))
            assertTrue(of(kind).showsVisibly(isChosen = true))
        }
    }

    @Test
    fun `only the two snoozes count as snoozed`() {
        val snoozed = RunStatusKind.entries.filter { of(it).isSnoozed }

        assertEquals(listOf(RunStatusKind.SNOOZED_WITH_LIGHT, RunStatusKind.SNOOZED), snoozed)
    }
}
