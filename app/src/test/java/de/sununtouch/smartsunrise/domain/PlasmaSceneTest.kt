package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlasmaSceneTest {

    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()
    private val black = 0xFF000000.toInt()
    private val twoColors = ScreenLight(startColor = red, endColor = blue, fadeBetweenColors = true)

    private fun picture(light: ScreenLight, progress: Float, timeMillis: Long = 12_345L): IntArray {
        val pixels = IntArray(WIDTH * HEIGHT)
        PlasmaScene(light).fill(pixels, WIDTH, HEIGHT, progress, timeMillis)
        return pixels
    }

    private fun red(color: Int) = (color shr 16) and 0xFF
    private fun blue(color: Int) = color and 0xFF

    @Test
    fun `it starts completely dark`() {
        assertTrue(picture(twoColors, 0f).all { it == black })
    }

    @Test
    fun `every pixel is opaque`() {
        assertTrue(picture(twoColors, 0.5f).all { (it ushr 24) == 0xFF })
    }

    @Test
    fun `the first color leads early in the sunrise`() {
        val pixels = picture(twoColors, 0.3f)

        assertTrue(pixels.sumOf { red(it) } > pixels.sumOf { blue(it) } * 2)
    }

    @Test
    fun `the second color leads at the end with a hint of the first`() {
        val pixels = picture(twoColors, 1f)

        assertTrue(pixels.sumOf { blue(it) } > pixels.sumOf { red(it) } * 5)
        assertTrue(pixels.any { red(it) > 0 })
    }

    @Test
    fun `a single color never shows the second one`() {
        val pixels = picture(twoColors.copy(fadeBetweenColors = false), 1f)

        assertTrue(pixels.all { blue(it) == 0 })
    }

    @Test
    fun `the shapes are visible with a single color`() {
        val pixels = picture(twoColors.copy(fadeBetweenColors = false), 1f)

        assertTrue(pixels.max() - pixels.min() > 0x400000)
    }

    @Test
    fun `the picture changes over time`() {
        assertFalse(picture(twoColors, 1f, 0L).contentEquals(picture(twoColors, 1f, 5_000L)))
    }

    @Test
    fun `the picture has no jump where the waves start over`() {
        assertArrayEquals(
            picture(twoColors, 1f, 1_000L),
            picture(twoColors, 1f, 1_000L + PlasmaScene.LOOP_MILLIS),
        )
    }

    @Test
    fun `the picture has no jump at a changed speed either`() {
        val fast = twoColors.copy(plasmaSpeedPercent = 200)

        assertArrayEquals(
            picture(fast, 1f, 1_000L),
            picture(fast, 1f, 1_000L + PlasmaScene.LOOP_MILLIS / 2),
        )
    }

    @Test
    fun `every seed looks different`() {
        val first = IntArray(WIDTH * HEIGHT)
        val second = IntArray(WIDTH * HEIGHT)

        PlasmaScene(twoColors, seed = 1).fill(first, WIDTH, HEIGHT, 1f, 0L)
        PlasmaScene(twoColors, seed = 2).fill(second, WIDTH, HEIGHT, 1f, 0L)

        assertFalse(first.contentEquals(second))
    }

    @Test
    fun `the same seed looks the same`() {
        val first = IntArray(WIDTH * HEIGHT)
        val second = IntArray(WIDTH * HEIGHT)

        PlasmaScene(twoColors, seed = 7).fill(first, WIDTH, HEIGHT, 1f, 0L)
        PlasmaScene(twoColors, seed = 7).fill(second, WIDTH, HEIGHT, 1f, 0L)

        assertArrayEquals(first, second)
    }

    /** Larger clouds change less from one pixel to the next. */
    @Test
    fun `the size setting changes the size of the clouds`() {
        fun roughness(pixels: IntArray) = pixels.toList().zipWithNext { a, b -> if (a != b) 1 else 0 }.sum()

        val small = picture(twoColors.copy(plasmaSizePercent = 50), 1f)
        val large = picture(twoColors.copy(plasmaSizePercent = 200), 1f)

        assertTrue(roughness(small) > roughness(large))
    }

    @Test
    fun `no wave falls out of its table in any size of picture`() {
        val scene = PlasmaScene(twoColors, seed = 3)

        listOf(32 to 64, 64 to 32, 1 to 1, 1 to 40, 40 to 1).forEach { (width, height) ->
            scene.fill(IntArray(width * height), width, height, 1f, 0L)
        }
    }

    @Test
    fun `a still picture shows both colors in full light`() {
        val pixels = IntArray(WIDTH * HEIGHT)

        PlasmaScene(twoColors).fill(pixels, WIDTH, HEIGHT, progress = 0.55f, timeMillis = 0L, lightLevel = 1f)

        assertTrue(pixels.any { red(it) > 100 && blue(it) < red(it) })
        assertTrue(pixels.any { blue(it) > 100 && red(it) < blue(it) })
    }

    @Test
    fun `a new palette follows a changed progress`() {
        val scene = PlasmaScene(twoColors)
        val pixels = IntArray(WIDTH * HEIGHT)

        scene.fill(pixels, WIDTH, HEIGHT, 0f, 0L)
        scene.fill(pixels, WIDTH, HEIGHT, 1f, 0L)

        assertArrayEquals(picture(twoColors, 1f, 0L), pixels)
    }

    private val extended = twoColors.copy(effect = SunriseEffect.PLASMA_EXTENDED)

    /** The simple plasma must not change with the extended one: colors of release 1.1.0. */
    @Test
    fun `the simple plasma keeps its picture`() {
        val pixels = IntArray(WIDTH * HEIGHT)
        PlasmaScene(twoColors, seed = 7).fill(pixels, WIDTH, HEIGHT, 0.7f, 123_456L)

        assertEquals(PINNED_PICTURE, pixels.contentHashCode())
    }

    @Test
    fun `without swirl the extended plasma is the simple one`() {
        val still = extended.copy(extendedEffects = ExtendedEffects(plasmaSwirlPercent = 0))

        assertArrayEquals(picture(twoColors, 1f), picture(still, 1f))
    }

    @Test
    fun `the swirl moves the clouds and adds no brightness`() {
        fun brightness(color: Int) = red(color) + blue(color)
        val limit = brightness(WavePalette(twoColors).colorAt(1f, 0.6f))

        listOf(1, 40, 100).forEach { swirl ->
            val swirled = picture(extended.copy(extendedEffects = ExtendedEffects(plasmaSwirlPercent = swirl)), 0.6f)
            assertFalse("$swirl %", picture(twoColors, 0.6f).contentEquals(swirled))
            assertTrue("$swirl %", swirled.all { brightness(it) <= limit })
        }
        assertTrue("dark at the start", picture(extended, 0f).all { it == black })
    }

    @Test
    fun `a little swirl changes the picture only a little`() {
        val plain = picture(twoColors, 1f)
        val swirled = picture(extended.copy(extendedEffects = ExtendedEffects(plasmaSwirlPercent = 1)), 1f)

        assertTrue(plain.indices.all { kotlin.math.abs(blue(plain[it]) - blue(swirled[it])) < 24 })
    }

    @Test
    fun `the swirled picture has no jump where the waves start over`() {
        assertArrayEquals(picture(extended, 1f, 1_000L), picture(extended, 1f, 1_000L + PlasmaScene.LOOP_MILLIS))
    }

    private companion object {
        const val PINNED_PICTURE = -618331231
        const val WIDTH = 32
        const val HEIGHT = 64
    }
}
