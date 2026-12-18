package de.sununtouch.smartsunrise.domain

import kotlin.math.max

/**
 * How the Next alarm widget fits into the height it has, so that a small placement or a large font size shrinks its
 * room around the texts and its time first, and leaves out the start of the sunrise, then the whole lower line, only
 * where even that is not enough (smart-sunrise#58 WM2). At its usual size it keeps the look of the draft.
 *
 * @property paddingDp The room around the content.
 * @property timeSp The size of the time, beside the sun of [SUN_DP].
 * @property line What the lower line shows.
 */
data class NextAlarmWidgetFit(val paddingDp: Int, val timeSp: Int, val line: Line) {

    /** The parts of the lower line "in 7 h 12 min · Sunrise from 6:00". */
    enum class Line { FULL, REMAINING_ONLY, NONE }

    /** The height in dp this needs at [fontScale], with [fullLineLines] lines for the whole lower line. */
    fun heightDp(fontScale: Float, fullLineLines: Int): Float {
        val lines = when (line) {
            Line.FULL -> fullLineLines
            Line.REMAINING_ONLY -> 1
            Line.NONE -> 0
        }
        val timeRow = max(SUN_DP.toFloat(), timeSp * fontScale * TIME_LINE_HEIGHT)
        return 2 * paddingDp + timeRow + (TITLE_SP + lines * LINE_SP) * fontScale * TEXT_LINE_HEIGHT
    }

    companion object {
        /** The size of the sun, which a widget can only change from Android 12 on, so it stays. */
        const val SUN_DP = 32

        /** The line height of the time per sp, which has no font padding. */
        private const val TIME_LINE_HEIGHT = 1.17f

        /** The line height of the other texts per sp. */
        private const val TEXT_LINE_HEIGHT = 1.17f
        private const val TITLE_SP = 15
        private const val LINE_SP = 13

        /** The look of the draft first, then step by step smaller. */
        val STEPS = listOf(
            NextAlarmWidgetFit(16, 40, Line.FULL),
            NextAlarmWidgetFit(8, 40, Line.FULL),
            NextAlarmWidgetFit(8, 28, Line.FULL),
            NextAlarmWidgetFit(8, 28, Line.REMAINING_ONLY),
            NextAlarmWidgetFit(8, 28, Line.NONE),
        )

        /**
         * The first of [STEPS] that fits into [heightDp], or the smallest one. [fullLineLines] says in how many lines the
         * whole lower line wraps at the width of the widget, at most two.
         */
        fun choose(heightDp: Float, fontScale: Float, fullLineLines: Int): NextAlarmWidgetFit =
            STEPS.firstOrNull { it.heightDp(fontScale, fullLineLines) <= heightDp } ?: STEPS.last()

        /** The room around the content without an alarm, which shows only the sun and one line of text. */
        fun paddingWithoutAlarm(heightDp: Float, fontScale: Float): Int {
            val wide = STEPS.first().paddingDp
            val content = SUN_DP + TITLE_SP * fontScale * TEXT_LINE_HEIGHT
            return if (2 * wide + content <= heightDp) wide else STEPS.last().paddingDp
        }
    }
}
