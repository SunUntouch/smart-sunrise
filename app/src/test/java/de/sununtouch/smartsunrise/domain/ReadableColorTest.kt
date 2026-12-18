package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ReadableColorTest {

    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()

    private fun color(red: Int, green: Int, blue: Int) =
        (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

    @Test
    fun `contrast matches the known extremes`() {
        assertEquals(21.0, ReadableColor.contrast(black, white), 0.01)
        assertEquals(1.0, ReadableColor.contrast(white, white), 0.01)
    }

    /** 3.0 is the WCAG level for large text, which mid-tones can reach with light content. */
    @Test
    fun `content is readable on every color at every brightness`() {
        val steps = listOf(0, 32, 64, 96, 128, 160, 192, 224, 255)
        for (red in steps) for (green in steps) for (blue in steps) {
            val background = color(red, green, blue)
            for (brightness in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
                val contrast = ReadableColor.contrast(ReadableColor.contentFor(background, brightness), background)
                assertTrue("$red,$green,$blue at $brightness: $contrast", contrast >= 3.0)
            }
        }
    }

    @Test
    fun `dimming keeps the level for normal text on dark colors`() {
        val darkColors = listOf(black, color(64, 0, 0), color(0, 0, 128), color(32, 32, 32))
        for (background in darkColors) {
            val contrast = ReadableColor.contrast(ReadableColor.contentFor(background, 0f), background)
            assertTrue("$background: $contrast", contrast >= 4.5)
        }
    }

    /** It turned black on pure red and jumped back, which looked broken during the sunrise. */
    @Test
    fun `content stays light through a sunrise from red to blue`() {
        val timeline = SunriseTimeline(
            light = ScreenLight(startColor = color(255, 0, 0), endColor = color(0, 0, 255)),
            startAt = Instant.parse("2026-06-01T05:00:00Z"),
            endAt = Instant.parse("2026-06-01T05:16:40Z"),
            brightnessSteps = 100,
        )
        for (second in 0L..1000L step 10) {
            val frame = timeline.frameAt(Instant.parse("2026-06-01T05:00:00Z").plusSeconds(second))
            val content = ReadableColor.contentFor(frame.color, frame.brightness)
            val isLighterThanBackground =
                ReadableColor.contrast(content, black) > ReadableColor.contrast(frame.color, black)
            assertTrue("dark content at second $second", isLighterThanBackground)
        }
    }

    @Test
    fun `content is dimmed in the dark and full at the end of the sunrise`() {
        val dim = ReadableColor.contentFor(black, 0f)

        assertNotEquals(white, dim)
        assertEquals(white, ReadableColor.contentFor(black, 1f))
    }

    @Test
    fun `content gets stronger as the sunrise gets brighter`() {
        val contrasts = listOf(0f, 0.5f, 1f).map { brightness ->
            ReadableColor.contrast(ReadableColor.contentFor(black, brightness), black)
        }

        assertEquals(contrasts.sorted(), contrasts)
    }

    @Test
    fun `bright background gets dark content`() {
        assertEquals(black, ReadableColor.contentFor(white, 1f))
    }

    @Test
    fun `soft content is fainter than normal content at the start`() {
        val soft = ReadableColor.contrast(ReadableColor.softContentFor(black, 0f), black)
        val normal = ReadableColor.contrast(ReadableColor.contentFor(black, 0f), black)

        assertTrue(soft < normal)
    }

    @Test
    fun `soft content stays below full strength at the end`() {
        assertNotEquals(white, ReadableColor.softContentFor(black, 1f))
    }

    @Test
    fun `soft content reaches the level for large text on dark colors`() {
        listOf(black, color(60, 0, 0), color(0, 0, 90), color(80, 40, 0)).forEach { background ->
            listOf(0f, 0.5f, 1f).forEach { brightness ->
                val content = ReadableColor.softContentFor(background, brightness)
                assertTrue(ReadableColor.contrast(content, background) >= 3.0)
            }
        }
    }
}
