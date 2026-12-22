package de.sununtouch.smartsunrise.domain.landscape

import de.sununtouch.smartsunrise.domain.ExtendedSunScene
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The fireflies are the one thing in the forest that may be brighter than the sky around it. They only show with motion, so
 * the common tests, which look at stills, do not see them.
 */
class ForestLandscapeTest {

    private val lights = listOf(
        ScreenLight(),
        ScreenLight(sunStyle = SunStyle.CLASSIC),
        ScreenLight(startColor = 0xFF0000FF.toInt(), endColor = 0xFFFF8000.toInt()),
        ScreenLight(fadeBetweenColors = false),
    )

    private fun fireflies(light: ScreenLight, progress: Float): Pair<Float, Float> {
        val sun = ExtendedSunScene(light).frameAt(progress, aspect = 0.45f).sunColor
        return ForestLandscape.fireflyLight(sun, progress) to sun.max()
    }

    @Test
    fun `the fireflies grow from nothing with the sunrise and are gone when it gets light`() = lights.forEach { light ->
        val night = (0..28).map { fireflies(light, it / 100f).first }

        assertEquals(0f, night.first(), 0f)
        assertTrue("$night", night.zipWithNext().all { (before, after) -> after >= before })
        assertTrue("${night.last()}", night.last() > 0.1f)
        (52..100).forEach { assertEquals("$it", 0f, fireflies(light, it / 100f).first, 0f) }
    }

    @Test
    fun `a firefly never gets near the light of the sun`() = lights.forEach { light ->
        (0..100).forEach {
            val (firefly, sun) = fireflies(light, it / 100f)
            assertTrue("$it: $firefly of $sun, $light", firefly <= 0.5f * sun)
        }
    }

    @Test
    fun `the shader keeps the same limit and shows none without motion`() {
        val light = ForestLandscape.glsl.lines().first { it.contains("float light = ") }

        assertTrue(light, light.contains("${ForestLandscape.FIREFLY_LIGHT} * max(uSunColor[0]"))
        assertTrue(light, light.contains("* min(2.0 * uLandMotion, 1.0)"))
    }
}
