package de.sununtouch.smartsunrise.domain.landscape

import de.sununtouch.smartsunrise.domain.ExtendedSunFrame
import de.sununtouch.smartsunrise.domain.ExtendedSunScene
import de.sununtouch.smartsunrise.domain.LandscapeStyle
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseEffect

/**
 * The landscape of one alarm in front of its [sun]: what the shader of the extended sun needs to know, and the painter for
 * stills and for the simple sun.
 */
internal class LandscapeScene private constructor(
    private val light: ScreenLight,
    private val sun: ExtendedSunScene,
    private val scenery: LandscapeScenery,
) {
    private val settings = light.extendedEffects

    /** The GLSL of the landscape alone, see [LandscapeScenery.glsl]. */
    val glsl: String = scenery.glsl

    /** The height of the landscape as a share of the height of the screen. */
    val heightShare: Float = settings.sunLandscapeHeightPercent / 100f

    /** The settings as the shader takes them: from 0 to 1, with 1 for the style [LandscapeStyle.HAZE]. */
    val haze: Float = settings.sunLandscapeHazePercent / 100f
    val soft: Float = if (settings.sunLandscapeStyle == LandscapeStyle.HAZE) 1f else 0f
    val motion: Float = settings.sunLandscapeMotionPercent / 100f

    /** How far the drift goes on per second: more motion is also a little faster. */
    val driftPerSecond: Double = DRIFT_PER_SECOND * (0.7 + 0.6 * motion)

    /** Draws the land without motion at the moment of [frame], in pixels of the size [pixel]. */
    fun painter(frame: ExtendedSunFrame, progress: Float, pixel: Float): LandscapePainter =
        scenery.painter(LandscapeLight(light, this, sun, frame, progress, pixel))

    companion object {
        /** Where the drift starts over, as the noise repeats there. At medium motion that is after half an hour. */
        const val DRIFT_LOOP = 289.0

        private const val DRIFT_PER_SECOND = 0.16

        /** The landscape of [light] in front of [sun], or null for none. */
        fun of(light: ScreenLight, sun: ExtendedSunScene): LandscapeScene? {
            if (light.effect.simpleVariant != SunriseEffect.RISING_SUN) return null
            return LandscapeScenery.of(light.extendedEffects.sunLandscape)?.let { LandscapeScene(light, sun, it) }
        }
    }
}
