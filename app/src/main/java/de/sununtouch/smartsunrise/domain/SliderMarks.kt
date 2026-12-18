package de.sununtouch.smartsunrise.domain

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Values worth finding on a slider. The slider catches a value near a mark, so that it is easy to hit, but lets go again
 * as soon as the finger moves on.
 *
 * @property main The default and neutral values, such as 100 % of a pitch, shown more clearly.
 * @property minor Round values for orientation.
 * @property recommended A range that usually works well for waking up, shown as a tint, without catching anything.
 */
data class SliderMarks(
    val main: List<Int> = emptyList(),
    val minor: List<Int> = emptyList(),
    val recommended: IntRange? = null,
) {
    /**
     * The mark nearest to [value] within a small share of [range], or [value] itself if there is none. The ends of the
     * range are never caught, so that they stay within reach even with a mark next to them.
     */
    fun snap(value: Int, range: IntRange): Int {
        val reach = ((range.last - range.first) * SNAP_SHARE).roundToInt()
        if (reach == 0 || value == range.first || value == range.last) return value
        return (main + minor)
            .filter { abs(it - value) <= reach }
            .minByOrNull { abs(it - value) }
            ?: value
    }

    /**
     * The marks that keep [spacing] apart from each other and from the positions in [taken], on a track [width] wide.
     * The default and neutral values go first, so that a round value gives way to them. Without a width yet, all stay.
     * The slider draws and catches only these, so that it never catches a mark that cannot be seen.
     */
    fun spacedOut(range: IntRange, width: Float, spacing: Float, taken: List<Float> = emptyList()): SliderMarks {
        val span = (range.last - range.first).toFloat()
        if (width <= 0f || span <= 0f) return this
        val positions = taken.toMutableList()
        fun keep(values: List<Int>) = values.filter { it in range }.filter { value ->
            val at = (value - range.first) / span * width
            positions.all { abs(it - at) >= spacing }.also { isFree -> if (isFree) positions += at }
        }
        return copy(main = keep(main), minor = keep(minor))
    }

    /** Whether [value] lies on a mark, for the short vibration when the slider catches it. */
    fun isMark(value: Int): Boolean = value in main || value in minor

    companion object {
        private const val SNAP_SHARE = 0.02f

        /** A quarter, a half and three quarters of a range in percent. */
        val PERCENT_QUARTERS = listOf(25, 50, 75)

        /** Marks at the default and the given neutral values, and round values in between. */
        fun of(default: Int, vararg neutral: Int, minor: List<Int> = emptyList(), recommended: IntRange? = null) =
            SliderMarks(main = (listOf(default) + neutral.toList()).distinct(), minor = minor, recommended = recommended)
                .let { it.copy(minor = it.minor.filter { value -> value !in it.main }) }

        /** A quarter, a half and three quarters of [range]. */
        fun quarters(range: IntRange): List<Int> =
            (1..3).map { range.first + (range.last - range.first) * it / 4 }

        /** The multiples of [step] inside [range], without its ends, which need no mark. */
        fun every(step: Int, range: IntRange): List<Int> =
            ((range.first / step + 1)..((range.last - 1) / step)).map { it * step }.filter { it > range.first }
    }
}
