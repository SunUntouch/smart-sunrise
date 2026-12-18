package de.sununtouch.smartsunrise.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The shades of one color by their perceived lightness, from 0 for black to 100 for white. As this is
 * measured instead of derived from the color values, equal tones have equal contrast also for colors as
 * different as yellow and blue. Tones at least 50 apart reach a contrast of 4.5 to 1, which the theme relies on.
 */
class TonalPalette(private val hue: Float, private val saturation: Float) {

    /** Finds the shade of this color with the given perceived lightness, by searching its HSL lightness. */
    fun tone(tone: Int): Int {
        if (tone <= 0) return BLACK
        if (tone >= 100) return WHITE
        val target = luminanceOfTone(tone)
        var low = 0f
        var high = 1f
        repeat(SEARCH_STEPS) {
            val middle = (low + high) / 2
            if (luminance(fromHsl(hue, saturation, middle)) < target) low = middle else high = middle
        }
        return fromHsl(hue, saturation, (low + high) / 2)
    }

    /** The palettes that a theme is made of, all derived from one color. */
    class Set(seed: Int) {
        private val hue: Float
        private val saturation: Float

        init {
            val red = (seed shr 16 and 0xFF) / 255f
            val green = (seed shr 8 and 0xFF) / 255f
            val blue = (seed and 0xFF) / 255f
            val highest = max(max(red, green), blue)
            val lowest = min(min(red, green), blue)
            val delta = highest - lowest
            val sector = when {
                delta == 0f -> 0f
                highest == red -> ((green - blue) / delta + 6f) % 6f
                highest == green -> (blue - red) / delta + 2f
                else -> (red - green) / delta + 4f
            }
            val lightness = (highest + lowest) / 2
            hue = sector * 60f
            saturation = if (delta == 0f) 0f else delta / (1f - abs(2 * lightness - 1f))
        }

        val primary = TonalPalette(hue, saturation)
        val secondary = TonalPalette(hue, saturation * SECONDARY_SATURATION)
        val tertiary = TonalPalette((hue + TERTIARY_HUE_SHIFT) % 360f, saturation * TERTIARY_SATURATION)
        val neutral = TonalPalette(hue, saturation * NEUTRAL_SATURATION)
        val neutralVariant = TonalPalette(hue, saturation * NEUTRAL_VARIANT_SATURATION)
    }

    private companion object {
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val SEARCH_STEPS = 24
        const val SECONDARY_SATURATION = 0.35f
        const val TERTIARY_SATURATION = 0.5f
        const val TERTIARY_HUE_SHIFT = 60f

        /** High for a neutral, as very light and very dark shades show little of their color anyway. */
        const val NEUTRAL_SATURATION = 0.5f
        const val NEUTRAL_VARIANT_SATURATION = 0.6f

        fun luminance(color: Int) = (ReadableColor.contrast(color, BLACK) - 1.0) * 0.05

        /** The CIE formula from lightness to relative luminance. */
        fun luminanceOfTone(tone: Int): Double {
            val value = (tone + 16) / 116.0
            return value * value * value
        }

        fun fromHsl(hue: Float, saturation: Float, lightness: Float): Int {
            val chroma = (1f - abs(2 * lightness - 1f)) * saturation
            val sector = hue / 60f
            val second = chroma * (1f - abs(sector % 2f - 1f))
            val (red, green, blue) = when (sector.toInt()) {
                0 -> Triple(chroma, second, 0f)
                1 -> Triple(second, chroma, 0f)
                2 -> Triple(0f, chroma, second)
                3 -> Triple(0f, second, chroma)
                4 -> Triple(second, 0f, chroma)
                else -> Triple(chroma, 0f, second)
            }
            val base = lightness - chroma / 2
            fun channel(value: Float) = ((value + base) * 255f).roundToInt().coerceIn(0, 255)
            return BLACK or (channel(red) shl 16) or (channel(green) shl 8) or channel(blue)
        }
    }
}
