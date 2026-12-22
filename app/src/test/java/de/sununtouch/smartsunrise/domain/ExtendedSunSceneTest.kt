package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class ExtendedSunSceneTest {

    private fun light(rays: Int = 40, shimmer: Int = 30, glow: Int = 40) = ScreenLight(
        effect = SunriseEffect.RISING_SUN_EXTENDED,
        extendedEffects = ExtendedEffects(sunRaysPercent = rays, sunShimmerPercent = shimmer, sunGlowPercent = glow),
    )

    private val plain = light(rays = 0, shimmer = 0, glow = 0)

    /** Looks that differ in what decides the light of the picture: style, size, width of the sky and colors. */
    private fun looks(light: ScreenLight) = listOf(
        light,
        light.copy(sunStyle = SunStyle.CLASSIC),
        light.copy(sunDirection = SunDirection.FROM_TOP),
        light.copy(sunSizePercent = 10, sunSmallSizePercent = 10),
        light.copy(sunSizePercent = 100, glowPercent = 100),
        light.copy(startColor = 0xFF0000FF.toInt(), endColor = 0xFFFF8000.toInt()),
    )

    private fun picture(light: ScreenLight, progress: Float, timeMillis: Long = 0L, width: Int = WIDTH, height: Int = HEIGHT) =
        IntArray(width * height).also { ExtendedSunScene(light).fill(it, width, height, progress, timeMillis) }

    /** The simple sun, from its scene as `drawSunFrame` draws it. */
    private fun simplePicture(light: ScreenLight, progress: Float, width: Int = WIDTH, height: Int = HEIGHT): IntArray {
        val scene = SunScene(light)
        val frame = scene.frameAt(progress, width.toFloat(), height.toFloat())
        return IntArray(width * height) { index ->
            val x = index % width + 0.5f
            val y = index / width + 0.5f
            val distance = hypot(x - frame.sunX, y - frame.sunY)
            val disc = ((1f - distance / frame.sunRadius) / 0.15f).coerceIn(0f, 1f)
            ReadableColor.mix(scene.skyColorAt(frame, x, y), frame.sunColor, disc.toDouble())
        }
    }

    private fun channels(color: Int) = listOf((color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF)

    private fun shades(first: Int, second: Int) = channels(first).zip(channels(second)).maxOf { (a, b) -> abs(a - b) }

    /** The light a picture gives off, as the eye weighs it. */
    private fun brightness(picture: IntArray) = picture.sumOf { ReadableColor.luminance(it) } / picture.size

    @Test
    fun `without its own settings it is the simple sun`() {
        looks(plain).forEach { light ->
            listOf(0.05f, 0.3f, 0.6f, 1f).forEach { progress ->
                listOf(WIDTH to HEIGHT, HEIGHT to WIDTH).forEach { (width, height) ->
                    val simple = simplePicture(light, progress, width, height)
                    val extended = picture(light, progress, 77_000L, width, height)
                    val difference = simple.indices.maxOf { shades(simple[it], extended[it]) }
                    assertTrue("$progress, $width x $height, $light: $difference", difference <= 2)
                }
            }
        }
    }

    @Test
    fun `it starts completely dark`() {
        looks(light(100, 100, 100)).forEach { light ->
            assertTrue("$light", picture(light, 0f).all { it == 0xFF000000.toInt() })
        }
    }

    @Test
    fun `each setting changes the picture`() {
        val without = picture(plain, 0.8f)
        listOf(light(40, 0, 0), light(0, 30, 0), light(0, 0, 40)).forEach { light ->
            assertFalse("${light.extendedEffects}", without.contentEquals(picture(light, 0.8f)))
        }
    }

    @Test
    fun `with the default settings the picture is never brighter than the simple sun and loses little light`() {
        looks(light()).forEach { light ->
            listOf(0.2f, 0.4f, 0.6f, 0.8f, 1f).forEach { progress ->
                val share = brightness(picture(light, progress)) / brightness(simplePicture(light, progress))
                assertTrue("$share at $progress for $light", share <= 1.0)
                if (progress > 0.5f) assertTrue("$share at $progress for $light", share >= 0.85)
            }
        }
    }

    @Test
    fun `no setting makes the picture noticeably brighter`() {
        listOf(light(100, 0, 0), light(0, 100, 0), light(0, 0, 100), light(100, 100, 100)).flatMap(::looks).forEach { light ->
            listOf(0.3f, 0.6f, 1f).forEach { progress ->
                val share = brightness(picture(light, progress)) / brightness(simplePicture(light, progress))
                assertTrue("$share at $progress for $light", share <= 1.03)
            }
        }
    }

    @Test
    fun `no point is brighter than the brightest one of the simple sun`() {
        looks(light(100, 100, 100)).forEach { light ->
            listOf(0.5f, 1f).forEach { progress ->
                val limit = simplePicture(light, progress).maxOf { ReadableColor.luminance(it) }
                assertTrue("$progress $light", picture(light, progress).all { ReadableColor.luminance(it) <= limit * 1.02 })
            }
        }
    }

    /** Rays and shimmer move, but the light of the whole picture stays. */
    @Test
    fun `the motion does not flicker`() {
        val values = (0L..20L).map { brightness(picture(light(100, 100, 100), 0.7f, it * 500L)) }

        assertTrue(values.zipWithNext().all { (first, second) -> abs(first / second - 1) < 0.004 })
    }

    @Test
    fun `the motion has no jump where it starts over`() {
        val scene = ExtendedSunScene(light())
        fun phases(time: Long) = FloatArray(ExtendedSunScene.PHASE_COUNT).also { scene.phasesAt(time, it) }
        val now = 1_797_000_012_345L

        assertArrayEquals(phases(now), phases(now + ExtendedSunScene.LOOP_MILLIS), 0f)
        assertTrue(phases(now).all { it >= 0f && it < (2 * Math.PI).toFloat() + 1e-3f })
        assertFalse(phases(now).contentEquals(phases(now + 40L)))
        // One picture before the loop ends and one at its start are as close as any two in a row.
        val last = ExtendedSunScene.LOOP_MILLIS - 40L
        phases(last).zip(phases(last + 40L)).zip(phases(0L).zip(phases(40L))).forEach { (end, start) ->
            fun step(pair: Pair<Float, Float>) = Math.floorMod(((pair.second - pair.first) * 1e4f).toLong(), 62_832L)
            assertEquals(step(start).toDouble(), step(end).toDouble(), 20.0)
        }
    }

    @Test
    fun `place and size follow the simple sun, upright and flat`() {
        looks(light()).forEach { light ->
            listOf(0f, 0.5f, 1f).forEach { flatness ->
                val simple = SunScene(light).frameAt(0.7f, 1f, 2f, flatness)
                val extended = ExtendedSunScene(light).frameAt(0.7f, 0.5f, flatness)

                assertArrayEquals(floatArrayOf(simple.sunX - 0.5f, 1f - simple.sunY, simple.sunRadius), extended.sun, 1e-5f)
                assertEquals(simple.glowRadius, extended.glowRadius, 1e-5f)
            }
        }
    }

    /** `rotateQuarterTurns` turns the simple sun clockwise with its screen, so its lower edge comes to the left first. */
    @Test
    fun `a turned sun rises from the edge that points down`() {
        val scene = ExtendedSunScene(light())
        fun sun(turns: Float) = scene.frameAt(0.2f, 0.5f, 0f, turns).sun

        val upright = sun(0f)
        assertTrue(upright[1] < 0f)
        assertArrayEquals(floatArrayOf(-upright[0], -upright[1], upright[2]), sun(2f), 1e-5f)
        // On its side, the screen is 1 high and 2 wide for the sun.
        val sideways = SunScene(light()).frameAt(0.2f, 2f, 1f)
        val fromMiddle = 0.5f - sideways.sunY
        assertArrayEquals(floatArrayOf(fromMiddle, 0f, sideways.sunRadius), sun(1f), 1e-5f)
        assertArrayEquals(floatArrayOf(-fromMiddle, 0f, sideways.sunRadius), sun(3f), 1e-5f)
        assertArrayEquals(sun(3f), sun(-1f), 1e-5f)
    }

    @Test
    fun `the way to another edge has no jump`() {
        val scene = ExtendedSunScene(light())
        val way = (-8..16).map { scene.frameAt(0.2f, 0.5f, 0f, it / 8f).sun }

        assertTrue(way.zipWithNext().all { (first, second) -> hypot(first[0] - second[0], first[1] - second[1]) < 0.3f })
    }

    @Test
    fun `the sun goes the short way to its new edge`() {
        assertEquals(listOf(0, 1, 2, -1), (0..3).map { SunTurn.shortWay(0, it) })
        assertEquals(listOf(4, 5, 2, 3), (0..3).map { SunTurn.shortWay(3, it) })
        assertEquals(-1, SunTurn.shortWay(-1, 3))
    }

    @Test
    fun `the colors behind a text cover what is drawn there`() {
        val width = 90
        val height = 180
        val top = 20
        val bottom = 60
        looks(light(100, 0, 100)).forEach { light ->
            listOf(0.4f, 0.8f, 1f).forEach { progress ->
                val frame = SunScene(light).frameAt(progress, width.toFloat(), height.toFloat())
                val behind = ExtendedSunScene(light)
                    .colorsBehind(frame, progress, width.toFloat(), 10f, top.toFloat(), 80f, bottom.toFloat())
                    .map { ReadableColor.luminance(it) }
                val pixels = picture(light, progress, 5_000L, width, height)
                val drawn = (top until bottom).flatMap { y -> (10 until 80).map { ReadableColor.luminance(pixels[y * width + it]) } }

                // The contrast of a text on both ends is off by less than a tenth.
                fun level(luminance: Double) = luminance + 0.05
                assertTrue("dark, $progress $light", level(behind.min()) <= level(drawn.min()) * 1.1)
                assertTrue("bright, $progress $light", level(behind.max()) >= level(drawn.max()) / 1.1)
            }
        }
    }

    private companion object {
        const val WIDTH = 45
        const val HEIGHT = 98
    }
}
