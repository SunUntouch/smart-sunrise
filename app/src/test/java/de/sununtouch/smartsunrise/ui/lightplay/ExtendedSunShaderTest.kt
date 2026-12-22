package de.sununtouch.smartsunrise.ui.lightplay

import de.sununtouch.smartsunrise.domain.ExtendedEffects
import de.sununtouch.smartsunrise.domain.ExtendedSunScene
import de.sununtouch.smartsunrise.domain.Landscape
import de.sununtouch.smartsunrise.domain.LandscapeStyle
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunScene
import de.sununtouch.smartsunrise.domain.SunStyle
import de.sununtouch.smartsunrise.domain.SunriseEffect
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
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

    private fun withLand(landscape: Landscape, motion: Int = 50) = light.copy(
        extendedEffects = ExtendedEffects(sunLandscape = landscape, sunLandscapeMotionPercent = motion),
    )

    @Test
    fun `without a landscape nothing of it is in the program`() {
        assertNull(ExtendedSunShader.scene(light, seed = 1).ownSource)
        listOf("land", "Land").forEach { assertFalse(it, ExtendedSunShader.source.contains(it)) }
    }

    @Test
    fun `each landscape has a program of its own and gets every uniform`() {
        val sources = (Landscape.AVAILABLE - Landscape.NONE).map { landscape ->
            val scene = ExtendedSunShader.scene(withLand(landscape), seed = 1)
            val source = requireNotNull(scene.ownSource)
            assertEquals("$landscape", 1, source.split("vec3 effect(vec2 uv)").size - 1)
            assertEquals("$landscape", 1, source.split("vec3 land(vec2 p, vec3 color)").size - 1)
            // A uniform nobody sets is 0, and a misspelled one is ignored without an error.
            val declared = Regex("uniform float (\\w+)(?:\\[(\\d+)])?;").findAll(source)
                .associate { it.groupValues[1] to (it.groupValues[2].toIntOrNull() ?: 1) }
            assertEquals("$landscape", declared, scene.written(EffectFrame()).mapValues { it.value.size })
            source
        }
        assertEquals(sources.size, sources.toSet().size)
    }

    @Test
    fun `the settings and the place of the land reach the shader`() {
        val effects = ExtendedEffects(
            sunLandscape = Landscape.SEA,
            sunLandscapeStyle = LandscapeStyle.SILHOUETTE,
            sunLandscapeHeightPercent = 40,
            sunLandscapeHazePercent = 25,
            sunLandscapeMotionPercent = 75,
        )
        fun written(frame: EffectFrame) = ExtendedSunShader.scene(light.copy(extendedEffects = effects), seed = 1).written(frame)

        val upright = written(EffectFrame(1L, 0.6f, 0.5f))
        assertEquals(listOf(1f, 2f), upright.getValue("uLandSize").toList())
        assertEquals(0.8f, upright.getValue("uLandHorizon").single(), 1e-6f)
        assertEquals(0.25f, upright.getValue("uLandHaze").single(), 0f)
        assertEquals(0f, upright.getValue("uLandSoft").single(), 0f)
        assertEquals(0.75f, upright.getValue("uLandMotion").single(), 0f)
        assertEquals(1f, upright.getValue("uLandShow").single(), 0f)
        val simple = SunScene(light).frameAt(0.6f, 1f, 2f)
        assertEquals(2f - simple.sunY, upright.getValue("uLandSun").single(), 1e-5f)

        // On its side the land lies along the long edge, and flat there is none.
        val sideways = written(EffectFrame(1L, 0.6f, 0.5f, 0f, 1f))
        assertEquals(listOf(2f, 1f), sideways.getValue("uLandSize").toList())
        assertEquals(0.4f, sideways.getValue("uLandHorizon").single(), 1e-6f)
        val turnedSimple = SunScene(light).frameAt(0.6f, 2f, 1f)
        assertEquals(1f - turnedSimple.sunY, sideways.getValue("uLandSun").single(), 1e-5f)
        assertEquals(0.25f, written(EffectFrame(1L, 0.6f, 0.5f, 0.75f)).getValue("uLandShow").single(), 0f)
    }

    @Test
    fun `the land stands still without motion and without animations`() {
        val now = 1_797_000_012_345L
        fun motionAndDrift(motion: Int, millis: Long) = ExtendedSunShader.scene(withLand(Landscape.SEA, motion), seed = 1)
            .written(EffectFrame(millis)).let { it.getValue("uLandMotion").single() to it.getValue("uLandDrift").single() }

        assertEquals(0f to 40f, motionAndDrift(motion = 0, now))
        assertEquals(0f to 40f, motionAndDrift(motion = 100, 0L))
        assertEquals(1f, motionAndDrift(motion = 100, now).first, 0f)
    }

    @Test
    fun `the land moves evenly and goes on where it is when its motion is changed`() {
        fun EffectScene.drift(millis: Long) = written(EffectFrame(millis)).getValue("uLandDrift").single()
        val now = 1_797_000_012_345L
        val scene = ExtendedSunShader.scene(withLand(Landscape.SEA, motion = 50), seed = 1)
        repeat(100) { assertTrue(scene.drift(now + it * 60_000L) in 0f..289f) }
        val before = scene.drift(now)
        assertEquals(0.16f, (scene.drift(now + 1_000L) - before).mod(289f), 1e-3f)

        val faster = ExtendedSunShader.scene(withLand(Landscape.SEA, motion = 100), seed = 1).apply { continueFrom(scene) }
        val last = scene.drift(now + 1_000L)
        assertEquals(last, faster.drift(now + 1_000L), 1e-3f)
        assertEquals(0.208f, (faster.drift(now + 2_000L) - last).mod(289f), 1e-3f)
    }

    /** A black first color and a sun that has no size yet must not divide by zero. */
    @Test
    fun `every value is finite`() {
        val looks = listOf(
            light,
            light.copy(startColor = 0, endColor = 0),
            withLand(Landscape.SEA).copy(startColor = 0, endColor = 0),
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
        // With its landscape, which the simple sun draws on the processor.
        val sea = withLand(Landscape.SEA)
        assertEquals(sea.copy(effect = SunriseEffect.RISING_SUN), LightPlaySupport.shownLight(sea, available = false))
    }
}
