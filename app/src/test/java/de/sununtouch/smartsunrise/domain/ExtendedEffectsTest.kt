package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which effects are extended, how both variants belong together, and what switching between them keeps. */
class ExtendedEffectsTest {

    /** The database stores the names and the rotation follows the order, so neither may change; new ones go at the end. */
    @Test
    fun `the effects keep their names and order`() {
        assertEquals(
            listOf(
                "GRADIENT", "RISING_SUN", "PLASMA", "MANDELBROT", "LIGHT_PLAY",
                "PLASMA_EXTENDED", "RISING_SUN_EXTENDED", "MANDELBROT_EXTENDED", "GRADIENT_EXTENDED",
            ),
            SunriseEffect.entries.map { it.name },
        )
    }

    @Test
    fun `every effect is in exactly one of the two lists`() {
        assertEquals(SunriseEffect.entries.toSet(), (SunriseEffect.SIMPLE + SunriseEffect.EXTENDED).toSet())
        assertEquals(SunriseEffect.entries.size, SunriseEffect.SIMPLE.size + SunriseEffect.EXTENDED.size)
        assertTrue(SunriseEffect.EXTENDED.all { it.isExtended })
        assertFalse(SunriseEffect.SIMPLE.any { it.isExtended })
    }

    @Test
    fun `the variants of an effect lead to each other`() {
        SunriseEffect.EXTENDED.forEach { extended ->
            assertEquals(extended, extended.extendedVariant)
            extended.simpleVariant?.let { assertEquals(extended, it.extendedVariant) }
        }
        SunriseEffect.SIMPLE.forEach { assertEquals(it, it.simpleVariant) }
        assertEquals(SunriseEffect.PLASMA_EXTENDED, SunriseEffect.PLASMA.extendedVariant)
        assertEquals(SunriseEffect.RISING_SUN_EXTENDED, SunriseEffect.RISING_SUN.extendedVariant)
        assertEquals(SunriseEffect.MANDELBROT_EXTENDED, SunriseEffect.MANDELBROT.extendedVariant)
        assertEquals(SunriseEffect.GRADIENT_EXTENDED, SunriseEffect.GRADIENT.extendedVariant)
        assertNull("the light play has no simple variant", SunriseEffect.LIGHT_PLAY.simpleVariant)
    }

    @Test
    fun `the fallback is always a simple effect, the same one where there is one`() {
        assertTrue(SunriseEffect.entries.none { it.fallback.isExtended })
        assertEquals(SunriseEffect.PLASMA, SunriseEffect.PLASMA_EXTENDED.fallback)
        assertEquals(SunriseEffect.MANDELBROT, SunriseEffect.MANDELBROT_EXTENDED.fallback)
        assertEquals(SunriseEffect.GRADIENT, SunriseEffect.GRADIENT_EXTENDED.fallback)
        assertEquals(SunriseEffect.PLASMA, SunriseEffect.LIGHT_PLAY.fallback)
        SunriseEffect.SIMPLE.forEach { assertEquals(it, it.fallback) }
    }

    @Test
    fun `switching the variant keeps the effect and every setting`() {
        val light = ScreenLight(
            effect = SunriseEffect.PLASMA,
            plasmaSizePercent = 150,
            lightPlayPulse = LightPlayPulse.STRONG,
            extendedEffects = ExtendedEffects(plasmaSwirlPercent = 77),
        )
        val extended = light.withVariant(isExtended = true)

        assertEquals(SunriseEffect.PLASMA_EXTENDED, extended.effect)
        assertEquals(light, extended.withVariant(isExtended = false))
        assertEquals(extended, extended.withVariant(isExtended = true))
    }

    @Test
    fun `every simple effect has an extended variant, which the switch leads to`() {
        SunriseEffect.SIMPLE.forEach { effect ->
            val extended = ScreenLight(effect = effect).withVariant(isExtended = true).effect
            assertTrue(extended.isExtended)
            assertEquals(effect, extended.simpleVariant)
        }
    }

    @Test
    fun `a look at the extended effects and back changes nothing`() {
        SunriseEffect.SIMPLE.forEach { effect ->
            val light = ScreenLight(effect = effect)
            assertEquals(effect, light.withVariant(isExtended = true).withVariant(isExtended = false).effect)
        }
    }

    @Test
    fun `the way back from the light play leads to the last chosen simple effect`() {
        val light = ScreenLight(effect = SunriseEffect.RISING_SUN).withEffect(SunriseEffect.PLASMA)
            .withEffect(SunriseEffect.MANDELBROT)
            .withVariant(isExtended = true)
            .withEffect(SunriseEffect.PLASMA_EXTENDED)
            .withEffect(SunriseEffect.LIGHT_PLAY)

        assertEquals(SunriseEffect.MANDELBROT, light.withVariant(isExtended = false).effect)
    }

    /** An alarm from before the extended effects knows no simple effect to go back to. */
    @Test
    fun `without a chosen simple effect the way back leads to the plasma`() {
        val light = ScreenLight(effect = SunriseEffect.LIGHT_PLAY)

        assertEquals(SunriseEffect.PLASMA, light.withVariant(isExtended = false).effect)
    }
}
