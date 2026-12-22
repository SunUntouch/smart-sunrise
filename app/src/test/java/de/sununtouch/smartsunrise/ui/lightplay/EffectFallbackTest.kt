package de.sununtouch.smartsunrise.ui.lightplay

import de.sununtouch.smartsunrise.domain.ExtendedEffects
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseEffect
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** What falls back when a shader does not compile or the driver fails. A string stands for a built program here. */
class EffectFallbackTest {

    /** Refuses what a real compiler refuses because of the `#error` that [EffectPrograms.brokenEffect] adds. */
    private val built = mutableListOf<String>()
    private val programs = EffectPrograms { source ->
        check("#error" !in source) { "compile failed" }
        source.also { built += it }
    }

    @After
    fun repair() {
        EffectPrograms.brokenEffect = null
    }

    @Test
    fun `a program is built once per context`() {
        repeat(3) { programs.of(SunriseEffect.PLASMA_EXTENDED, "key") { "source" } }
        assertEquals(listOf("source"), built)

        programs.clear()
        programs.of(SunriseEffect.PLASMA_EXTENDED, "key") { "source" }
        assertEquals(2, built.size)
    }

    @Test
    fun `a compile error takes only its own effect`() {
        EffectPrograms.brokenEffect = SunriseEffect.PLASMA_EXTENDED

        val error = assertThrows(EffectShaderException::class.java) {
            programs.of(SunriseEffect.PLASMA_EXTENDED, "plasma") { "plasma" }
        }
        programs.of(SunriseEffect.LIGHT_PLAY, "rays") { "rays" }
        val failures = DrawingFailures().with(error)

        assertEquals("compile failed", error.cause?.message)
        assertTrue(failures.affect(SunriseEffect.PLASMA_EXTENDED))
        assertFalse(failures.affect(SunriseEffect.LIGHT_PLAY))
    }

    @Test
    fun `failures of several shaders add up`() {
        val failures = SunriseEffect.EXTENDED.fold(DrawingFailures()) { all, effect ->
            all.with(EffectShaderException(effect, IllegalStateException()))
        }

        assertTrue(SunriseEffect.EXTENDED.all { failures.affect(it) })
    }

    @Test
    fun `a failure of the driver takes every extended effect and no simple one`() {
        val failures = DrawingFailures().with(IllegalStateException("eglCreateContext failed"))

        assertTrue(SunriseEffect.EXTENDED.all { failures.affect(it) })
        assertFalse(SunriseEffect.SIMPLE.any { failures.affect(it) })
    }

    @Test
    fun `an effect that cannot be drawn shows its simple variant with the same settings`() {
        val light = ScreenLight(
            effect = SunriseEffect.PLASMA_EXTENDED,
            plasmaSizePercent = 150,
            extendedEffects = ExtendedEffects(lastSimpleEffect = SunriseEffect.GRADIENT),
        )

        assertEquals(light, LightPlaySupport.shownLight(light, available = true))
        assertEquals(light.copy(effect = SunriseEffect.PLASMA), LightPlaySupport.shownLight(light, available = false))
        assertEquals(
            SunriseEffect.GRADIENT,
            LightPlaySupport.shownLight(light.copy(effect = SunriseEffect.GRADIENT_EXTENDED), available = false).effect,
        )
        assertEquals(
            SunriseEffect.PLASMA,
            LightPlaySupport.shownLight(light.copy(effect = SunriseEffect.LIGHT_PLAY), available = false).effect,
        )
    }
}
