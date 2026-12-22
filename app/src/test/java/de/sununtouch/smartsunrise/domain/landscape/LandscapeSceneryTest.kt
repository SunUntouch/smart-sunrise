package de.sununtouch.smartsunrise.domain.landscape

import de.sununtouch.smartsunrise.domain.ExtendedEffects
import de.sununtouch.smartsunrise.domain.ExtendedSunScene
import de.sununtouch.smartsunrise.domain.Landscape
import de.sununtouch.smartsunrise.domain.LandscapeStyle
import de.sununtouch.smartsunrise.domain.ReadableColor
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunDirection
import de.sununtouch.smartsunrise.domain.SunStyle
import de.sununtouch.smartsunrise.domain.SunriseEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What holds for every landscape: a new one is tested here as soon as it is in [LandscapeScenery.of]. */
class LandscapeSceneryTest {

    private val landscapes = Landscape.AVAILABLE - Landscape.NONE

    private fun light(
        landscape: Landscape,
        style: LandscapeStyle = LandscapeStyle.HAZE,
        height: Int = 29,
        haze: Int = 50,
        effect: SunriseEffect = SunriseEffect.RISING_SUN,
    ) = ScreenLight(
        effect = effect,
        extendedEffects = ExtendedEffects(
            sunLandscape = landscape,
            sunLandscapeStyle = style,
            sunLandscapeHeightPercent = height,
            sunLandscapeHazePercent = haze,
        ),
    )

    /** Each landscape in both styles with other sizes, colors, directions and kinds of the sun. */
    private fun forEachLook(check: (ScreenLight) -> Unit) {
        for (landscape in landscapes) {
            for (style in LandscapeStyle.entries) {
                val light = light(landscape, style)
                listOf(
                    light,
                    light(landscape, style, height = 12, haze = 0),
                    light(landscape, style, height = 45, haze = 100),
                    light(landscape, style, effect = SunriseEffect.RISING_SUN_EXTENDED),
                    light.copy(sunStyle = SunStyle.CLASSIC),
                    light.copy(sunDirection = SunDirection.FROM_TOP),
                    light.copy(sunSizePercent = 10, sunSmallSizePercent = 10),
                    light.copy(sunSizePercent = 100, glowPercent = 100),
                    light.copy(startColor = 0xFF0000FF.toInt(), endColor = 0xFFFF8000.toInt()),
                    light.copy(fadeBetweenColors = false),
                ).forEach(check)
            }
        }
    }

    private fun picture(light: ScreenLight, progress: Float, width: Int = WIDTH, height: Int = HEIGHT) =
        IntArray(width * height).also { ExtendedSunScene(light).fill(it, width, height, progress) }

    private fun ScreenLight.withoutLand() = copy(extendedEffects = extendedEffects.copy(sunLandscape = Landscape.NONE))

    private fun brightness(picture: IntArray) = picture.sumOf { ReadableColor.luminance(it) } / picture.size

    @Test
    fun `the sea can be chosen, and what is not built yet cannot`() {
        assertEquals(listOf(Landscape.NONE, Landscape.SEA), Landscape.AVAILABLE.take(2))
        Landscape.entries.forEach { landscape ->
            assertEquals("$landscape", LandscapeScenery.of(landscape) != null, landscape in landscapes)
            if (landscape !in landscapes) assertNull("$landscape", ExtendedSunScene(light(landscape)).land)
        }
        assertNull(ExtendedSunScene(light(Landscape.SEA, effect = SunriseEffect.PLASMA)).land)
    }

    @Test
    fun `the shader of each landscape keeps to the contract`() {
        landscapes.forEach { landscape ->
            val glsl = requireNotNull(LandscapeScenery.of(landscape)).glsl
            assertEquals("$landscape", 1, glsl.split("vec3 land(vec2 p, vec3 color) {").size - 1)
            listOf("main(", "effect(", "uniform ", "uTime", "43758", "uint").forEach {
                assertFalse("$landscape has $it", glsl.contains(it))
            }
            // Its own names start with its name, as they share a program with the sun and the common part.
            val prefix = landscape.name.lowercase().split("_").let { words ->
                words.first() + words.drop(1).joinToString("") { it.replaceFirstChar(Char::uppercase) }
            }
            Regex("(?m)^(?:float|vec[234]|void|int|bool|struct) (\\w+)").findAll(glsl).map { it.groupValues[1] }.forEach { name ->
                assertTrue("$landscape: $name", name == "land" || name.startsWith(prefix, ignoreCase = true))
            }
        }
    }

    @Test
    fun `it starts completely dark`() = forEachLook { light ->
        assertTrue("$light", picture(light, 0f).all { it == 0xFF000000.toInt() })
    }

    @Test
    fun `no point is brighter than the brightest one without the land`() = forEachLook { light ->
        listOf(0.2f, 0.6f, 1f).forEach { progress ->
            // The brightest point of the sky and the sun may stand below the edge and only show in the water.
            val scene = ExtendedSunScene(light.withoutLand())
            val frame = scene.frameAt(progress, WIDTH / HEIGHT.toFloat())
            val limit = (listOf(frame.sunColor) + (0..3).map { frame.sky.copyOfRange(3 * it, 3 * it + 3) })
                .maxOf { it.max() }
            val brightest = picture(light, progress).maxOf { color -> maxOf((color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF) }
            assertTrue("$progress: $brightest over ${limit * 255} $light", brightest <= limit * 255 + 2)
        }
    }

    /** Over the whole sunrise and at the wake-up time, with the default settings of the sun. */
    @Test
    fun `most of the light stays`() {
        for (landscape in landscapes) {
            for (style in LandscapeStyle.entries) {
                val light = light(landscape, style)
                fun light(of: ScreenLight) = (1..12).sumOf { brightness(picture(of, it / 12f)) }
                val whole = light(light) / light(light.withoutLand())
                val atWakeUp = brightness(picture(light, 1f)) / brightness(picture(light.withoutLand(), 1f))
                println("$landscape $style: whole $whole, at the wake-up time $atWakeUp")
                assertTrue("$landscape $style: $whole", whole in LEAST_LIGHT..1.0)
                assertTrue("$landscape $style: $atWakeUp", atWakeUp in LEAST_LIGHT..1.0)
            }
        }
    }

    @Test
    fun `the land covers all below its foot and nothing above its top`() = forEachLook { light ->
        for ((width, height) in listOf(WIDTH to HEIGHT, HEIGHT to WIDTH)) {
            val shortSide = minOf(width, height).toFloat()
            val sun = ExtendedSunScene(light)
            val painter = requireNotNull(sun.land).painter(sun.frameAt(0.8f, width / height.toFloat()), 0.8f, 1f / shortSide)
            val layer = LandscapeLayer()
            for (row in 0 until height) {
                val y = (height - row - 0.5f) / shortSide
                for (column in 0 until width) {
                    layer.clear()
                    painter.paint((column + 0.5f - width / 2f) / shortSide, y, layer)
                    if (y > painter.top) assertEquals("above, $light", 0f, layer.opacity, 0f)
                    if (y < painter.foot - 1.5f / shortSide) assertEquals("below, $light", 1f, layer.opacity, 1e-3f)
                }
            }
        }
    }

    @Test
    fun `the extremes hold what is drawn`() = forEachLook { light ->
        val shortSide = WIDTH.toFloat()
        val sun = ExtendedSunScene(light)
        listOf(0.3f, 0.6f, 0.8f, 1f).forEach { progress ->
            val painter = requireNotNull(sun.land).painter(sun.frameAt(progress, WIDTH / HEIGHT.toFloat()), progress, 1f / shortSide)
            val layer = LandscapeLayer()
            for ((from, to) in listOf(0f to painter.foot / 2, painter.foot * 0.8f to painter.top, 0f to painter.top)) {
                val found = buildList { painter.extremes(from, to) { add(luminance(it)) } }
                val drawn = buildList {
                    for (row in 0 until HEIGHT) {
                        val y = (HEIGHT - row - 0.5f) / shortSide
                        if (y !in from..to) continue
                        for (column in 0 until WIDTH) {
                            layer.clear()
                            painter.paint((column + 0.5f - WIDTH / 2f) / shortSide, y, layer)
                            if (layer.opacity > 0.99f) add(luminance(layer.color))
                        }
                    }
                }
                // Off by less than the contrast of a text can tell.
                assertTrue("dark ${found.min()} over ${drawn.min()}, $progress, $from..$to, $light", found.min() + 0.05 <= (drawn.min() + 0.05) * 1.02)
                assertTrue("bright ${found.max()} below ${drawn.max()}, $progress, $from..$to, $light", found.max() + 0.05 >= (drawn.max() + 0.05) / 1.02)
            }
        }
    }

    private fun luminance(color: FloatArray): Double {
        fun channel(index: Int) = (color[index].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        return ReadableColor.luminance((0xFF shl 24) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2))
    }

    private companion object {
        const val WIDTH = 45
        const val HEIGHT = 98
        const val LEAST_LIGHT = 0.75
    }
}
