package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BirdSongTest {

    @Test
    fun `voice survives its uri`() {
        val voice = BirdVoice(pitchPercent = 80, tempoPercent = 120, trillPercent = 0, warblePercent = 70, answerPercent = 10)

        assertEquals(voice, BirdVoice.fromUri(voice.toUri()))
    }

    @Test
    fun `other sounds are no voice and broken values fall back`() {
        assertNull(BirdVoice.fromUri(null))
        assertNull(BirdVoice.fromUri("content://media/1"))
        assertEquals(BirdVoice(), BirdVoice.fromUri("smartsunrise://bird"))
        assertEquals(BirdVoice(pitchPercent = 140), BirdVoice.fromUri("smartsunrise://bird?pitch=999&tempo=x"))
    }

    @Test
    fun `song is repeatable, silent at both ends and not clipped`() {
        val song = BirdSong.render(BirdVoice())

        assertArrayEquals(song, BirdSong.render(BirdVoice()))
        assertEquals(BirdSong.SAMPLE_RATE * BirdSong.LENGTH_SECONDS, song.size)
        assertTrue(song.take(BirdSong.SAMPLE_RATE / 2).all { it.toInt() == 0 })
        assertTrue(song.takeLast(BirdSong.SAMPLE_RATE / 2).all { it.toInt() == 0 })
        assertTrue(song.any { abs(it.toInt()) > Short.MAX_VALUE / 2 })
    }

    @Test
    fun `extreme voices also stay within the song`() {
        val fastHigh = BirdVoice(pitchPercent = 140, tempoPercent = 150, trillPercent = 100, warblePercent = 100, answerPercent = 100)
        val slowLow = BirdVoice(pitchPercent = 70, tempoPercent = 50, trillPercent = 100, warblePercent = 0, answerPercent = 0)

        for (voice in listOf(fastHigh, slowLow)) {
            val song = BirdSong.render(voice)
            assertTrue(song.takeLast(BirdSong.SAMPLE_RATE / 4).all { it.toInt() == 0 })
        }
    }

    @Test
    fun `settings change the song`() {
        val normal = BirdSong.render(BirdVoice())

        assertFalse(normal.contentEquals(BirdSong.render(BirdVoice(pitchPercent = 120))))
        assertFalse(normal.contentEquals(BirdSong.render(BirdVoice(answerPercent = 0))))
    }
}
