package de.sununtouch.smartsunrise.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Finds text colors that stay readable on any sunrise color, using the WCAG contrast formula. */
object ReadableColor {
    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    /** The WCAG level for normal text. Dimmed text does not go below it. */
    private const val MINIMUM_CONTRAST = 4.5

    /**
     * Light text stays as long as it reaches this WCAG level for large text. Choosing whichever of
     * black and white has the higher contrast would flip the text back and forth on the way through
     * a mid-tone such as pure red, where both are about equal.
     */
    private const val LIGHT_CONTENT_MINIMUM_CONTRAST = 3.0

    private const val WEAKEST_STRENGTH = 0.4
    private const val STRENGTH_STEP = 0.02
    private const val SOFT_WEAKEST_STRENGTH = 0.25
    private const val SOFT_STRONGEST_STRENGTH = 0.75

    /**
     * Returns the color for text and buttons on [background] at a screen [brightness] of 0.0..1.0.
     *
     * It is mixed with the background and rises with the sunrise, so that it does not glare in the
     * dark. The dimming never takes it below [MINIMUM_CONTRAST], unless even pure white does not reach
     * that on a mid-tone.
     */
    fun contentFor(background: Int, brightness: Float): Int {
        val strongest = if (contrast(WHITE, background) >= LIGHT_CONTENT_MINIMUM_CONTRAST) WHITE else BLACK
        var strength = WEAKEST_STRENGTH + (1 - WEAKEST_STRENGTH) * brightness.toDouble().coerceIn(0.0, 1.0)

        while (strength < 1) {
            val color = mix(background, strongest, strength)
            if (contrast(color, background) >= MINIMUM_CONTRAST) return color
            strength += STRENGTH_STEP
        }
        return strongest
    }

    /**
     * Like [contentFor], for a calm picture that the text should not outshine. It starts fainter and ends
     * below full strength, and may go down to the WCAG level for large text with a shadow to support it.
     */
    fun softContentFor(background: Int, brightness: Float): Int {
        val strongest = if (contrast(WHITE, background) >= LIGHT_CONTENT_MINIMUM_CONTRAST) WHITE else BLACK
        val fade = brightness.toDouble().coerceIn(0.0, 1.0)
        var strength = SOFT_WEAKEST_STRENGTH + (SOFT_STRONGEST_STRENGTH - SOFT_WEAKEST_STRENGTH) * fade

        while (strength < 1) {
            val color = mix(background, strongest, strength)
            if (contrast(color, background) >= LIGHT_CONTENT_MINIMUM_CONTRAST) return color
            strength += STRENGTH_STEP
        }
        return strongest
    }

    /** Returns the WCAG contrast ratio of two colors, from 1.0 to 21.0. */
    fun contrast(first: Int, second: Int): Double {
        val a = luminance(first)
        val b = luminance(second)
        return (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }

    /** Returns the WCAG relative luminance of a color, from 0.0 for black to 1.0 for white. */
    fun luminance(color: Int): Double {
        fun channel(shift: Int): Double {
            val value = ((color ushr shift) and 0xFF) / 255.0
            return if (value <= 0.03928) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    /** Mixes two colors channel by channel; [fraction] 0.0 gives [from], 1.0 gives [to]. The result is opaque. */
    fun mix(from: Int, to: Int, fraction: Double): Int {
        fun channel(shift: Int): Int {
            val start = (from ushr shift) and 0xFF
            val end = (to ushr shift) and 0xFF
            return (start + (end - start) * fraction).roundToInt() shl shift
        }
        return (0xFF shl 24) or channel(16) or channel(8) or channel(0)
    }
}
