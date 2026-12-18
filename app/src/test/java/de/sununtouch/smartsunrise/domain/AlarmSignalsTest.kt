package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmSignalsTest {

    /** Legacy bug: 100 percent evaluated log(0), which produced an infinite volume. */
    @Test
    fun `full volume gives a finite full gain`() {
        assertEquals(1f, VolumeCurve.gain(100.0), 0f)
    }

    @Test
    fun `zero volume is silent`() {
        assertEquals(0f, VolumeCurve.gain(0.0), 0f)
    }

    @Test
    fun `gain rises with volume and stays in range`() {
        val gains = (0..100).map { VolumeCurve.gain(it.toDouble()) }

        assertEquals(gains.sorted(), gains)
        assertTrue(gains.all { it in 0f..1f })
    }

    @Test
    fun `without fade-in the target volume applies at once`() {
        val sound = AlarmSound(volumePercent = 50, fadeInEnabled = false)

        assertEquals(VolumeCurve.gain(50.0), VolumeCurve.gainAt(sound, 0), 0f)
    }

    /** Legacy bug: a zero fade-in time or volume divided by zero. */
    @Test
    fun `fade-in with zero duration applies the target volume at once`() {
        val sound = AlarmSound(volumePercent = 50, fadeInEnabled = true, fadeInSeconds = 0)

        assertEquals(VolumeCurve.gain(50.0), VolumeCurve.gainAt(sound, 0), 0f)
    }

    @Test
    fun `fade-in rises from silence to the target and stays there`() {
        val sound = AlarmSound(volumePercent = 80, fadeInEnabled = true, fadeInSeconds = 10)

        assertEquals(0f, VolumeCurve.gainAt(sound, 0), 0f)
        assertEquals(VolumeCurve.gain(40.0), VolumeCurve.gainAt(sound, 5_000), 0f)
        assertEquals(VolumeCurve.gain(80.0), VolumeCurve.gainAt(sound, 10_000), 0f)
        assertEquals(VolumeCurve.gain(80.0), VolumeCurve.gainAt(sound, 99_000), 0f)
    }

    @Test
    fun `vibration force follows the strength and never reaches zero`() {
        assertEquals(1, VibrationPattern.amplitude(0))
        assertEquals(127, VibrationPattern.amplitude(50))
        assertEquals(255, VibrationPattern.amplitude(100))
    }

    @Test
    fun `only the vibrating part of the pattern has a force`() {
        assertArrayEquals(intArrayOf(0, 127, 0), VibrationPattern.amplitudes(50))
    }

    @Test
    fun `vibration pattern matches the legacy formula`() {
        assertArrayEquals(longArrayOf(0, 1150, 400), VibrationPattern.timings(100))
        assertArrayEquals(longArrayOf(0, 350, 4000), VibrationPattern.timings(0))
    }
}
