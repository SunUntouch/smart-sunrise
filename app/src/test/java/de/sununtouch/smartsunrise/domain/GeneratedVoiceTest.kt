package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class GeneratedVoiceTest {

    @Test
    fun `each voice comes back from its uri`() {
        val voices = listOf(
            BirdVoice(pitchPercent = 80),
            SeaVoice(pacePercent = 70, powerPercent = 20, brightnessPercent = 90, foamPercent = 0),
            WindVoice(strengthPercent = 10, gustPercent = 100, pitchPercent = 130, howlPercent = 70),
        )

        for (voice in voices) assertEquals(voice, GeneratedVoice.fromUri(voice.toUri()))
    }

    @Test
    fun `other sounds are no voice and broken values fall back`() {
        assertNull(GeneratedVoice.fromUri(null))
        assertNull(GeneratedVoice.fromUri("content://media/1"))
        assertEquals(SeaVoice(), GeneratedVoice.fromUri("smartsunrise://sea"))
        assertEquals(WindVoice(pitchPercent = 150), GeneratedVoice.fromUri("smartsunrise://wind?pitch=999&howl=x"))
    }

    @Test
    fun `sea and wind are repeatable, loud enough and repeat without a jump`() {
        for (voice in listOf(SeaVoice(), WindVoice(), SeaVoice(150, 100, 100, 100), WindVoice(100, 100, 150, 100))) {
            val sound = voice.render()

            assertArrayEquals(sound, voice.render())
            assertEquals(GeneratedVoice.SAMPLE_RATE * NaturalSound.LENGTH_SECONDS, sound.size)
            assertTrue(sound.any { abs(it.toInt()) > Short.MAX_VALUE / 2 })
            val largestStep = (1 until sound.size).maxOf { abs(sound[it] - sound[it - 1]) }
            assertTrue(abs(sound.first() - sound.last()) <= largestStep)
        }
    }

    @Test
    fun `quiet settings still give a sound`() {
        for (voice in listOf(SeaVoice(50, 0, 0, 0), WindVoice(0, 0, 50, 0))) {
            assertTrue(voice.render().any { abs(it.toInt()) > Short.MAX_VALUE / 2 })
        }
    }

    @Test
    fun `settings change the sound`() {
        assertFalse(SeaVoice().render().contentEquals(SeaVoice(powerPercent = 100).render()))
        assertFalse(WindVoice().render().contentEquals(WindVoice(howlPercent = 100).render()))
    }

    @Test
    fun `high frequencies are filtered out and low ones stay`() {
        fun strengthAfterFilter(hertz: Double): Double {
            val samples = DoubleArray(GeneratedVoice.SAMPLE_RATE) { sin(2 * PI * hertz * it / GeneratedVoice.SAMPLE_RATE) }
            GentleHighs.apply(samples)
            return samples.drop(samples.size / 2).maxOf(::abs)
        }

        assertTrue(strengthAfterFilter(1_000.0) > 0.95)
        assertTrue(strengthAfterFilter(3_000.0) > 0.9)
        assertTrue(strengthAfterFilter(10_000.0) < 0.03)
    }

    @Test
    fun `chime comes back from its uri, is repeatable and ends in silence`() {
        val voice = ChimeVoice(pitchPercent = 90, tempoPercent = 120)
        assertEquals(voice, GeneratedVoice.fromUri(voice.toUri()))

        val sound = voice.render()
        assertArrayEquals(sound, voice.render())
        assertTrue(sound.any { abs(it.toInt()) > Short.MAX_VALUE / 2 })
        assertEquals(0, sound.last().toInt())
        assertFalse(sound.contentEquals(ChimeVoice().render()))
    }

    @Test
    fun `beep comes back from its uri, is repeatable and follows its settings`() {
        val voice = BeepVoice(pitchPercent = 80, gapMillis = 200, pauseMillis = 1_500)
        assertEquals(voice, GeneratedVoice.fromUri(voice.toUri()))

        val sound = voice.render()
        assertArrayEquals(sound, voice.render())
        assertTrue(sound.any { abs(it.toInt()) > Short.MAX_VALUE / 2 })
        assertTrue(sound.size >= GeneratedVoice.SAMPLE_RATE * 8)
        assertFalse(BeepVoice().render().contentEquals(BeepVoice(gapMillis = 300).render()))
    }

    @Test
    fun `the sound of a beep has its two beeps with the gap between them`() {
        val rate = GeneratedVoice.SAMPLE_RATE
        val sound = BeepVoice(gapMillis = 200, pauseMillis = 1_000).render()

        assertTrue(sound.slice(rate * 50 / 1000 until rate * 70 / 1000).any { abs(it.toInt()) > 1_000 })
        assertTrue(sound.slice(rate * 200 / 1000 until rate * 300 / 1000).all { abs(it.toInt()) < 500 })
        assertTrue(sound.slice(rate * 370 / 1000 until rate * 390 / 1000).any { abs(it.toInt()) > 1_000 })
        assertTrue(sound.slice(rate * 600 / 1000 until rate * 1_400 / 1000).all { abs(it.toInt()) < 500 })
    }
}
