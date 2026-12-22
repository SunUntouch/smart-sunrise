package de.sununtouch.smartsunrise.ui.lightplay

import de.sununtouch.smartsunrise.domain.ExtendedEffects
import de.sununtouch.smartsunrise.domain.ExtendedSunScene
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunStyle
import de.sununtouch.smartsunrise.domain.SunriseEffect
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the extended sun sets in its shader, and its fallback; the picture itself is in `ExtendedSunSceneTest`. */
class ExtendedSunShaderTest {

    private val light = ScreenLight(effect = SunriseEffect.RISING_SUN_EXTENDED)

    private class Recorder : UniformWriter {
        val values = HashMap<String, FloatArray>()

        override fun float(name: String, value: Float) {
            values[name] = floatArrayOf(value)
        }

        override fun floats(name: String, values: FloatArray) {
            this.values[name] = values
        }

        override fun vectors(name: String, values: FloatArray) {
            this.values[name] = values
        }
    }

    private fun EffectScene.written(frame: EffectFrame) = Recorder().also { write(frame, it) }.values

    @After
    fun repair() {
        EffectPrograms.brokenEffect = null
    }

    @Test
    fun `the settings reach the shader`() {
        val effects = ExtendedEffects(sunRaysPercent = 25, sunShimmerPercent = 49, sunGlowPercent = 50)
        val written = ExtendedSunShader.scene(light.copy(extendedEffects = effects), seed = 1).written(EffectFrame())

        assertEquals(0.25f, written.getValue("uSunRays").single(), 0f)
        assertEquals(0.7f, written.getValue("uSunShimmer").single(), 1e-6f)
        assertEquals(0.5f, written.getValue("uSunGlow").single(), 0f)
    }

    @Test
    fun `progress, shape and pose reach the shader`() {
        listOf(EffectFrame(1L, 0.6f, 0.45f), EffectFrame(1L, 0.6f, 2.2f, 0.5f), EffectFrame(1L, 0.6f, 0.45f, 0f, 1.5f)).forEach {
            val written = ExtendedSunShader.scene(light, seed = 1).written(it)
            val expected = ExtendedSunScene(light).frameAt(it.progress, it.aspect, it.flatness, it.quarterTurns)

            assertArrayEquals(expected.sun, written.getValue("uSunDisc"), 0f)
            assertArrayEquals(expected.up, written.getValue("uSunUp"), 0f)
            assertArrayEquals(expected.sky, written.getValue("uSunSky"), 0f)
        }
    }

    @Test
    fun `the sun is only worked out again when something moves it`() {
        val scene = ExtendedSunShader.scene(light, seed = 1)
        val frame = EffectFrame(timeMillis = 0L, progress = 0.5f, aspect = 0.5f)
        val first = scene.written(frame).getValue("uSunSky")

        assertSame(first, scene.written(frame.also { it.timeMillis = 40L }).getValue("uSunSky"))
        assertNotSame(first, scene.written(frame.also { it.quarterTurns = 0.1f }).getValue("uSunSky"))
        assertNotSame(
            scene.written(frame).getValue("uSunSky"),
            scene.written(frame.also { it.flatness = 0.1f }).getValue("uSunSky"),
        )
    }

    /** A black first color and a sun that has no size yet must not divide by zero. */
    @Test
    fun `every value is finite`() {
        val looks = listOf(
            light,
            light.copy(startColor = 0, endColor = 0),
            light.copy(sunStyle = SunStyle.CLASSIC, glowPercent = 0, sunSizePercent = 10, sunSmallSizePercent = 10),
        )
        looks.forEach { look ->
            listOf(0f, 1f).forEach { flatness ->
                ExtendedSunShader.scene(look, seed = 1).written(EffectFrame(0L, 0f, 0.45f, flatness)).forEach { (name, values) ->
                    assertTrue(name, values.all { it.isFinite() })
                }
            }
        }
    }

    @Test
    fun `a broken shader shows the simple sun with the same settings and leaves the other effects alone`() {
        EffectPrograms.brokenEffect = SunriseEffect.RISING_SUN_EXTENDED
        val programs = EffectPrograms { source -> source.also { check("#error" !in it) { "compile failed" } } }

        val error = assertThrows(EffectShaderException::class.java) {
            programs.of(SunriseEffect.RISING_SUN_EXTENDED, "sun") { ExtendedSunShader.source }
        }
        val failures = DrawingFailures().with(error)

        assertTrue(failures.affect(SunriseEffect.RISING_SUN_EXTENDED))
        assertFalse(failures.affect(SunriseEffect.PLASMA_EXTENDED))
        assertEquals(light.copy(effect = SunriseEffect.RISING_SUN), LightPlaySupport.shownLight(light, available = false))
    }
}
