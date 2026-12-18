package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SunSceneTest {

    private val width = 400f
    private val height = 800f
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    private fun light(
        size: Int = 50,
        small: Int = 20,
        glow: Int = 50,
        mode: SunSizeMode = SunSizeMode.CONSTANT,
        direction: SunDirection = SunDirection.FROM_BOTTOM,
    ) = ScreenLight(
        startColor = red,
        endColor = blue,
        sunSizePercent = size,
        sunSmallSizePercent = small,
        glowPercent = glow,
        sunSizeMode = mode,
        sunDirection = direction,
    )

    private fun frame(progress: Float, light: ScreenLight = light(), flatness: Float = 0f) =
        SunScene(light).frameAt(progress, width, height, flatness)

    private fun Int.red() = (this ushr 16) and 0xFF
    private fun Int.blue() = this and 0xFF

    @Test
    fun `sun starts hidden below the bottom edge`() {
        val frame = frame(0f)

        assertTrue(frame.sunY - frame.sunRadius >= height)
    }

    @Test
    fun `sun rises steadily and ends below the middle of the screen`() {
        val positions = listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map { frame(it).sunY }

        assertEquals(positions.sortedDescending(), positions)
        assertEquals(height * 0.6f, positions.last(), 0.01f)
    }

    @Test
    fun `sun can come in from the top edge instead`() {
        val light = light(direction = SunDirection.FROM_TOP)

        val start = frame(0f, light)
        val end = frame(1f, light)

        assertTrue(start.sunY + start.sunRadius <= 0f)
        assertEquals(height * 0.4f, end.sunY, 0.01f)
    }

    @Test
    fun `sun stays hidden at the start with a growing size`() {
        val light = light(mode = SunSizeMode.SHRINKING, size = 100, small = 10)
        val growing = light(mode = SunSizeMode.GROWING, size = 100, small = 10)

        listOf(light, growing).forEach { assertTrue(frame(0f, it).sunY - frame(0f, it).sunRadius >= height) }
    }

    @Test
    fun `sky starts completely dark`() {
        frame(0f).sky.forEach { assertEquals(black, it.color) }
    }

    @Test
    fun `first color is prominent early on and only a hint at the end`() {
        val early = frame(0.2f).sky.first().color
        val end = frame(1f).sky.first().color

        assertTrue("early: ${early.red()} ${early.blue()}", early.red() > early.blue() * 2)
        // The glow of the bright sun adds some of every channel here.
        assertTrue("end: ${end.red()} ${end.blue()}", end.blue() > end.red())
        assertTrue("hint: ${end.red()}", end.red() > 0)
    }

    @Test
    fun `sky ends in the second color away from the sun`() {
        assertEquals(blue, frame(1f).sky.last().color)
    }

    @Test
    fun `light spreads from the sun outwards`() {
        val brightness = frame(0.3f).sky.map { it.color.red() + it.color.blue() }

        assertEquals(brightness.sortedDescending(), brightness)
    }

    @Test
    fun `sun goes from a dark to a light color`() {
        fun total(color: Int) = color.red() + color.blue() + ((color ushr 8) and 0xFF)
        val colors = listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map { total(frame(it).sunColor) }

        assertEquals(colors.sorted(), colors)
        assertTrue(frame(0f).sunColor != black)
        assertTrue(frame(1f).sunColor != white)
    }

    @Test
    fun `sun color is made of both colors`() {
        val start = frame(0f).sunColor
        val end = frame(1f).sunColor

        assertTrue(start.red() > start.blue())
        assertTrue(end.blue() > end.red())
    }

    @Test
    fun `everything uses only the first color without a color fade`() {
        val light = ScreenLight(startColor = red, endColor = blue, fadeBetweenColors = false)

        val sky = frame(1f, light).sky

        assertEquals(red, sky.last().color)
        // Around the sun only its lighter version of the same color comes in, equal in green and blue.
        sky.forEach { assertEquals(it.color.blue(), it.color shr 8 and 0xFF) }
    }

    @Test
    fun `flat phone has the sun in the middle`() {
        val end = frame(1f, flatness = 1f)

        assertEquals(width / 2, end.sunX, 0f)
        assertEquals(height / 2, end.sunY, 0f)
    }

    private val classic = ScreenLight(startColor = red, endColor = blue, sunStyle = SunStyle.CLASSIC)

    @Test
    fun `classic style keeps the first color around a warm white sun`() {
        val end = frame(1f, classic)

        assertEquals(red, end.sky.first().color)
        assertEquals(blue, end.sky.last().color)
        assertEquals(0xFFFFF3D6.toInt(), end.sunColor)
    }

    @Test
    fun `classic style starts completely dark`() {
        val start = frame(0f, classic)

        start.sky.forEach { assertEquals(black, it.color) }
        assertEquals(black, start.sunColor)
    }

    @Test
    fun `classic sun grows out of nothing on a phone lying flat`() {
        assertEquals(0f, frame(0f, classic, flatness = 1f).sunRadius, 0f)
        assertEquals(frame(1f, classic).sunRadius, frame(1f, classic, flatness = 1f).sunRadius, 0.01f)
    }

    @Test
    fun `natural sun has its full size on a phone lying flat from the start`() {
        assertEquals(frame(1f, flatness = 1f).sunRadius, frame(0f, flatness = 1f).sunRadius, 0f)
    }

    @Test
    fun `constant sun keeps its size`() {
        assertEquals(frame(0f).sunRadius, frame(1f).sunRadius, 0f)
    }

    @Test
    fun `growing sun goes from the small to the large size`() {
        val light = light(mode = SunSizeMode.GROWING, size = 80, small = 20)

        assertEquals(frame(1f, light).sunRadius, frame(0f, light).sunRadius * 4, 0.01f)
    }

    @Test
    fun `shrinking sun goes from the large to the small size`() {
        val light = light(mode = SunSizeMode.SHRINKING, size = 80, small = 20)

        assertEquals(frame(0f, light).sunRadius, frame(1f, light).sunRadius * 4, 0.01f)
    }

    @Test
    fun `sun size follows the short side of the screen`() {
        val portrait = frame(1f).sunRadius
        val landscape = SunScene(light()).frameAt(1f, height, width).sunRadius

        assertEquals(portrait, landscape, 0.01f)
    }

    @Test
    fun `transition setting widens the glow around the sun`() {
        assertTrue(frame(1f, light(glow = 100)).glowRadius > frame(1f, light(glow = 0)).glowRadius)
    }

    @Test
    fun `sky color at a point follows the stops`() {
        val scene = SunScene(light())
        val frame = scene.frameAt(1f, width, height)

        assertEquals(frame.sky.first().color, scene.skyColorAt(frame, frame.sunX, frame.sunY))
        assertEquals(blue, scene.skyColorAt(frame, frame.sunX, frame.sunY - frame.glowRadius))
    }
}
