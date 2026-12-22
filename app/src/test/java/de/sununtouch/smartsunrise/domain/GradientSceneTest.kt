package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.math.abs

/** The clouds of the extended gradient over the colors of the simple one. */
class GradientSceneTest {

    private val light = ScreenLight(effect = SunriseEffect.GRADIENT_EXTENDED)
    private val black = 0xFF000000.toInt()

    private fun ScreenLight.clouds(percent: Int) = copy(extendedEffects = extendedEffects.copy(gradientCloudsPercent = percent))

    private fun picture(light: ScreenLight, progress: Float, timeMillis: Long = 0L, seed: Int = 3): IntArray {
        val pixels = IntArray(WIDTH * HEIGHT)
        GradientScene(light, seed).fill(pixels, WIDTH, HEIGHT, timeMillis) { progress }
        return pixels
    }

    /** The color of the simple gradient at [progress]. */
    private fun simple(light: ScreenLight, progress: Float): Int {
        val start = Instant.EPOCH
        val timeline = SunriseTimeline(light, start, start.plusMillis(1_000_000L), brightnessSteps = 100)
        return timeline.frameAt(start.plusMillis((progress * 1_000_000L).toLong())).color
    }

    private fun channels(color: Int) = listOf((color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF)

    private val lights = listOf(
        light,
        light.copy(fadeBetweenColors = false),
        // The second color is darker than the first, so an earlier color would be brighter.
        light.copy(startColor = 0xFFFFE0A0.toInt(), endColor = 0xFF102060.toInt()),
    )

    @Test
    fun `without clouds it is the simple gradient`() {
        lights.forEach { light ->
            listOf(0f, 0.1f, 0.25f, 0.5f, 0.75f, 1f).forEach { progress ->
                val expected = channels(simple(light, progress))
                picture(light.clouds(0), progress).forEach { pixel ->
                    channels(pixel).zip(expected).forEach { (actual, wanted) -> assertTrue(abs(actual - wanted) <= 1) }
                }
            }
        }
    }

    @Test
    fun `no cloud is brighter than the simple gradient in any color`() {
        lights.forEach { light ->
            listOf(0.1f, 0.5f, 0.6f, 0.8f, 1f).forEach { progress ->
                val limit = channels(picture(light.clouds(0), progress).first())
                picture(light.clouds(100), progress).forEach { pixel ->
                    channels(pixel).zip(limit).forEach { (actual, most) -> assertTrue("$actual > $most", actual <= most) }
                }
            }
        }
    }

    @Test
    fun `it starts completely dark and every pixel is opaque`() {
        assertTrue(picture(light.clouds(100), 0f).all { it == black })
        assertTrue(picture(light.clouds(100), 0.7f).all { (it ushr 24) == 0xFF })
    }

    @Test
    fun `more clouds show more`() {
        fun spread(percent: Int) = picture(light.clouds(percent), 1f).let { pixels ->
            pixels.maxOf { channels(it)[1] } - pixels.minOf { channels(it)[1] }
        }

        assertEquals(0, spread(0))
        assertTrue(spread(40) > 30)
        assertTrue(spread(100) > spread(40))
    }

    /** An earlier color is as bright or brighter then, so the clouds need a shade of their own. */
    @Test
    fun `clouds show with equal colors and with a darker second color at any time`() {
        val orange = 0xFFFF8000.toInt()
        listOf(orange, 0xFF402000.toInt()).forEach { end ->
            listOf(0.6f, 0.8f, 1f).forEach { progress ->
                val reds = picture(light.copy(startColor = orange, endColor = end).clouds(100), progress).map { channels(it)[0] }
                assertTrue("$progress: ${reds.min()}..${reds.max()}", reds.min() < reds.max() * 0.85f)
            }
        }
    }

    @Test
    fun `the seed chooses the clouds and the time moves them`() {
        val now = picture(light, 1f)

        assertArrayEquals(now, picture(light, 1f))
        assertFalse(now.contentEquals(picture(light, 1f, seed = 4)))
        assertFalse(now.contentEquals(picture(light, 1f, timeMillis = 20_000L)))
    }

    /** The whole picture must not flicker, neither while the clouds drift nor where their noise starts over. */
    @Test
    fun `the brightness of the whole picture changes slowly`() {
        fun brightness(timeMillis: Long, seed: Int) =
            picture(light.clouds(100), 1f, timeMillis, seed).map { channels(it).sum() / 3.0 }.average()

        (1..3).forEach { seed ->
            // Spread over hours, in which the noise of each layer starts over at least once.
            (0L until 6 * 3_600_000L step 600_000L).forEach { time ->
                assertTrue(abs(brightness(time + 1_000L, seed) - brightness(time, seed)) < 1.5)
            }
        }
    }

    @Test
    fun `the noise of the clouds repeats without a jump`() {
        listOf(0.2f, 100.7f, 288.9f).forEach { place ->
            assertEquals(ShaderMath.noise(place, 3.3f), ShaderMath.noise(place + 289f, 3.3f), 1e-3f)
            assertEquals(ShaderMath.noise(3.3f, place), ShaderMath.noise(3.3f, place + 289f), 1e-3f)
        }
    }

    @Test
    fun `the colors behind the texts hold every color of the picture`() {
        val colors = GradientScene(light.clouds(100)).colorsAt(0.8f).map { channels(it) }
        val pixels = picture(light.clouds(100), 0.8f).map { channels(it) }

        for (channel in 0..2) {
            assertTrue(pixels.all { it[channel] in colors.minOf { c -> c[channel] }..colors.maxOf { c -> c[channel] } })
        }
        val clear = light.clouds(0)
        assertEquals(1, GradientScene(clear).colorsAt(0.8f).distinct().size)
    }

    private companion object {
        const val WIDTH = 40
        const val HEIGHT = 88
    }
}
