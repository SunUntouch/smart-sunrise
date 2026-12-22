package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

class SunriseVariatorTest {

    private val day = LocalDate.of(2026, 11, 2)
    private val days = (0L until 60L).map { day.plusDays(it) }

    private fun alarm(light: ScreenLight, repeats: Boolean = true) = Alarm(
        id = 5,
        time = LocalTime.of(7, 0),
        repeatDays = if (repeats) DayOfWeek.entries.toSet() else emptySet(),
        screenLight = light,
    )

    private val rotating = ScreenLight(
        variation = SunriseVariation.ROTATE_EFFECTS,
        rotationEffects = setOf(SunriseEffect.PLASMA, SunriseEffect.MANDELBROT, SunriseEffect.RISING_SUN),
    )
    private val random = ScreenLight(
        variation = SunriseVariation.RANDOM,
        startColor = 0xFF112233.toInt(),
        endColor = 0xFF445566.toInt(),
        fractalQuality = FractalQuality.HIGH,
        brightnessPercent = 37,
        leadMinutes = 21,
    )

    @Test
    fun `without a variation the light stays as set`() {
        val light = ScreenLight()

        assertEquals(light, SunriseVariator.lightFor(alarm(light), day))
    }

    @Test
    fun `an alarm that does not repeat keeps its look`() {
        assertEquals(random, SunriseVariator.lightFor(alarm(random, repeats = false), day))
        assertEquals(rotating, SunriseVariator.lightFor(alarm(rotating, repeats = false), day))
    }

    /** Plays through runs on the given days the way the service stores them. */
    private fun rotationOn(ringDays: List<LocalDate>, light: ScreenLight = rotating): List<SunriseEffect> {
        var current = alarm(light)
        return ringDays.map { ringDay ->
            val effect = SunriseVariator.rotatedEffect(current, ringDay)!!
            current = current.copy(lastRotationEffect = effect, lastRotationDay = ringDay)
            effect
        }
    }

    @Test
    fun `rotating goes through exactly the chosen effects in turn`() {
        val effects = rotationOn(days.take(6))

        assertEquals(rotating.rotationEffects, effects.toSet())
        assertEquals(effects.take(3), effects.drop(3))
    }

    @Test
    fun `two runs in a row always differ, whichever days the alarm rings on`() {
        val irregularDays = listOf(0L, 1L, 3L, 6L, 7L, 9L, 12L, 15L, 18L, 21L).map { day.plusDays(it) }
        val effects = rotationOn(irregularDays)

        effects.zipWithNext().forEach { (first, second) -> assertTrue(first != second) }
    }

    @Test
    fun `a further run on the same day keeps the effect`() {
        val ran = alarm(rotating).copy(lastRotationEffect = SunriseEffect.PLASMA, lastRotationDay = day)

        assertEquals(SunriseEffect.PLASMA, SunriseVariator.rotatedEffect(ran, day))
        assertTrue(SunriseVariator.rotatedEffect(ran, day.plusDays(1)) != SunriseEffect.PLASMA)
    }

    @Test
    fun `a deselected effect is skipped`() {
        val light = rotating.copy(rotationEffects = setOf(SunriseEffect.GRADIENT, SunriseEffect.MANDELBROT))
        val ran = alarm(light).copy(lastRotationEffect = SunriseEffect.RISING_SUN, lastRotationDay = day)

        assertEquals(SunriseEffect.MANDELBROT, SunriseVariator.rotatedEffect(ran, day))
    }

    @Test
    fun `a single chosen effect stays`() {
        val light = rotating.copy(rotationEffects = setOf(SunriseEffect.PLASMA))

        assertEquals(listOf(SunriseEffect.PLASMA, SunriseEffect.PLASMA), rotationOn(days.take(2), light))
    }

    @Test
    fun `rotating without a chosen effect keeps the set one`() {
        val light = rotating.copy(rotationEffects = emptySet(), effect = SunriseEffect.PLASMA)

        assertEquals(SunriseEffect.PLASMA, SunriseVariator.lightFor(alarm(light), day).effect)
    }

    @Test
    fun `rotating changes nothing but the effect`() {
        val result = SunriseVariator.lightFor(alarm(rotating), day)

        assertEquals(rotating.copy(effect = result.effect), result)
    }

    /** A restarted service or a snooze must continue with the same look. */
    @Test
    fun `the same day always gives the same look`() {
        assertEquals(SunriseVariator.lightFor(alarm(random), day), SunriseVariator.lightFor(alarm(random), day))
    }

    @Test
    fun `other days give other looks and every effect the app may pick by itself`() {
        val results = days.map { SunriseVariator.lightFor(alarm(random), it) }

        assertTrue(results.toSet().size > 50)
        assertEquals(SunriseEffect.AUTOMATIC.toSet(), results.map { it.effect }.toSet())
    }

    /**
     * Alarms from before the extended effects go on as they did: written out for every order of last run and choice that
     * has a pitfall, the last value of the old list and an effect that was deselected in between included.
     */
    @Test
    fun `existing rotations keep their order`() {
        val chosen = setOf(SunriseEffect.GRADIENT, SunriseEffect.RISING_SUN, SunriseEffect.PLASMA, SunriseEffect.MANDELBROT)
        fun names(effects: Set<SunriseEffect>, last: SunriseEffect?, runs: Int): List<String> {
            var current = alarm(rotating.copy(rotationEffects = effects)).copy(lastRotationEffect = last, lastRotationDay = day)
            return (1L..runs).map { offset ->
                val effect = SunriseVariator.rotatedEffect(current, day.plusDays(offset))!!
                current = current.copy(lastRotationEffect = effect, lastRotationDay = day.plusDays(offset))
                effect.name
            }
        }

        assertEquals(listOf("GRADIENT", "RISING_SUN", "PLASMA", "MANDELBROT", "GRADIENT"), names(chosen, last = null, runs = 5))
        assertEquals(listOf("MANDELBROT", "GRADIENT"), names(chosen, SunriseEffect.PLASMA, runs = 2))
        assertEquals(
            listOf("LIGHT_PLAY", "GRADIENT", "RISING_SUN"),
            names(chosen + SunriseEffect.LIGHT_PLAY, SunriseEffect.MANDELBROT, runs = 3),
        )
        assertEquals(listOf("GRADIENT"), names(chosen, SunriseEffect.LIGHT_PLAY, runs = 1))
        assertEquals(listOf("LIGHT_PLAY", "PLASMA"), names(setOf(SunriseEffect.PLASMA, SunriseEffect.LIGHT_PLAY), SunriseEffect.PLASMA, runs = 2))
    }

    /** New effects start switched off: an extended effect is never drawn unasked. */
    @Test
    fun `the random look never picks an extended effect`() {
        assertEquals(listOf("GRADIENT", "RISING_SUN", "PLASMA", "MANDELBROT"), SunriseEffect.AUTOMATIC.map { it.name })
        val effects = (0 until 2000).map { SunriseVariator.randomSample(random, seed = it).effect }
        assertTrue(effects.none { it.isExtended })
        assertEquals(SunriseEffect.AUTOMATIC, SunriseEffect.entries.take(SunriseEffect.AUTOMATIC.size))
    }

    /**
     * The looks of existing random alarms stay what they were before the light play came (release 1.1.0): pinned
     * values of a few days.
     */
    @Test
    fun `existing random alarms keep their looks`() {
        val looks = days.take(8).map { SunriseVariator.lightFor(alarm(random), it) }
        assertEquals(PINNED_EFFECTS, looks.map { it.effect.name })
        assertEquals(PINNED_SUN_SIZES, looks.map { it.sunSizePercent })
        assertEquals(PINNED_STYLES, looks.map { it.sunStyle.name })
    }

    @Test
    fun `random keeps quality, brightness, lead time and the switch itself`() {
        days.map { SunriseVariator.lightFor(alarm(random), it) }.forEach {
            assertEquals(FractalQuality.HIGH, it.fractalQuality)
            assertEquals(37, it.brightnessPercent)
            assertEquals(21, it.leadMinutes)
            assertEquals(random.enabled, it.enabled)
        }
    }

    private val monday = LocalDate.of(2026, 11, 2)
    private val perDay = ScreenLight(
        variation = SunriseVariation.PER_DAY,
        effect = SunriseEffect.GRADIENT,
        brightnessPercent = 40,
        leadMinutes = 25,
        dayLooks = mapOf(
            DayOfWeek.MONDAY to ScreenLight(effect = SunriseEffect.PLASMA, startColor = 0xFF010203.toInt(), brightnessPercent = 99),
            DayOfWeek.TUESDAY to ScreenLight(variation = SunriseVariation.RANDOM, startColor = 0xFF040506.toInt()),
        ),
    )

    @Test
    fun `new dice change the look of the same day`() {
        val looks = (1..20).map { seed ->
            SunriseVariator.lightFor(alarm(random.copy(randomSeed = seed)), day)
        }

        assertTrue(looks.map { it.copy(randomSeed = 0) }.toSet().size > 15)
    }

    @Test
    fun `new dice on a single random day change its look`() {
        val tuesday = day.plusDays(1)
        val looks = (1..20).map { seed ->
            val look = ScreenLight(variation = SunriseVariation.RANDOM, randomSeed = seed)
            SunriseVariator.lightFor(alarm(perDay.withLook(listOf(DayOfWeek.TUESDAY), look)), tuesday)
        }

        assertTrue(looks.map { it.copy(randomSeed = 0) }.toSet().size > 15)
    }

    @Test
    fun `every day shows its own look`() {
        val result = SunriseVariator.lightFor(alarm(perDay), monday)

        assertEquals(SunriseEffect.PLASMA, result.effect)
        assertEquals(0xFF010203.toInt(), result.startColor)
    }

    @Test
    fun `brightness and lead time are the same for all days`() {
        val result = SunriseVariator.lightFor(alarm(perDay), monday)

        assertEquals(40, result.brightnessPercent)
        assertEquals(25, result.leadMinutes)
    }

    @Test
    fun `a day without its own look uses the common one`() {
        val wednesday = monday.plusDays(2)

        assertEquals(SunriseEffect.GRADIENT, SunriseVariator.lightFor(alarm(perDay), wednesday).effect)
    }

    @Test
    fun `a single day can be random, and differs from week to week`() {
        val tuesdays = (0L until 20L).map { SunriseVariator.lightFor(alarm(perDay), monday.plusDays(1 + it * 7)) }

        assertTrue(tuesdays.toSet().size > 15)
        assertTrue(tuesdays.all { it.startColor == 0xFF040506.toInt() })
        assertEquals(40, tuesdays.first().brightnessPercent)
    }

    @Test
    fun `a look stored for all days reaches all of them`() {
        val look = ScreenLight(effect = SunriseEffect.MANDELBROT)
        val light = perDay.withLook(DayOfWeek.entries, look)

        DayOfWeek.entries.forEach { assertEquals(SunriseEffect.MANDELBROT, light.lookFor(it).effect) }
    }

    @Test
    fun `an alarm that does not repeat ignores the looks of the days`() {
        assertEquals(perDay, SunriseVariator.lightFor(alarm(perDay, repeats = false), monday))
    }

    @Test
    fun `random keeps the colors unless they are chosen too`() {
        days.map { SunriseVariator.lightFor(alarm(random), it) }.forEach {
            assertEquals(random.startColor, it.startColor)
            assertEquals(random.endColor, it.endColor)
        }
    }

    @Test
    fun `random colors differ from day to day and always fade`() {
        val results = days.map { SunriseVariator.lightFor(alarm(random.copy(randomColors = true)), it) }

        assertTrue(results.map { it.startColor }.toSet().size > 50)
        assertTrue(results.all { it.fadeBetweenColors })
        assertTrue(results.all { (it.startColor ushr 24) == 0xFF && (it.endColor ushr 24) == 0xFF })
    }

    @Test
    fun `random values stay within the ranges of the settings`() {
        days.map { SunriseVariator.lightFor(alarm(random), it) }.forEach {
            assertTrue(it.sunSizePercent in 10..100)
            assertTrue(it.sunSmallSizePercent in 10..it.sunSizePercent)
            assertTrue(it.glowPercent in 0..100)
            assertTrue(it.plasmaSizePercent in 50..200)
            assertTrue(it.plasmaSpeedPercent in 50..200)
            assertTrue(it.fractalRingsPercent in 50..200)
            assertTrue(it.fractalSpeedPercent in 50..200)
            assertTrue(it.fractalStartLevel in 0..MandelbrotZoom.MAX_FIRST_LEVEL)
            assertTrue(it.fractalJumps in 2..MandelbrotZoom.MAX_LEVELS_PER_TARGET)
        }
    }
}

/** What release 1.1.0 draws for the random alarm of the test on its first eight days, before the light play. */
private val PINNED_EFFECTS =
    listOf("GRADIENT", "MANDELBROT", "RISING_SUN", "PLASMA", "RISING_SUN", "PLASMA", "GRADIENT", "MANDELBROT")
private val PINNED_SUN_SIZES = listOf(12, 94, 15, 91, 88, 43, 63, 80)
private val PINNED_STYLES =
    listOf("CLASSIC", "CLASSIC", "CLASSIC", "CLASSIC", "CLASSIC", "CLASSIC", "NATURAL", "NATURAL")
