package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class SunriseTimelineTest {

    private val start = Instant.parse("2026-06-01T05:00:00Z")
    private val end = start.plusSeconds(1000)
    private val black = 0xFF000000.toInt()
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    private fun timeline(
        fade: Boolean = true,
        brightnessPercent: Int = 100,
        steps: Int = 100,
        endAt: Instant = end,
    ) = SunriseTimeline(
        light = ScreenLight(
            brightnessPercent = brightnessPercent,
            startColor = red,
            endColor = blue,
            fadeBetweenColors = fade,
        ),
        startAt = start,
        endAt = endAt,
        brightnessSteps = steps,
    )

    @Test
    fun `sunrise starts black and dark`() {
        assertEquals(SunriseFrame(black, 0f), timeline().frameAt(start))
    }

    @Test
    fun `color fade reaches the first color halfway and the second at the end`() {
        assertEquals(red, timeline().frameAt(start.plusSeconds(500)).color)
        assertEquals(blue, timeline().frameAt(end).color)
    }

    @Test
    fun `without color fade the first color is reached at the end`() {
        assertEquals(0xFF800000.toInt(), timeline(fade = false).frameAt(start.plusSeconds(500)).color)
        assertEquals(red, timeline(fade = false).frameAt(end).color)
    }

    @Test
    fun `brightness ends at the configured value`() {
        assertEquals(0.4f, timeline(brightnessPercent = 40).frameAt(end).brightness, 0.0001f)
    }

    @Test
    fun `brightness rises in the configured steps`() {
        val timeline = timeline(steps = 5)

        assertEquals(0f, timeline.frameAt(start.plusSeconds(199)).brightness, 0.0001f)
        assertEquals(0.2f, timeline.frameAt(start.plusSeconds(200)).brightness, 0.0001f)
    }

    @Test
    fun `moments outside the sunrise are clamped`() {
        assertEquals(SunriseFrame(black, 0f), timeline().frameAt(start.minusSeconds(10)))
        assertEquals(SunriseFrame(blue, 1f), timeline().frameAt(end.plusSeconds(10)))
    }

    @Test
    fun `short sunrise updates smoothly and a long one rarely`() {
        assertEquals(33L, timeline(endAt = start.plusSeconds(20)).frameIntervalMillis())
        assertEquals(692L, timeline(endAt = start.plusSeconds(30 * 60)).frameIntervalMillis())
        assertEquals(1_000L, timeline(endAt = start.plusSeconds(100 * 60)).frameIntervalMillis())
    }

    @Test
    fun `sunrise without duration shows its final state`() {
        assertEquals(SunriseFrame(blue, 1f), timeline(endAt = start).frameAt(start))
    }
}
