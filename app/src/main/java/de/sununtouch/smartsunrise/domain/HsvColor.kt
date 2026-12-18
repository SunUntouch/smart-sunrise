package de.sununtouch.smartsunrise.domain

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * A color as a color wheel sees it. It keeps the hue and saturation even while the color is black, so that
 * the brightness can be lowered completely and raised again without losing the color.
 *
 * @property hue Angle on the wheel in degrees from 0 until 360, clockwise from red.
 * @property saturation 0 in the center of the wheel, 1 at its edge.
 * @property value The brightness from 0 to 1.
 */
data class HsvColor(val hue: Float, val saturation: Float, val value: Float) {

    /** The standard conversion: each 60 degrees of hue, one channel rises or falls between the two others. */
    fun toArgb(): Int {
        val sector = hue / 60f
        val second = 1f - abs(sector % 2f - 1f)
        val (red, green, blue) = when (sector.toInt()) {
            0 -> Triple(1f, second, 0f)
            1 -> Triple(second, 1f, 0f)
            2 -> Triple(0f, 1f, second)
            3 -> Triple(0f, second, 1f)
            4 -> Triple(second, 0f, 1f)
            else -> Triple(1f, 0f, second)
        }
        return OPAQUE or (channel(red) shl 16) or (channel(green) shl 8) or channel(blue)
    }

    private fun channel(hueShare: Float): Int =
        ((1f - saturation + saturation * hueShare) * value * 255f).roundToInt()

    /**
     * The same color with the hue and saturation of the given point on the wheel. A point beyond the edge
     * counts as on the edge, so that a finger can leave the wheel without the color jumping.
     *
     * @param x The distance from the center to the right, in pixels.
     * @param y The distance from the center downwards, in pixels.
     * @param radius The radius of the wheel, in pixels.
     */
    fun atWheelPoint(x: Float, y: Float, radius: Float): HsvColor {
        val degrees = Math.toDegrees(atan2(y, x).toDouble()).toFloat()
        return copy(
            hue = if (degrees < 0f) degrees + 360f else degrees,
            saturation = (hypot(x, y) / radius).coerceAtMost(1f),
        )
    }

    companion object {
        private const val OPAQUE = 0xFF000000.toInt()

        fun fromArgb(argb: Int): HsvColor {
            val red = (argb shr 16 and 0xFF) / 255f
            val green = (argb shr 8 and 0xFF) / 255f
            val blue = (argb and 0xFF) / 255f
            val max = maxOf(red, green, blue)
            val delta = max - minOf(red, green, blue)
            val sector = when {
                delta == 0f -> 0f
                max == red -> ((green - blue) / delta + 6f) % 6f
                max == green -> (blue - red) / delta + 2f
                else -> (red - green) / delta + 4f
            }
            return HsvColor(
                hue = sector * 60f,
                saturation = if (max == 0f) 0f else delta / max,
                value = max,
            )
        }
    }
}
