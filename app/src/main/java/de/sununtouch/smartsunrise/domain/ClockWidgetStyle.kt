package de.sununtouch.smartsunrise.domain

/** The fonts that every phone has, by the name that the system knows them by. */
enum class ClockWidgetFont(val family: String) {
    LIGHT("sans-serif-light"),
    NORMAL("sans-serif"),
    CONDENSED("sans-serif-condensed"),
    SERIF("serif"),
    MONOSPACE("monospace"),
    CURSIVE("cursive"),

    /** Close to Comic Sans, which is not free to bundle, and a font in the app would not reach the launcher anyway. */
    COMIC("casual"),
}

/** Where a text of the widget stands in its width. */
enum class ClockWidgetAlignment { START, CENTER, END }

/** How large the date is compared to the time. */
enum class ClockWidgetDateSize(val shareOfTime: Float) { SMALL(0.25f), MEDIUM(0.4f), LARGE(0.6f) }

/** How much of the room the time takes, which leaves air around it when it is less than all of it. */
enum class ClockWidgetTimeSize(val shareOfRoom: Float) { SMALL(0.6f), MEDIUM(0.8f), LARGE(1f) }

/**
 * Where a gradient of the background runs, from its first to its second color: up or down, left or right, or a
 * combination of one of each, which leads to a corner.
 *
 * @property horizontal -1 for left, 1 for right, and 0 for neither.
 * @property vertical -1 for up, 1 for down, and 0 for neither.
 */
enum class ClockWidgetGradient(val horizontal: Int, val vertical: Int) {
    UP(0, -1),
    DOWN(0, 1),
    LEFT(-1, 0),
    RIGHT(1, 0),
    UP_LEFT(-1, -1),
    UP_RIGHT(1, -1),
    DOWN_LEFT(-1, 1),
    DOWN_RIGHT(1, 1),
    ;

    /** Where it starts and ends in the width and height, from 0 to 1. */
    val startX: Float get() = if (horizontal < 0) 1f else 0f
    val startY: Float get() = if (vertical < 0) 1f else 0f
    val endX: Float get() = if (horizontal > 0) 1f else 0f
    val endY: Float get() = if (vertical > 0) 1f else 0f

    /**
     * After a tap on the button of a direction. An opposite direction replaces the one on its axis, so that left and
     * right can never be combined. A tap on an active direction takes it away, unless it is the only one left.
     */
    fun toggledHorizontal(direction: Int): ClockWidgetGradient =
        of(if (horizontal == direction) 0 else direction, vertical) ?: this

    /** Like [toggledHorizontal], for up and down. */
    fun toggledVertical(direction: Int): ClockWidgetGradient =
        of(horizontal, if (vertical == direction) 0 else direction) ?: this

    private fun of(horizontal: Int, vertical: Int) =
        entries.firstOrNull { it.horizontal == horizontal && it.vertical == vertical }
}

/** Where the text of the user or the world clocks stand, compared to the clock. Each place can only hold one of them. */
enum class ClockWidgetNotePosition { ABOVE, BELOW, LEFT, RIGHT }

/**
 * The look of one text of the clock widget, which time, date and the text of the user each have on their own.
 *
 * @property color The color as ARGB, whose own transparency does not count.
 * @property opacityPercent How much of what lies behind the text it covers.
 * @property hasOutline Whether the text has an outline.
 * @property outlineColor The color of the outline as ARGB, whose own transparency does not count.
 * @property outlineWidthTenths The width of the outline in tenths of a density-independent pixel.
 */
data class ClockWidgetText(
    val font: ClockWidgetFont,
    val isBold: Boolean = false,
    val color: Int = WHITE,
    val opacityPercent: Int = 100,
    val alignment: ClockWidgetAlignment = ClockWidgetAlignment.CENTER,
    val hasOutline: Boolean = false,
    val outlineColor: Int = BLACK,
    val outlineWidthTenths: Int = DEFAULT_OUTLINE_WIDTH,
) {
    /** The color of the outline together with the opacity of the text, as ARGB. */
    val visibleOutlineColor: Int get() = withOpacity(outlineColor)

    /** The color together with the opacity, as ARGB. */
    val visibleColor: Int get() = withOpacity(color)

    private fun withOpacity(value: Int) = (value and RGB_MASK) or ((opacityPercent * FULL_ALPHA / 100) shl ALPHA_SHIFT)

    private fun toText() = "${font.name},$isBold,$color,$opacityPercent,${alignment.name},$hasOutline,$outlineColor,$outlineWidthTenths"

    companion object {
        val OUTLINE_WIDTH_RANGE = 5..40
        private const val DEFAULT_OUTLINE_WIDTH = 15
        private const val FIRST_EMOJI_BLOCK = 0x1F000
        private val OTHER_EMOJI_RANGES = listOf(0x2190..0x21FF, 0x2300..0x23FF, 0x2600..0x27BF, 0x2B00..0x2BFF, 0xFE00..0xFE0F, 0x200D..0x200D)

        /**
         * Where the colored symbols are in [text]. They keep their own colors whatever color a text has, so an outline
         * made of copies of the text has to hide them there.
         */
        fun emojiRanges(text: String): List<IntRange> {
            val ranges = mutableListOf<IntRange>()
            var index = 0
            while (index < text.length) {
                val codePoint = text.codePointAt(index)
                val next = index + Character.charCount(codePoint)
                if (codePoint >= FIRST_EMOJI_BLOCK || OTHER_EMOJI_RANGES.any { codePoint in it }) {
                    val last = ranges.lastOrNull()
                    if (last != null && last.last == index - 1) {
                        ranges[ranges.lastIndex] = last.first until next
                    } else {
                        ranges += index until next
                    }
                }
                index = next
            }
            return ranges
        }

        internal const val WHITE = -1
        internal const val BLACK = 0xFF000000.toInt()
        private const val RGB_MASK = 0xFFFFFF
        private const val FULL_ALPHA = 255
        private const val ALPHA_SHIFT = 24

        /** Reads what [toText] wrote, and falls back to [default] if it cannot. */
        internal fun fromText(text: String, default: ClockWidgetText): ClockWidgetText {
            val parts = text.split(',')
            if (parts.size != 8) return default
            return ClockWidgetText(
                font = ClockWidgetFont.entries.firstOrNull { it.name == parts[0] } ?: default.font,
                isBold = parts[1].toBooleanStrictOrNull() ?: default.isBold,
                color = parts[2].toIntOrNull() ?: default.color,
                opacityPercent = (parts[3].toIntOrNull() ?: default.opacityPercent).coerceIn(0, 100),
                alignment = ClockWidgetAlignment.entries.firstOrNull { it.name == parts[4] } ?: default.alignment,
                hasOutline = parts[5].toBooleanStrictOrNull() ?: default.hasOutline,
                outlineColor = parts[6].toIntOrNull() ?: default.outlineColor,
                outlineWidthTenths = (parts[7].toIntOrNull() ?: default.outlineWidthTenths).coerceIn(OUTLINE_WIDTH_RANGE),
            )
        }

        internal fun toText(text: ClockWidgetText) = text.toText()
    }
}

/**
 * How all clock widgets look, as set in the app.
 *
 * @property backgroundColor The color behind the time as ARGB, whose own transparency does not count.
 * @property backgroundOpacityPercent How much of the wallpaper it covers, where zero leaves only the texts.
 * @property hasGradient Whether the background runs from [backgroundColor] to [backgroundColor2].
 * @property backgroundColor2 The second color of a gradient as ARGB, whose own transparency does not count.
 * @property gradient Where a gradient runs.
 * @property showsWorldClocks Whether the saved world clocks appear on the widget.
 * @property worldsPosition Where the world clocks stand, in a line above or below the clock, or in a list beside it.
 * @property worlds The look of the world clocks.
 * @property worldsSize The text size of the world clocks.
 * @property timeSize How much of the room the time takes.
 * @property dateSize How large the date is compared to the time.
 * @property notePosition Where the text of the user stands.
 * @property note The look of the text of the user.
 * @property noteSize The text size of the text of the user.
 */
data class ClockWidgetStyle(
    val backgroundColor: Int = DEFAULT_BACKGROUND,
    val backgroundOpacityPercent: Int = 0,
    val time: ClockWidgetText = DEFAULT_TIME,
    val date: ClockWidgetText = DEFAULT_DATE,
    val timeSize: ClockWidgetTimeSize = ClockWidgetTimeSize.LARGE,
    val dateSize: ClockWidgetDateSize = ClockWidgetDateSize.MEDIUM,
    val notePosition: ClockWidgetNotePosition = ClockWidgetNotePosition.BELOW,
    val note: ClockWidgetText = DEFAULT_DATE,
    val noteSize: Int = DEFAULT_NOTE_SIZE,
    val hasGradient: Boolean = false,
    val backgroundColor2: Int = DEFAULT_BACKGROUND_2,
    val gradient: ClockWidgetGradient = ClockWidgetGradient.DOWN,
    val showsWorldClocks: Boolean = false,
    val worldsPosition: ClockWidgetNotePosition = ClockWidgetNotePosition.ABOVE,
    val worlds: ClockWidgetText = DEFAULT_DATE,
    val worldsSize: Int = DEFAULT_WORLDS_SIZE,
) {
    /** The alignment that time and date share, or null if each has its own. */
    val commonAlignment: ClockWidgetAlignment? get() = time.alignment.takeIf { it == date.alignment }

    /**
     * Switches the world clocks on or off. If the text of the user already holds their place, they move to the next free
     * one, as each place can only hold one of them.
     */
    fun withWorldClocks(shown: Boolean): ClockWidgetStyle {
        val free = if (worldsPosition != notePosition) {
            worldsPosition
        } else {
            ClockWidgetNotePosition.entries.first { it != notePosition }
        }
        return copy(showsWorldClocks = shown, worldsPosition = free)
    }

    /** Moves the text of the user. If the world clocks hold that place, they swap, as each place can only hold one. */
    fun withNotePosition(position: ClockWidgetNotePosition): ClockWidgetStyle = copy(
        notePosition = position,
        worldsPosition = if (position == worldsPosition) notePosition else worldsPosition,
    )

    /** Moves the world clocks. If the text of the user holds that place, they swap. */
    fun withWorldsPosition(position: ClockWidgetNotePosition): ClockWidgetStyle = copy(
        worldsPosition = position,
        notePosition = if (position == notePosition) worldsPosition else notePosition,
    )

    /** Aligns time and date together. The text of the user stays as it is, as it stands apart from the clock. */
    fun withCommonAlignment(alignment: ClockWidgetAlignment): ClockWidgetStyle =
        copy(time = time.copy(alignment = alignment), date = date.copy(alignment = alignment))

    /** One line for the settings, which [fromText] reads again. */
    fun toText(): String = listOf(
        backgroundColor.toString(),
        backgroundOpacityPercent.toString(),
        ClockWidgetText.toText(time),
        ClockWidgetText.toText(date),
        dateSize.name,
        notePosition.name,
        ClockWidgetText.toText(note),
        timeSize.name,
        noteSize.toString(),
        hasGradient.toString(),
        backgroundColor2.toString(),
        gradient.name,
        showsWorldClocks.toString(),
        worldsPosition.name,
        ClockWidgetText.toText(worlds),
        worldsSize.toString(),
    ).joinToString(";")

    companion object {
        val NOTE_SIZE_RANGE = 10..40
        private const val DEFAULT_NOTE_SIZE = 14
        private const val DEFAULT_WORLDS_SIZE = 12

        /** The dark color of the other widget of the app. */
        private const val DEFAULT_BACKGROUND = 0xFF2A2733.toInt()

        /** The color at the end of a sunrise, as the app is about that. */
        private const val DEFAULT_BACKGROUND_2 = 0xFFF4764A.toInt()
        private val DEFAULT_TIME = ClockWidgetText(ClockWidgetFont.LIGHT)
        private val DEFAULT_DATE = ClockWidgetText(ClockWidgetFont.NORMAL)

        /** Reads what [toText] wrote. Anything it cannot read keeps its default, as a widget should always work. */
        fun fromText(text: String?): ClockWidgetStyle {
            val parts = text.orEmpty().split(';')
            if (parts.size != 16) return ClockWidgetStyle()
            return ClockWidgetStyle(
                backgroundColor = parts[0].toIntOrNull() ?: DEFAULT_BACKGROUND,
                backgroundOpacityPercent = (parts[1].toIntOrNull() ?: 0).coerceIn(0, 100),
                time = ClockWidgetText.fromText(parts[2], DEFAULT_TIME),
                date = ClockWidgetText.fromText(parts[3], DEFAULT_DATE),
                dateSize = ClockWidgetDateSize.entries.firstOrNull { it.name == parts[4] } ?: ClockWidgetDateSize.MEDIUM,
                notePosition = ClockWidgetNotePosition.entries.firstOrNull { it.name == parts[5] }
                    ?: ClockWidgetNotePosition.BELOW,
                note = ClockWidgetText.fromText(parts[6], DEFAULT_DATE),
                timeSize = ClockWidgetTimeSize.entries.firstOrNull { it.name == parts[7] } ?: ClockWidgetTimeSize.LARGE,
                noteSize = (parts[8].toIntOrNull() ?: DEFAULT_NOTE_SIZE).coerceIn(NOTE_SIZE_RANGE),
                hasGradient = parts[9].toBooleanStrictOrNull() ?: false,
                backgroundColor2 = parts[10].toIntOrNull() ?: DEFAULT_BACKGROUND_2,
                gradient = ClockWidgetGradient.entries.firstOrNull { it.name == parts[11] }
                    ?: ClockWidgetGradient.DOWN,
                showsWorldClocks = parts[12].toBooleanStrictOrNull() ?: false,
                worldsPosition = ClockWidgetNotePosition.entries.firstOrNull { it.name == parts[13] }
                    ?: ClockWidgetNotePosition.ABOVE,
                worlds = ClockWidgetText.fromText(parts[14], DEFAULT_DATE),
                worldsSize = (parts[15].toIntOrNull() ?: DEFAULT_WORLDS_SIZE).coerceIn(NOTE_SIZE_RANGE),
            )
        }
    }
}
