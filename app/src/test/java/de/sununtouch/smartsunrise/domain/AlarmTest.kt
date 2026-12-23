package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class AlarmTest {

    @Test
    fun `a new alarm starts switched on with the extended sun, and the simple one is a tap away`() {
        val alarm = Alarm.startingAt(LocalTime.of(7, 0))

        assertTrue(alarm.enabled)
        val light = ScreenLight(
            effect = SunriseEffect.RISING_SUN_EXTENDED,
            extendedEffects = ExtendedEffects(lastSimpleEffect = SunriseEffect.RISING_SUN),
        )
        assertEquals(Alarm(time = alarm.time, enabled = true, screenLight = light), alarm)
    }

    @Test
    fun `the defaults that old backups and rows are read with stay those of the simple sun`() {
        assertEquals(SunriseEffect.RISING_SUN, Alarm(time = LocalTime.of(7, 0)).screenLight.effect)
    }

    @Test
    fun `an alarm from a template keeps everything apart from the time and starts switched on`() {
        val template = Alarm(id = 4, name = "Work", time = LocalTime.of(6, 30), snoozeMinutes = 5, lock = AlarmLock.FULL)

        val alarm = template.fromTemplate(LocalTime.of(7, 15))

        assertEquals(Alarm(name = "Work", time = LocalTime.of(7, 15), snoozeMinutes = 5, enabled = true), alarm)
    }

    @Test
    fun `a duplicate keeps the settings, starts switched off and leaves the runs of the original behind`() {
        val original = Alarm(
            id = 7,
            name = "Work",
            time = LocalTime.of(6, 30),
            enabled = true,
            snoozeMinutes = 5,
            snoozedUntil = Instant.EPOCH,
            plannedWakeAt = Instant.EPOCH,
            unansweredRuns = 2,
            lastRotationEffect = SunriseEffect.GRADIENT,
            lastRotationDay = LocalDate.of(2026, 11, 1),
            skippedDate = LocalDate.of(2026, 11, 3),
            snoozeCount = 1,
        )

        val copy = original.duplicate("Work (copy)")

        assertEquals(Alarm(name = "Work (copy)", time = LocalTime.of(6, 30), snoozeMinutes = 5), copy)
    }

    @Test
    fun `new alarm uses the documented defaults`() {
        val alarm = Alarm(time = LocalTime.of(7, 0))

        assertFalse(alarm.enabled)
        assertEquals(10, alarm.snoozeMinutes)
        assertEquals(null, alarm.sound.uri)
        assertEquals(50, alarm.sound.volumePercent)
        assertTrue(alarm.screenLight.enabled)
        assertEquals(30, alarm.screenLight.leadMinutes)
        assertFalse(alarm.ledLight.enabled)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `volume above 100 percent is rejected`() {
        AlarmSound(volumePercent = 101)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero screen brightness is rejected`() {
        ScreenLight(brightnessPercent = 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative snooze is rejected`() {
        Alarm(time = LocalTime.of(7, 0), snoozeMinutes = -1)
    }
}
