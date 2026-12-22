package de.sununtouch.smartsunrise.domain.landscape

import de.sununtouch.smartsunrise.domain.ExtendedEffects
import de.sununtouch.smartsunrise.domain.ExtendedSunScene
import de.sununtouch.smartsunrise.domain.Landscape
import de.sununtouch.smartsunrise.domain.LandscapeStyle
import de.sununtouch.smartsunrise.domain.ScreenLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The small lights of the city: the only ones of a landscape that may be brighter than the sky around them, but damped. */
class CityLandscapeTest {

    private fun city(style: LandscapeStyle) =
        ScreenLight(extendedEffects = ExtendedEffects(sunLandscape = Landscape.CITY, sunLandscapeStyle = style))

    private fun frameAt(progress: Float, light: ScreenLight = city(LandscapeStyle.HAZE)) =
        ExtendedSunScene(light).frameAt(progress, WIDTH / HEIGHT.toFloat())

    private fun lightAt(progress: Float, red: Float, green: Float, blue: Float) =
        CityLandscape.lightColor(red, green, blue, frameAt(progress).sunColor, progress)

    @Test
    fun `the lights grow from black and stay clearly darker than the sun`() {
        for ((red, green, blue) in listOf(Triple(0.9f, 0.3f, 0.1f), Triple(0.1f, 0.1f, 1f), Triple(1f, 1f, 1f), Triple(0f, 0f, 0f))) {
            assertEquals(0f, lightAt(0f, red, green, blue).max(), 0f)
            val strengths = (0..100).map { lightAt(it / 100f, red, green, blue).max() }
            strengths.zipWithNext().forEachIndexed { percent, (now, next) -> assertTrue("$percent %", next >= now) }
            strengths.forEachIndexed { percent, strength ->
                val sun = frameAt(percent / 100f).sunColor.max()
                assertTrue("$percent %: $strength, sun $sun", strength <= CityLandscape.LIGHT_SHARE * sun + 1e-4f)
            }
        }
    }

    @Test
    fun `the shader takes the same limit`() {
        assertTrue(CityLandscape.glsl.contains("const float cityLightShare = ${CityLandscape.LIGHT_SHARE};"))
    }

    /** Compared pixel by pixel with the sky that the city hides, while the sun is still below the edge. */
    @Test
    fun `in the dark a few lights are brighter than the sky`() {
        for (style in LandscapeStyle.entries) {
            val light = city(style)
            fun brightness(light: ScreenLight): List<Int> {
                val pixels = IntArray(WIDTH * HEIGHT).also { ExtendedSunScene(light).fill(it, WIDTH, HEIGHT, 0.35f) }
                return pixels.map { maxOf((it shr 16) and 0xFF, (it shr 8) and 0xFF, it and 0xFF) }
            }
            val sky = brightness(light.copy(extendedEffects = ExtendedEffects()))
            val share = brightness(light).zip(sky).count { (seen, hidden) -> seen > hidden + 2 } / sky.size.toDouble()
            assertTrue("$style: $share", share in 0.001..0.01)
        }
    }

    private companion object {
        const val WIDTH = 270
        const val HEIGHT = 600
    }
}
