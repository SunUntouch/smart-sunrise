package de.sununtouch.smartsunrise.domain

/** How much of the date a clock widget has room for. */
enum class ClockWidgetDate { NONE, SHORT, LONG }

/**
 * How wide the texts are compared to their text size, as measured with the fonts in use. Measuring instead of guessing
 * lets the time fill the room in any font, without being cut off.
 */
data class ClockWidgetWidths(val time: Float, val shortDate: Float, val longDate: Float)

/**
 * What the clock widget shows at a certain size. The more room there is, the more it shows: first only the time, then
 * the time with a short date, and then with the long one. Time and date stand together as a group, in the proportion
 * that was chosen, and the group takes as much of the room as it can.
 *
 * Launchers do not always report the true size of a widget, so these sizes are only the plan. The date gets its text
 * size from here, while the system fits the time into the room that is really left, so that nothing gets cut off.
 *
 * @property timeSize What the text size of the time should come to, in the unit of the size that was asked for. The
 * system fits the time itself, so this is only the base for the rest.
 * @property dateSize The text size of the date, or zero without any date.
 * @property isSideBySide Whether time and date stand next to each other, on a wide and low widget.
 */
data class ClockWidgetLook(
    val timeSize: Float,
    val date: ClockWidgetDate,
    val dateSize: Float,
    val isSideBySide: Boolean,
) {
    /**
     * The padding above and below a stacked group, which keeps time and date together in the middle if the width limits
     * the time. It only takes part of the free height, as the reported width can be too small, and the time should still
     * grow into what is really there. As the time then stands at the bottom of its room, this leaves no gap to the date.
     * A smaller time setting takes all of it, as that is how the time gets its size in the height.
     */
    fun groupPadding(height: Float, size: ClockWidgetTimeSize): Float {
        if (isSideBySide || date == ClockWidgetDate.NONE) return 0f
        val room = (height - PADDING).coerceAtLeast(0f)
        val share = if (size == ClockWidgetTimeSize.LARGE) GROUP_PADDING_SHARE else 1f
        return ((room - (timeSize + dateSize) * LINE_HEIGHT) / 2 * share).coerceAtLeast(0f)
    }

    /**
     * What a smaller time setting leaves free next to the time, in its room of [width] x [height]. The time fits itself
     * into what is left, so this is what makes it smaller. Without such a setting it takes all of its room. Above a date
     * the height comes from [groupPadding] instead, as both together would leave the time no room at all.
     */
    fun timeFramePadding(width: Float, height: Float, widths: ClockWidgetWidths, size: ClockWidgetTimeSize): Pair<Float, Float> {
        if (size == ClockWidgetTimeSize.LARGE) return 0f to 0f
        val roomWidth = ((width - PADDING).coerceAtLeast(1f) - if (isSideBySide) SIDE_GAP else 0f) / if (isSideBySide) 2 else 1
        val roomHeight = (height - PADDING).coerceAtLeast(1f) - if (isSideBySide) 0f else dateSize * LINE_HEIGHT
        val freeWidth = ((roomWidth - timeSize * widths.time) / 2).coerceAtLeast(0f)
        val hasGroupPadding = !isSideBySide && date != ClockWidgetDate.NONE
        val freeHeight = if (hasGroupPadding) 0f else ((roomHeight - timeSize * LINE_HEIGHT) / 2).coerceAtLeast(0f)
        return freeWidth to freeHeight
    }

    companion object {
        /** The room that the padding of the widget takes away, on both sides together, with a little to spare. */
        const val PADDING = 24f

        /** What the text of the user takes from the width beside the clock, as the layouts allow it no more. */
        const val NOTE_SIDE_WIDTH = 104f
        private const val NOTE_MIN_SIDE_HEIGHT = 60f
        private const val NOTE_LINE_PADDING = 4f
        private const val NOTE_MIN_WIDTH = 110f
        private const val NOTE_MIN_HEIGHT = 110f

        /** The height of a line compared to the text size, with the font padding left out in the layouts. */
        private const val LINE_HEIGHT = 1.2f

        /** A date gets too small to read below this. */
        private const val MIN_DATE_SIZE = 14f

        /** The room between time and date when they stand next to each other. */
        private const val SIDE_GAP = 12f
        private const val GROUP_PADDING_SHARE = 0.5f

        /**
         * Whether the text of the user fits as well. Above or below the clock it takes height, and never fits on a low
         * widget, where the time needs all of that. Beside the clock it takes width instead.
         */
        /** What a line of the text of the user takes from the height above or below the clock. */
        fun noteHeight(textSize: Int): Float = textSize * LINE_HEIGHT + NOTE_LINE_PADDING

        fun hasRoomForNote(width: Float, height: Float, position: ClockWidgetNotePosition): Boolean = when (position) {
            ClockWidgetNotePosition.ABOVE, ClockWidgetNotePosition.BELOW ->
                width >= NOTE_MIN_WIDTH && height >= NOTE_MIN_HEIGHT
            ClockWidgetNotePosition.LEFT, ClockWidgetNotePosition.RIGHT ->
                width >= NOTE_MIN_WIDTH + NOTE_SIDE_WIDTH && height >= NOTE_MIN_SIDE_HEIGHT
        }

        fun forSize(
            width: Float,
            height: Float,
            widths: ClockWidgetWidths,
            size: ClockWidgetDateSize,
            timeShare: ClockWidgetTimeSize = ClockWidgetTimeSize.LARGE,
        ): ClockWidgetLook {
            val roomWidth = (width - PADDING).coerceAtLeast(1f)
            val roomHeight = (height - PADDING).coerceAtLeast(1f)
            val stacked = stacked(roomWidth, roomHeight, widths, size.shareOfTime, timeShare.shareOfRoom)
            val beside = beside(roomWidth, roomHeight, widths, size.shareOfTime, timeShare.shareOfRoom)
            return when {
                stacked != null && beside != null -> if (beside.timeSize > stacked.timeSize) beside else stacked
                stacked != null -> stacked
                beside != null -> beside
                else -> ClockWidgetLook(
                    minOf(roomHeight / LINE_HEIGHT, roomWidth / widths.time) * timeShare.shareOfRoom,
                    ClockWidgetDate.NONE,
                    0f,
                    isSideBySide = false,
                )
            }
        }

        /** The date right below the time, or null if it would be too small to read there. */
        private fun stacked(width: Float, height: Float, widths: ClockWidgetWidths, share: Float, room: Float): ClockWidgetLook? {
            val time = minOf(height / (LINE_HEIGHT * (1 + share)), width / widths.time) * room
            val long = minOf(time * share, width / widths.longDate)
            val short = minOf(time * share, width / widths.shortDate)
            return when {
                long >= MIN_DATE_SIZE -> ClockWidgetLook(time, ClockWidgetDate.LONG, long, isSideBySide = false)
                short >= MIN_DATE_SIZE -> ClockWidgetLook(time, ClockWidgetDate.SHORT, short, isSideBySide = false)
                // The proportion would make the date too small, so the time gives up what a readable date needs.
                width / widths.shortDate >= MIN_DATE_SIZE && height > MIN_DATE_SIZE * LINE_HEIGHT -> ClockWidgetLook(
                    minOf(height / LINE_HEIGHT - MIN_DATE_SIZE, width / widths.time) * room,
                    ClockWidgetDate.SHORT,
                    MIN_DATE_SIZE,
                    isSideBySide = false,
                ).takeIf { it.timeSize >= MIN_DATE_SIZE }
                else -> null
            }
        }

        /** The date next to the time, each in half of the width, or null if it would be too small to read there. */
        private fun beside(width: Float, height: Float, widths: ClockWidgetWidths, share: Float, room: Float): ClockWidgetLook? {
            val half = (width - SIDE_GAP) / 2
            val time = minOf(height / LINE_HEIGHT, half / widths.time) * room
            val limit = minOf(maxOf(time * share, MIN_DATE_SIZE), height / LINE_HEIGHT)
            val long = minOf(limit, half / widths.longDate)
            val short = minOf(limit, half / widths.shortDate)
            return when {
                long >= MIN_DATE_SIZE -> ClockWidgetLook(time, ClockWidgetDate.LONG, long, isSideBySide = true)
                short >= MIN_DATE_SIZE -> ClockWidgetLook(time, ClockWidgetDate.SHORT, short, isSideBySide = true)
                else -> null
            }
        }
    }
}
