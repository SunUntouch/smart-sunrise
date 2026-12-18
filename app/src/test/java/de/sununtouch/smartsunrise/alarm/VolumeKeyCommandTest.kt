package de.sununtouch.smartsunrise.alarm

import de.sununtouch.smartsunrise.domain.VolumeKeyAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VolumeKeyCommandTest {

    @Test
    fun `snooze only ends the light before the alarm rings`() {
        assertEquals(
            SunriseService.ACTION_END_LIGHT,
            volumeKeyCommand(VolumeKeyAction.SNOOZE, RunPhase.LIGHT, canSnooze = false),
        )
    }

    @Test
    fun `snooze snoozes a ringing alarm`() {
        assertEquals(
            SunriseService.ACTION_SNOOZE,
            volumeKeyCommand(VolumeKeyAction.SNOOZE, RunPhase.RINGING, canSnooze = true),
        )
    }

    @Test
    fun `an alarm without snooze ignores the key while ringing`() {
        assertNull(volumeKeyCommand(VolumeKeyAction.SNOOZE, RunPhase.RINGING, canSnooze = false))
    }

    @Test
    fun `stop stops in both phases`() {
        RunPhase.entries.forEach { phase ->
            assertEquals(SunriseService.ACTION_STOP, volumeKeyCommand(VolumeKeyAction.STOP, phase, canSnooze = true))
        }
    }

    @Test
    fun `no action does nothing in both phases`() {
        RunPhase.entries.forEach { phase ->
            assertNull(volumeKeyCommand(VolumeKeyAction.NONE, phase, canSnooze = true))
        }
    }
}
