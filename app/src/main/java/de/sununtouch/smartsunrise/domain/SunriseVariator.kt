package de.sununtouch.smartsunrise.domain

import java.time.LocalDate
import kotlin.random.Random

/**
 * Decides how the sunrise of a repeating alarm looks on a given day.
 *
 * The result depends on nothing but the alarm and the day, so that a service restarted by the system, or a
 * snooze on the same day, continues with the same look. Only the look changes: the brightness, the lead time
 * and the quality of the fractal stay as set, so that an alarm can neither wake you more harshly than chosen
 * nor start at another time.
 */
object SunriseVariator {

    /** Returns the look of [alarm] on [day]. An alarm without weekdays has only the look it was set to. */
    fun lightFor(alarm: Alarm, day: LocalDate): ScreenLight {
        val light = alarm.screenLight
        if (alarm.repeatDays.isEmpty()) return light
        return when (light.variation) {
            SunriseVariation.NONE -> light
            SunriseVariation.ROTATE_EFFECTS -> light.copy(effect = rotatedEffect(alarm, day) ?: light.effect)
            SunriseVariation.RANDOM -> randomized(light, randomFor(alarm, light, day))
            SunriseVariation.PER_DAY -> {
                val look = light.lookFor(day.dayOfWeek)
                if (look.variation == SunriseVariation.RANDOM) randomized(look, randomFor(alarm, look, day)) else look
            }
        }
    }

    /** A sample of what a random day can look like, for the preview. */
    fun randomSample(light: ScreenLight, seed: Int): ScreenLight = randomized(light, Random(seed))

    /**
     * The alarm and the exact date make every run differ, also on the same weekday of another week. The
     * dice of the alarm are rolled anew when it is switched on or off, and those of a look when its random
     * mode is switched, which changes all coming results. Nothing else changes them, so a snooze keeps the look.
     */
    private fun randomFor(alarm: Alarm, look: ScreenLight, day: LocalDate) = Random(
        alarm.id.hashCode() * SEED_FACTOR + day.toEpochDay() + alarm.screenLight.randomSeed * SEED_FACTOR * SEED_FACTOR +
            look.randomSeed,
    )

    /**
     * Returns the effect that rotation shows on [day], or null if there is nothing to rotate. On the day of
     * the last run it is the same effect again, and on any other day the next chosen one after it. As this
     * goes by what ran last and not by the date, two runs in a row differ as long as two effects are chosen,
     * whichever days the alarm rings on. Effects that were deselected in between simply get skipped.
     */
    fun rotatedEffect(alarm: Alarm, day: LocalDate): SunriseEffect? {
        val chosen = alarm.screenLight.rotationEffects
        val isRotating = alarm.repeatDays.isNotEmpty() && alarm.screenLight.variation == SunriseVariation.ROTATE_EFFECTS
        if (!isRotating || chosen.isEmpty()) return null

        val last = alarm.lastRotationEffect
        if (alarm.lastRotationDay == day && last in chosen) return last
        val all = SunriseEffect.entries
        val start = if (last == null) -1 else last.ordinal
        return (1..all.size).map { all[(start + it) % all.size] }.first { it in chosen }
    }

    private fun randomized(light: ScreenLight, random: Random): ScreenLight {
        val largeSize = random.nextInt(MIN_SUN_SIZE, MAX_SUN_SIZE + 1)
        val varied = light.copy(
            effect = SunriseEffect.entries.random(random),
            sunStyle = SunStyle.entries.random(random),
            sunDirection = SunDirection.entries.random(random),
            sunSizeMode = SunSizeMode.entries.random(random),
            sunSizePercent = largeSize,
            sunSmallSizePercent = random.nextInt(MIN_SUN_SIZE, largeSize + 1),
            glowPercent = random.nextInt(0, 101),
            plasmaSizePercent = random.nextInt(MIN_PERCENT, MAX_PERCENT + 1),
            plasmaSpeedPercent = random.nextInt(MIN_PERCENT, MAX_PERCENT + 1),
            fractalRingsPercent = random.nextInt(MIN_PERCENT, MAX_PERCENT + 1),
            fractalSpeedPercent = random.nextInt(MIN_PERCENT, MAX_PERCENT + 1),
            fractalStartLevel = random.nextInt(0, MandelbrotZoom.MAX_FIRST_LEVEL + 1),
            fractalJumps = random.nextInt(2, MandelbrotZoom.MAX_LEVELS_PER_TARGET + 1),
            fractalRotation = random.nextBoolean(),
        )
        val colored = if (light.randomColors) {
            varied.copy(startColor = randomColor(random), endColor = randomColor(random), fadeBetweenColors = true)
        } else {
            varied
        }
        // Drawn last, so that the draws before it stay as they were before the light play came. The pulse is not
        // varied: it follows the sound, which the user chose to see or not.
        return colored.copy(lightPlayStyle = LightPlayStyle.entries.random(random))
    }

    /** Clear colors only, as a gray or nearly black sunrise would hardly be one. */
    private fun randomColor(random: Random): Int = HsvColor(
        hue = random.nextFloat() * FULL_CIRCLE,
        saturation = MIN_COLOR_PART + random.nextFloat() * (1f - MIN_COLOR_PART),
        value = MIN_COLOR_PART + random.nextFloat() * (1f - MIN_COLOR_PART),
    ).toArgb()

    private const val SEED_FACTOR = 31L
    private const val MIN_SUN_SIZE = 10
    private const val MAX_SUN_SIZE = 100
    private const val MIN_PERCENT = 50

    /** Also the limit of the fractal speed, whose setting goes further but is too hectic to wake up to. */
    private const val MAX_PERCENT = 200
    private const val FULL_CIRCLE = 360f
    private const val MIN_COLOR_PART = 0.6f
}
