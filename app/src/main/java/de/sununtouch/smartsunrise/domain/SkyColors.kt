package de.sununtouch.smartsunrise.domain

/**
 * The colors of the sky behind the app (design base B1): from a twilight tone at the top over the start color of the
 * next alarm down to a horizon mixed from both of its colors.
 *
 * Bright alarm colors would glare at night and make text unreadable, so every color of the sky is limited in its
 * brightness first, see [limit]. All colors are opaque ARGB.
 *
 * @property twilight The top of the sky, a twilight tone mixed into the surface of the app.
 * @property start The start color of the alarm, limited.
 * @property middle Halfway between [twilight] and [start], the middle stop of the gradient.
 * @property horizon The horizon, mixed from both alarm colors and limited.
 * @property low Below the horizon, a little back towards [start].
 * @property disc The sun disc, between both alarm colors; dimmed in the dark theme so that it does not glare.
 */
data class SkyColors(
    val twilight: Int,
    val start: Int,
    val middle: Int,
    val horizon: Int,
    val low: Int,
    val disc: Int,
) {
    companion object {
        /** The highest relative luminance of a sky color in the dark theme. */
        const val DARK_MAX_LUMINANCE = 0.16

        /** The lowest relative luminance of a sky color in the light theme. */
        const val LIGHT_MIN_LUMINANCE = 0.55

        /** The highest relative luminance of the sun disc in the dark theme. */
        const val DARK_DISC_MAX_LUMINANCE = 0.45

        /** The twilight tone at the top of the sky in the dark theme, a deep blue violet. */
        const val TWILIGHT_DARK = 0xFF241A4A.toInt()

        /** The twilight tone at the top of the sky in the light theme, a pale morning blue. */
        const val TWILIGHT_LIGHT = 0xFFBCD2FF.toInt()

        private const val BLACK = 0xFF000000.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val TWILIGHT_SHARE_DARK = 0.8
        private const val TWILIGHT_SHARE_LIGHT = 0.7
        private const val MIDDLE_SHARE = 0.55
        private const val HORIZON_END_SHARE = 0.4
        private const val LOW_START_SHARE = 0.4
        private const val DISC_END_SHARE = 0.75
        private const val SEARCH_STEPS = 24

        /**
         * The sky for an alarm with the colors [startColor] and [endColor], on an app [surface]. Without an alarm, pass
         * the color of the app for both.
         */
        fun of(startColor: Int, endColor: Int, surface: Int, dark: Boolean): SkyColors {
            val twilight = if (dark) {
                ReadableColor.mix(surface, TWILIGHT_DARK, TWILIGHT_SHARE_DARK)
            } else {
                ReadableColor.mix(surface, TWILIGHT_LIGHT, TWILIGHT_SHARE_LIGHT)
            }
            val start = limit(startColor, dark)
            val horizon = limit(ReadableColor.mix(startColor, endColor, HORIZON_END_SHARE), dark)
            val disc = ReadableColor.mix(startColor, endColor, DISC_END_SHARE)
            return SkyColors(
                twilight = twilight,
                start = start,
                middle = ReadableColor.mix(twilight, start, MIDDLE_SHARE),
                horizon = horizon,
                low = ReadableColor.mix(horizon, start, LOW_START_SHARE),
                disc = if (dark) darkenTo(disc, DARK_DISC_MAX_LUMINANCE) else disc,
            )
        }

        /**
         * The color for text and icons on this sky (B2): [preferred], such as the text color of the theme, if it
         * reaches [ContrastRule.TEXT] against every color of the sky, and otherwise white on a dark sky or black on a
         * light one. White reaches 5:1 against the brightest dark sky (16 %), black more than 12:1 against the
         * darkest light one (55 %). The sun disc is left out: text has to keep clear of it.
         */
        fun contentColor(sky: SkyColors, preferred: Int, dark: Boolean): Int {
            val backgrounds = listOf(sky.twilight, sky.middle, sky.start, sky.horizon, sky.low)
            return if (ContrastRule.isReadableText(preferred, backgrounds)) preferred else if (dark) WHITE else BLACK
        }

        /**
         * Limits the brightness of a color for the sky: in the [dark] theme it is mixed towards black until its
         * relative luminance is at most [DARK_MAX_LUMINANCE], in the light theme towards white until it is at least
         * [LIGHT_MIN_LUMINANCE]. A color that already keeps the limit is returned unchanged, and the mix is as small
         * as possible, so the hue stays recognizable.
         */
        fun limit(color: Int, dark: Boolean): Int =
            if (dark) darkenTo(color, DARK_MAX_LUMINANCE) else lightenTo(color, LIGHT_MIN_LUMINANCE)

        /**
         * Limits the brightness of a whole picture like [limit], but mixes all of its [pixels] by the same share, the one its
         * brightest (dark theme) or darkest pixel needs. So a sun stays brighter than the sky around it, where [limit] would
         * bring both to the same brightness.
         */
        fun limitPicture(pixels: IntArray, dark: Boolean) {
            if (pixels.isEmpty()) return
            val worst = if (dark) pixels.maxBy(ReadableColor::luminance) else pixels.minBy(ReadableColor::luminance)
            val target = if (dark) BLACK else WHITE
            val share = if (isWithinLimit(worst, dark)) return else smallestShare(worst, target) { isWithinLimit(it, dark) }
            for (index in pixels.indices) {
                // The limit once more, as rounding may take a pixel just over it.
                pixels[index] = limit(ReadableColor.mix(pixels[index] or BLACK, target, share), dark)
            }
        }

        private fun isWithinLimit(color: Int, dark: Boolean): Boolean {
            val luminance = ReadableColor.luminance(color)
            return if (dark) luminance <= DARK_MAX_LUMINANCE else luminance >= LIGHT_MIN_LUMINANCE
        }

        private fun darkenTo(color: Int, maxLuminance: Double): Int {
            val opaque = color or BLACK
            if (ReadableColor.luminance(opaque) <= maxLuminance) return opaque
            return smallestMix(opaque, BLACK) { ReadableColor.luminance(it) <= maxLuminance }
        }

        private fun lightenTo(color: Int, minLuminance: Double): Int {
            val opaque = color or BLACK
            if (ReadableColor.luminance(opaque) >= minLuminance) return opaque
            return smallestMix(opaque, WHITE) { ReadableColor.luminance(it) >= minLuminance }
        }

        /** Searches the smallest share of [target] in [color] that [isEnough], as the luminance changes steadily. */
        private fun smallestShare(color: Int, target: Int, isEnough: (Int) -> Boolean): Double {
            var low = 0.0
            var high = 1.0
            repeat(SEARCH_STEPS) {
                val middle = (low + high) / 2
                if (isEnough(ReadableColor.mix(color, target, middle))) high = middle else low = middle
            }
            return high
        }

        private fun smallestMix(color: Int, target: Int, isEnough: (Int) -> Boolean): Int {
            // Rounding of the channels may land just beside the limit, so step on until it holds.
            var share = smallestShare(color, target, isEnough)
            var result = ReadableColor.mix(color, target, share)
            while (!isEnough(result) && share < 1.0) {
                share = (share + 1.0 / 255).coerceAtMost(1.0)
                result = ReadableColor.mix(color, target, share)
            }
            return result
        }
    }
}

/**
 * The contrast rule of the design base (B2): text needs at least 4.5:1, outlines of switches and icons at least 3:1,
 * always measured against the brightest point behind them.
 */
object ContrastRule {
    /** The WCAG level for normal text. */
    const val TEXT = 4.5

    /** The WCAG level for graphical objects such as outlines and icons. */
    const val GRAPHIC = 3.0

    /** The color of [colors] with the highest luminance, where contrast to light content is the lowest. */
    fun brightest(colors: Collection<Int>): Int {
        require(colors.isNotEmpty()) { "colors must not be empty" }
        return colors.maxBy { ReadableColor.luminance(it) }
    }

    /** The color of [colors] with the lowest luminance, where contrast to dark content is the lowest. */
    fun darkest(colors: Collection<Int>): Int {
        require(colors.isNotEmpty()) { "colors must not be empty" }
        return colors.minBy { ReadableColor.luminance(it) }
    }

    /**
     * The lowest contrast of [content] to any of the [backgrounds]: against the brightest one for light content and
     * against the darkest one for dark content, whichever is lower.
     */
    fun worstContrast(content: Int, backgrounds: Collection<Int>): Double = minOf(
        ReadableColor.contrast(content, brightest(backgrounds)),
        ReadableColor.contrast(content, darkest(backgrounds)),
    )

    /** Whether [text] is readable on all of the [backgrounds]. */
    fun isReadableText(text: Int, backgrounds: Collection<Int>): Boolean = worstContrast(text, backgrounds) >= TEXT

    /** Whether an outline or icon in [graphic] is visible on all of the [backgrounds]. */
    fun isVisibleGraphic(graphic: Int, backgrounds: Collection<Int>): Boolean =
        worstContrast(graphic, backgrounds) >= GRAPHIC

    /**
     * The opaque color of a [card] with the opacity [alpha] (0.0..1.0) over [behind], as the eye sees it, for checking
     * the contrast of text on a card that lets the sky shine through.
     */
    fun composite(card: Int, alpha: Double, behind: Int): Int =
        ReadableColor.mix(behind, card, alpha.coerceIn(0.0, 1.0))
}
