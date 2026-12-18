package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalTime

class NextAlarmTest {

    private fun alarm(id: Long, enabled: Boolean, wakeAt: Long?) = Alarm(
        id = id,
        time = LocalTime.of(7, 0),
        enabled = enabled,
        plannedWakeAt = wakeAt?.let(Instant::ofEpochSecond),
    )

    @Test
    fun `the earliest planned alarm is the next one`() {
        val alarms = listOf(alarm(1, true, 300), alarm(2, true, 100), alarm(3, true, 200))

        assertEquals(2L, alarms.nextAlarm()?.id)
    }

    @Test
    fun `a switched off alarm does not count, however early it was planned`() {
        val alarms = listOf(alarm(1, false, 100), alarm(2, true, 200))

        assertEquals(2L, alarms.nextAlarm()?.id)
    }

    @Test
    fun `without a planned alarm there is no next one`() {
        assertNull(listOf(alarm(1, true, null), alarm(2, false, 100)).nextAlarm())
        assertNull(emptyList<Alarm>().nextAlarm())
    }
}
