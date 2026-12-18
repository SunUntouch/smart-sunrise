package de.sununtouch.smartsunrise.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A color of the sky at a share of the distance from the sun to the end of the glow. */
data class SkyStop(val fraction: Float, val color: Int)

/**
 * One moment of the rising sun, in the coordinates of the drawing area.
 *
 * @property sunX Center of the sun.
 * @property sunY Center of the sun.
 * @property sunRadius Radius of the disc.
 * @property glowRadius Distance from the center of the sun at which the sky reaches its last stop.
 * @property sky The sky from the sun outwards, in order of their fraction.
 */
data class SunFrame(
    val sunX: Float,
    val sunY: Float,
    val sunRadius: Float,
    val glowRadius: Float,
    val sunColor: Int,
    val sky: List<SkyStop>,
)

/**
 * Computes the rising sun. It only uses the colors and sizes of [light], so the alarm screen and the
 * previews in the editor always look the same.
 *
 * It follows a real sunrise. At first there is hardly any light, and the first color glows close to
 * the horizon. Light then spreads across the sky from the sun outwards, while the first color fades,
 * until the sky has the second color with only a hint of the first one left around the sun.
 *
 * [SunStyle.CLASSIC] is simpler and more contrasting instead. The first color stays around a warm white
 * sun up to the end, and on a phone lying flat the sun grows out of nothing.
 */
class SunScene(private val light: ScreenLight) {

    private val dawnColor = light.startColor
    private val dayColor = if (light.fadeBetweenColors) light.endColor else light.startColor

    /**
     * @param progress Course of the sunrise in the range 0.0..1.0.
     * @param flatness From 0.0 for a sun moving in from an edge to 1.0 for a phone lying flat, where
     * the sun stays in the middle of the screen. Values between allow a soft change.
     */
    fun frameAt(progress: Float, width: Float, height: Float, flatness: Float = 0f): SunFrame {
        val shortSide = min(width, height)
        val radius = shortSide * sizePercentAt(progress) / 100f * MAX_SUN_RADIUS_OF_SHORT_SIDE
        val largestRadius = shortSide * max(light.sunSizePercent, light.sunSmallSizePercent) / 100f *
            MAX_SUN_RADIUS_OF_SHORT_SIDE

        // It starts fully outside of the edge, whatever size the sun reaches later on.
        val movingY = when (light.sunDirection) {
            SunDirection.FROM_BOTTOM -> lerp(height + largestRadius, height * RISEN_HEIGHT_FRACTION, progress)
            SunDirection.FROM_TOP -> lerp(-largestRadius, height * (1 - RISEN_HEIGHT_FRACTION), progress)
        }
        val glowFactor = lerp(MIN_GLOW_FACTOR, MAX_GLOW_FACTOR, light.glowPercent / 100f)
        val isClassic = light.sunStyle == SunStyle.CLASSIC

        return SunFrame(
            sunX = width / 2,
            sunY = lerp(movingY, height / 2, flatness),
            sunRadius = if (isClassic) lerp(radius, radius * progress, flatness) else radius,
            glowRadius = largestRadius + shortSide * glowFactor,
            sunColor = if (isClassic) classicSunColorAt(progress) else sunColorAt(progress),
            sky = if (isClassic) classicSkyAt(progress) else skyAt(progress),
        )
    }

    private fun classicSunColorAt(progress: Float): Int =
        blend(blend(BLACK, dawnColor, progress), WARM_WHITE, progress)

    private fun classicSkyAt(progress: Float): List<SkyStop> = listOf(
        SkyStop(0f, blend(BLACK, dawnColor, progress)),
        SkyStop(1f, blend(BLACK, dayColor, progress * progress)),
    )

    /** Returns the color of the sky at a point, for choosing a readable text color there. */
    fun skyColorAt(frame: SunFrame, x: Float, y: Float): Int {
        val dx = x - frame.sunX
        val dy = y - frame.sunY
        val fraction = (sqrt(dx * dx + dy * dy) / frame.glowRadius).coerceIn(0f, 1f)

        val outer = frame.sky.first { it.fraction >= fraction }
        val inner = frame.sky.last { it.fraction <= fraction }
        if (outer === inner) return inner.color
        return blend(inner.color, outer.color, (fraction - inner.fraction) / (outer.fraction - inner.fraction))
    }

    private fun sizePercentAt(progress: Float): Float {
        val large = light.sunSizePercent.toFloat()
        val small = min(light.sunSmallSizePercent, light.sunSizePercent).toFloat()
        return when (light.sunSizeMode) {
            SunSizeMode.CONSTANT -> large
            SunSizeMode.GROWING -> lerp(small, large, progress)
            SunSizeMode.SHRINKING -> lerp(large, small, progress)
        }
    }

    /**
     * The sun is made of both colors. It moves from a dark version with more of the first color to a
     * light version with more of the second one.
     */
    private fun sunColorAt(progress: Float): Int {
        val base = blend(dawnColor, dayColor, progress)
        return if (progress < SUN_FULL_COLOR_PROGRESS) {
            val darkness = (1 - progress / SUN_FULL_COLOR_PROGRESS) * SUN_START_DARKNESS
            blend(base, BLACK, darkness)
        } else {
            val lightness = (progress - SUN_FULL_COLOR_PROGRESS) / (1 - SUN_FULL_COLOR_PROGRESS) * SUN_END_LIGHTNESS
            blend(base, WHITE, lightness)
        }
    }

    private fun skyAt(progress: Float): List<SkyStop> {
        val dawnShare = lerp(DAWN_SHARE_AT_START, DAWN_SHARE_AT_END, progress)
        val sunColor = sunColorAt(progress)
        return SKY_LAYERS.map { layer ->
            val sky = blend(dayColor, dawnColor, dawnShare * layer.dawnWeight)
            // The light of the sun itself makes the glow visible, and with it the width of the transition.
            val color = blend(sky, sunColor, layer.sunWeight)
            SkyStop(layer.fraction, blend(BLACK, color, progress.pow(layer.lightDelay)))
        }
    }

    private fun lerp(from: Float, to: Float, fraction: Float) = from + (to - from) * fraction

    private fun blend(from: Int, to: Int, fraction: Float): Int {
        fun channel(shift: Int): Int {
            val start = (from ushr shift) and 0xFF
            val end = (to ushr shift) and 0xFF
            return (start + (end - start) * fraction).roundToInt() shl shift
        }
        return (0xFF shl 24) or channel(16) or channel(8) or channel(0)
    }

    /**
     * @property dawnWeight How much of the first color this layer takes on, the closer to the sun the more.
     * @property lightDelay How late the light arrives as an exponent of the progress, higher is later.
     * @property sunWeight How much of the color of the sun this layer takes on.
     */
    private class SkyLayer(val fraction: Float, val dawnWeight: Float, val lightDelay: Float, val sunWeight: Float)

    private companion object {
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val WARM_WHITE = 0xFFFFF3D6.toInt()

        val SKY_LAYERS = listOf(
            SkyLayer(fraction = 0f, dawnWeight = 1f, lightDelay = 0.7f, sunWeight = 0.8f),
            SkyLayer(fraction = 0.3f, dawnWeight = 0.7f, lightDelay = 1f, sunWeight = 0.5f),
            SkyLayer(fraction = 0.65f, dawnWeight = 0.3f, lightDelay = 1.4f, sunWeight = 0.15f),
            SkyLayer(fraction = 1f, dawnWeight = 0f, lightDelay = 1.9f, sunWeight = 0f),
        )

        /** How much the first color shows at the sun. It ends as a mere hint. */
        const val DAWN_SHARE_AT_START = 0.9f
        const val DAWN_SHARE_AT_END = 0.12f

        const val SUN_START_DARKNESS = 0.75f
        const val SUN_FULL_COLOR_PROGRESS = 0.45f
        const val SUN_END_LIGHTNESS = 0.8f

        /** At the end the sun stands away from the middle, on the side it came from. */
        const val RISEN_HEIGHT_FRACTION = 0.6f
        const val MAX_SUN_RADIUS_OF_SHORT_SIDE = 0.45f
        const val MIN_GLOW_FACTOR = 0.1f
        const val MAX_GLOW_FACTOR = 1.6f
    }
}
