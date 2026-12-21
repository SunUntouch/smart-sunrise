package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioEnvelopeTest {

    @Test
    fun `silence gives no level and no beat`() {
        val envelope = AudioEnvelope.fromPower(FloatArray(100))
        assertTrue(envelope.level.all { it == 0f })
        assertTrue(envelope.beat.all { it == 0f })
    }

    @Test
    fun `a sudden rise gives a beat that fades out`() {
        // One second quiet, then loud: power 0.0001 (rms 0.01) and 0.25 (rms 0.5).
        val power = FloatArray(100) { if (it < 50) 0.0001f else 0.25f }
        val envelope = AudioEnvelope.fromPower(power)

        assertEquals(1f, envelope.level[80], 1e-6f)
        assertEquals(0.02f, envelope.level[10], 1e-3f)
        assertEquals(1f, envelope.beat[50], 1e-6f)
        assertTrue("the pulse fades", envelope.beat[55] < envelope.beat[51])
        assertTrue("steady sound gives no new pulse", envelope.beat[99] < 0.05f)
        assertTrue("before the rise there is none", envelope.beat[40] < 0.01f)
    }

    @Test
    fun `levels stay between 0 and 1 also above the loud percentile`() {
        val power = FloatArray(200) { (it % 20) / 20f }
        val envelope = AudioEnvelope.fromPower(power)
        assertTrue(envelope.level.all { it in 0f..1f })
        assertTrue(envelope.beat.all { it in 0f..1f })
    }

    @Test
    fun `sampling interpolates between steps and loops`() {
        val envelope = AudioEnvelope(level = floatArrayOf(0f, 1f, 0f, 0f), beat = FloatArray(4), rate = 2)
        assertEquals(2f, envelope.durationSeconds, 1e-6f)
        assertEquals(0.5f, envelope.levelAt(0.25f), 1e-6f)
        assertEquals(1f, envelope.levelAt(0.5f), 1e-6f)
        assertEquals(0.5f, envelope.levelAt(2.25f), 1e-6f)
        assertEquals("before the start", 0f, envelope.levelAt(-1f), 1e-6f)
    }

    @Test
    fun `the start of a long sound gives no pulse past its end instead of a wrong one`() {
        val envelope = AudioEnvelope(level = floatArrayOf(1f, 1f), beat = floatArrayOf(1f, 1f), rate = 2, isComplete = false)
        assertEquals(1f, envelope.levelAt(0.5f), 1e-6f)
        assertEquals(0f, envelope.levelAt(1.5f), 1e-6f)
        assertEquals(0f, envelope.beatAt(3f), 1e-6f)
    }

    @Test
    fun `percentile picks from the sorted values`() {
        val values = FloatArray(101) { (100 - it).toFloat() }
        assertEquals(95f, AudioEnvelope.percentile(values, 0.95f), 1e-6f)
        assertEquals(0f, AudioEnvelope.percentile(FloatArray(0), 0.5f), 1e-6f)
    }

    @Test
    fun `power steps average the squared samples of all channels per step`() {
        // 100 samples per second and two channels: 2 frames of 2 samples per step at 50 steps per second.
        val steps = PowerSteps(sampleRate = 100, channels = 2)
        val loud = listOf(0.5f, -0.5f, 0.5f, -0.5f)
        val quiet = listOf(0f, 0f, 0f, 0f)
        (loud + quiet + loud + loud + listOf(1f)).forEach(steps::add)

        val envelope = steps.toEnvelope()

        assertEquals("the unfinished step is left out", 4, envelope.level.size)
        assertEquals(1f, envelope.level[0], 1e-6f)
        assertEquals(0f, envelope.level[1], 1e-6f)
        assertEquals(1f, envelope.level[3], 1e-6f)
        assertTrue(envelope.isComplete)
    }

    @Test
    fun `power steps stop at their limit and mark the envelope as a start only`() {
        val steps = PowerSteps(sampleRate = 50, channels = 1, maxSeconds = 1)
        repeat(120) { steps.add(0.5f) }

        assertTrue(steps.isFull)
        val envelope = steps.toEnvelope()
        assertEquals(50, envelope.level.size)
        assertFalse(envelope.isComplete)
    }

    @Test
    fun `the pulse is read at the playback position of the sound`() {
        // Loud only in the step from 1.0 to 1.5 s.
        val envelope = AudioEnvelope(level = floatArrayOf(0f, 0f, 1f, 0f), beat = floatArrayOf(0f, 0f, 1f, 0f), rate = 2)
        val measuredAt = 5_000_000_000L
        // The player was at 0.5 s when measured, so 0.5 s later it is at 1.0 s.
        val pulse = SoundPulse.at(envelope, positionMillis = 500, measuredAtNanos = measuredAt)

        assertEquals(0.5f, pulse.seconds(measuredAt), 1e-6f)
        assertEquals(1f, pulse.levelAt(measuredAt + 500_000_000L), 1e-6f)
        assertEquals(1f, pulse.beatAt(measuredAt + 500_000_000L), 1e-6f)
        assertEquals(0f, pulse.levelAt(measuredAt), 1e-6f)
    }
}
