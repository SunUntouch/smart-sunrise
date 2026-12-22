package de.sununtouch.smartsunrise.ui.lightplay

import de.sununtouch.smartsunrise.domain.ExtendedEffects
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseEffect
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sources of the extended effects and what is set in them; whether they compile is checked on a device. */
class EffectShaderTest {

    /** Remembers what a scene sets. */
    private class Recorder : UniformWriter {
        val values = LinkedHashMap<String, FloatArray>()

        override fun float(name: String, value: Float) {
            values[name] = floatArrayOf(value)
        }

        override fun floats(name: String, values: FloatArray) {
            this.values[name] = values.copyOf()
        }

        override fun vectors(name: String, values: FloatArray) = floats(name, values)
    }

    private fun String.count(part: String) = windowed(part.length).count { it == part }

    private fun written(light: ScreenLight, seed: Int = 1, timeMillis: Long = 0L): Map<String, FloatArray> {
        val shader = requireNotNull(EffectShader.of(light.effect))
        return Recorder().also { shader.scene(light, seed).write(EffectFrame(timeMillis), it) }.values
    }

    private val shaders = SunriseEffect.EXTENDED.filter { it != SunriseEffect.LIGHT_PLAY }

    @Test
    fun `every extended effect but the light play has a shader that keeps to the contract`() {
        shaders.forEach { effect ->
            val source = requireNotNull(EffectShader.of(effect)) { "$effect has no shader" }.source
            assertEquals("$effect", 1, source.count("vec3 effect(vec2 uv)"))
            assertFalse("$effect has no main of its own", source.contains("main("))
            assertFalse("$effect uses a hash that fails on Adreno", source.contains("43758"))
            assertFalse("$effect uses integers that fail on Adreno", source.contains("uint"))

            val program = EffectShader.program(source)
            assertTrue(program.startsWith("#version 300 es\n"))
            assertEquals("$effect", 1, program.count("void main()"))
        }
    }

    /** A uniform nobody sets is 0, and a misspelled one is ignored without an error. */
    @Test
    fun `every scene sets exactly the uniforms its shader declares`() {
        shaders.forEach { effect ->
            val declared = Regex("uniform (float|vec4) (\\w+)(?:\\[(\\d+)])?;").findAll(requireNotNull(EffectShader.of(effect)).source)
                .associate { it.groupValues[2] to (it.groupValues[3].toIntOrNull() ?: 1) * if (it.groupValues[1] == "vec4") 4 else 1 }
            assertEquals("$effect", declared, written(ScreenLight(effect = effect)).mapValues { it.value.size })
        }
    }

    @Test
    fun `the plasma passes on its settings`() {
        val light = ScreenLight(effect = SunriseEffect.PLASMA_EXTENDED, extendedEffects = ExtendedEffects(plasmaSwirlPercent = 25))
        val normal = written(light)
        val large = written(light.copy(plasmaSizePercent = 200))

        assertEquals(0.25f, normal.getValue("uPlasmaSwirl").single(), 0f)
        assertEquals(normal.getValue("uPlasmaScale").single() / 2, large.getValue("uPlasmaScale").single(), 1e-4f)
    }

    @Test
    fun `the plasma phases stay within one turn and repeat without a jump`() {
        val light = ScreenLight(effect = SunriseEffect.PLASMA_EXTENDED, plasmaSpeedPercent = 200)
        val now = 1_797_000_000_000L
        val phases = written(light, seed = 5, timeMillis = now).getValue("uPlasmaPhases")

        assertTrue(phases.all { it in 0f..6.2832f })
        assertArrayEquals(phases, written(light, seed = 5, timeMillis = now + 300_000L).getValue("uPlasmaPhases"), 0f)
        assertFalse(phases.contentEquals(written(light, seed = 5, timeMillis = now + 1_000L).getValue("uPlasmaPhases")))
        assertFalse(phases.contentEquals(written(light, seed = 6, timeMillis = now).getValue("uPlasmaPhases")))
    }

    private val gradient = ScreenLight(effect = SunriseEffect.GRADIENT_EXTENDED)

    @Test
    fun `the gradient passes on its settings`() {
        val thick = written(gradient.copy(extendedEffects = ExtendedEffects(gradientCloudsPercent = 100)))
        val clear = written(gradient.copy(extendedEffects = ExtendedEffects(gradientCloudsPercent = 0), fadeBetweenColors = false))

        assertEquals(0.5f, thick.getValue("uGradientDepth").single(), 0f)
        assertEquals(1f, thick.getValue("uGradientFade").single(), 0f)
        assertEquals(0f, clear.getValue("uGradientDepth").single(), 0f)
        assertEquals(0f, clear.getValue("uGradientFade").single(), 0f)
    }

    @Test
    fun `the clouds of the gradient drift slowly and stay where the noise is exact`() {
        val now = 1_797_000_000_000L
        val fast = gradient.copy(extendedEffects = ExtendedEffects(gradientCloudSpeedPercent = 200))
        fun offsets(light: ScreenLight, seed: Int, millis: Long) =
            written(light, seed, now + millis).getValue("uGradientOffsets")
        // Over the place where the noise starts anew, the short way round.
        fun way(light: ScreenLight, millis: Long): List<Float> = offsets(light, 5, 0).zip(offsets(light, 5, millis).toList()) { from, to ->
            (to - from + 1.5f * 289f).mod(289f) - 289f / 2
        }

        repeat(50) { hour ->
            assertTrue(offsets(gradient, seed = 5, millis = hour * 3_600_000L).all { it in 0f..289f })
        }
        assertTrue(way(gradient, 1_000L).all { kotlin.math.abs(it) < 0.1f })
        assertFalse(way(gradient, 1_000L).all { it == 0f })
        way(gradient, 60_000L).zip(way(fast, 60_000L)).forEach { (normal, doubled) -> assertEquals(2 * normal, doubled, 1e-3f) }
        assertFalse(offsets(gradient, 5, 0).contentEquals(offsets(gradient, 6, 0)))
    }

    @Test
    fun `the fractal goes on where it is when a setting changes, and starts over with a new seed`() {
        val light = ScreenLight(effect = SunriseEffect.MANDELBROT_EXTENDED)
        val scene = MandelbrotShader.scene(light, seed = 1)
        fun width(scene: EffectScene, timeMillis: Long) =
            Recorder().also { scene.write(EffectFrame(timeMillis), it) }.values.getValue("uFractalWidth").single()
        (0L..10_000L step 500L).forEach { width(scene, it) }

        val changed = MandelbrotShader.scene(light.copy(startColor = 0), seed = 1).apply { continueFrom(scene) }
        val reseeded = MandelbrotShader.scene(light, seed = 2).apply { continueFrom(scene) }

        assertEquals(width(scene, 10_000L), width(changed, 10_000L), 0f)
        assertTrue(width(reseeded, 10_000L) > width(changed, 10_000L))
    }

    @Test
    fun `a setting out of range in the database does not end in an endless size`() {
        val scale = written(ScreenLight(effect = SunriseEffect.PLASMA_EXTENDED, plasmaSizePercent = 0)).getValue("uPlasmaScale")

        assertNotNull(scale)
        assertTrue(scale.single().isFinite())
    }
}
