package de.sununtouch.smartsunrise.domain

import kotlin.math.roundToInt

/**
 * The colors of the effects made of waves. Over the sunrise they rise from black, while the second color
 * spreads out from the crests until only a hint of the first one is left in the valleys.
 */
class WavePalette(private val light: ScreenLight) {

    /**
     * Returns the color of a [wave] height of 0.0..1.0 at a [progress] of the sunrise of 0.0..1.0.
     *
     * @param lightLevel How bright it is, which normally follows the progress. A still picture sets it
     * apart, to show both colors of the middle of the sunrise in full light.
     */
    fun colorAt(wave: Float, progress: Float, lightLevel: Float = progress): Int {
        val secondShare = if (light.fadeBetweenColors) {
            (wave + progress * SECOND_COLOR_SPREAD - 1f).coerceIn(0f, 1f)
        } else {
            0f
        }
        val color = blend(light.startColor, light.endColor, secondShare)
        // The valleys stay darker up to the end, so that the shapes also show with a single color.
        val shade = VALLEY_SHADE + (1f - VALLEY_SHADE) * wave
        return blend(BLACK, color, lightLevel * shade)
    }

    /** Fills [table] with the colors of evenly spaced wave heights, for a fast lookup per pixel. */
    fun fillTable(table: IntArray, progress: Float, lightLevel: Float = progress) {
        for (index in table.indices) table[index] = colorAt(index / (table.size - 1f), progress, lightLevel)
    }

    /**
     * The colors that can lie behind a text at a [progress] of the sunrise, from the deepest valley to the highest crest.
     * The pulse of the extended effects only lifts waves towards the crest, so it adds none.
     */
    fun colorsAt(progress: Float): List<Int> =
        List(COLOR_STEPS + 1) { step -> colorAt(step.toFloat() / COLOR_STEPS, progress) }

    /** The color of a medium wave. */
    fun typicalColorAt(progress: Float): Int = colorAt(0.5f, progress)

    private fun blend(from: Int, to: Int, fraction: Float): Int {
        fun channel(shift: Int): Int {
            val start = (from ushr shift) and 0xFF
            val end = (to ushr shift) and 0xFF
            return (start + (end - start) * fraction).roundToInt() shl shift
        }
        return BLACK or channel(16) or channel(8) or channel(0)
    }

    private companion object {
        const val BLACK = 0xFF000000.toInt()

        /** At the end, this leaves the first color only in the lowest third of the waves. */
        const val SECOND_COLOR_SPREAD = 1.7f
        const val VALLEY_SHADE = 0.45f

        /** Fine enough that no blend of the two colors between two steps is noticeably darker or brighter than both. */
        const val COLOR_STEPS = 16
    }
}
