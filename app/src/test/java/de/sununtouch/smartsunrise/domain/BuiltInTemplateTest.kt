package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class BuiltInTemplateTest {
    private val time = LocalTime.of(6, 30)

    @Test
    fun `every template makes a switched on alarm at the given time`() {
        BuiltInTemplate.entries.forEach { template ->
            val alarm = template.alarm(time)
            assertEquals(time, alarm.time)
            assertTrue(alarm.enabled)
            assertEquals(0L, alarm.id)
        }
    }

    @Test
    fun `the normal alarm has no light of any kind`() {
        val alarm = BuiltInTemplate.NORMAL.alarm(time)

        assertFalse(alarm.screenLight.enabled)
        assertFalse(alarm.ledLight.enabled)
        assertFalse(alarm.leadSound.enabled)
    }

    @Test
    fun `the gentle sunrise is the default of a new alarm`() {
        assertEquals(Alarm(time = time, enabled = true), BuiltInTemplate.GENTLE_SUNRISE.alarm(time))
    }

    @Test
    fun `the hard one needs a task, rings longer and snoozes once`() {
        val alarm = BuiltInTemplate.HARD_TO_WAKE.alarm(time)

        assertTrue(alarm.dismissTask.isEnabled)
        assertTrue(alarm.ringing.ringMinutes > RingBehavior().ringMinutes)
        assertTrue(alarm.sound.volumePercent > AlarmSound().volumePercent)
        assertEquals(1, alarm.snoozeLimit)
    }

    @Test
    fun `a template is found by its name and an unknown one is not`() {
        assertEquals(BuiltInTemplate.NORMAL, BuiltInTemplate.of("NORMAL"))
        assertNull(BuiltInTemplate.of("gone"))
        assertNull(BuiltInTemplate.of(null))
    }
}
