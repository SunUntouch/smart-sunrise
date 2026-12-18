package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClockWidgetStyleTest {

    @Test
    fun `survives as text, with all texts apart`() {
        val style = ClockWidgetStyle(
            backgroundColor = 0xFF112233.toInt(),
            backgroundOpacityPercent = 40,
            time = ClockWidgetText(
                ClockWidgetFont.SERIF,
                isBold = true,
                color = 0xFF445566.toInt(),
                opacityPercent = 30,
                alignment = ClockWidgetAlignment.START,
                hasOutline = true,
                outlineColor = 0xFF010203.toInt(),
                outlineWidthTenths = 30,
            ),
            date = ClockWidgetText(ClockWidgetFont.MONOSPACE, color = 0xFF778899.toInt(), alignment = ClockWidgetAlignment.END),
            timeSize = ClockWidgetTimeSize.SMALL,
            noteSize = 22,
            hasGradient = true,
            backgroundColor2 = 0xFF0A0B0C.toInt(),
            gradient = ClockWidgetGradient.LEFT,
            showsWorldClocks = true,
            worldsPosition = ClockWidgetNotePosition.RIGHT,
            worlds = ClockWidgetText(ClockWidgetFont.SERIF, opacityPercent = 60),
            worldsSize = 20,
            dateSize = ClockWidgetDateSize.LARGE,
            notePosition = ClockWidgetNotePosition.LEFT,
            note = ClockWidgetText(ClockWidgetFont.COMIC, isBold = true, color = 0xFFAABBCC.toInt(), opacityPercent = 70),
        )

        assertEquals(style, ClockWidgetStyle.fromText(style.toText()))
    }

    @Test
    fun `an outline is off by default`() {
        assertEquals(false, ClockWidgetStyle().time.hasOutline)
        assertEquals(false, ClockWidgetStyle().date.hasOutline)
        assertEquals(false, ClockWidgetStyle().note.hasOutline)
    }

    @Test
    fun `emojis are found, with what belongs to them, and plain text is left alone`() {
        assertEquals(emptyList<IntRange>(), ClockWidgetText.emojiRanges("Guten Morgen, 12:30!"))
        assertEquals(listOf(3..4), ClockWidgetText.emojiRanges("Hi \uD83D\uDE00"))
        assertEquals(listOf(0..1, 3..4), ClockWidgetText.emojiRanges("\uD83D\uDE00 \uD83D\uDE00"))
        assertEquals(listOf(0..1), ClockWidgetText.emojiRanges("\u2764\uFE0F"))
    }

    @Test
    fun `world clocks never take the place of the text of the user`() {
        val taken = ClockWidgetStyle(notePosition = ClockWidgetNotePosition.ABOVE, worldsPosition = ClockWidgetNotePosition.ABOVE)
        val shown = taken.withWorldClocks(true)

        assertEquals(true, shown.showsWorldClocks)
        assertEquals(false, shown.worldsPosition == shown.notePosition)

        val free = ClockWidgetStyle(notePosition = ClockWidgetNotePosition.BELOW, worldsPosition = ClockWidgetNotePosition.LEFT)
        assertEquals(ClockWidgetNotePosition.LEFT, free.withWorldClocks(true).worldsPosition)
    }

    @Test
    fun `text and world clocks swap places instead of sharing one`() {
        val style = ClockWidgetStyle(notePosition = ClockWidgetNotePosition.BELOW, worldsPosition = ClockWidgetNotePosition.ABOVE)

        val noteMoved = style.withNotePosition(ClockWidgetNotePosition.ABOVE)
        assertEquals(ClockWidgetNotePosition.ABOVE, noteMoved.notePosition)
        assertEquals(ClockWidgetNotePosition.BELOW, noteMoved.worldsPosition)

        val worldsMoved = style.withWorldsPosition(ClockWidgetNotePosition.BELOW)
        assertEquals(ClockWidgetNotePosition.BELOW, worldsMoved.worldsPosition)
        assertEquals(ClockWidgetNotePosition.ABOVE, worldsMoved.notePosition)

        val free = style.withNotePosition(ClockWidgetNotePosition.LEFT)
        assertEquals(ClockWidgetNotePosition.LEFT, free.notePosition)
        assertEquals(ClockWidgetNotePosition.ABOVE, free.worldsPosition)
    }

    @Test
    fun `gradient directions combine across their axes and replace on the same axis`() {
        assertEquals(ClockWidgetGradient.DOWN_LEFT, ClockWidgetGradient.DOWN.toggledHorizontal(-1))
        assertEquals(ClockWidgetGradient.DOWN_RIGHT, ClockWidgetGradient.DOWN_LEFT.toggledHorizontal(1))
        assertEquals(ClockWidgetGradient.UP_LEFT, ClockWidgetGradient.DOWN_LEFT.toggledVertical(-1))
        assertEquals(ClockWidgetGradient.LEFT, ClockWidgetGradient.DOWN_LEFT.toggledVertical(1))
    }

    @Test
    fun `the last gradient direction cannot be taken away`() {
        assertEquals(ClockWidgetGradient.DOWN, ClockWidgetGradient.DOWN.toggledVertical(1))
        assertEquals(ClockWidgetGradient.LEFT, ClockWidgetGradient.LEFT.toggledHorizontal(-1))
    }

    @Test
    fun `a gradient runs in its direction`() {
        val gradient = ClockWidgetGradient.UP_RIGHT

        assertEquals(0f, gradient.startX)
        assertEquals(1f, gradient.startY)
        assertEquals(1f, gradient.endX)
        assertEquals(0f, gradient.endY)
    }

    @Test
    fun `broken text keeps the defaults`() {
        assertEquals(ClockWidgetStyle(), ClockWidgetStyle.fromText(null))
        assertEquals(ClockWidgetStyle(), ClockWidgetStyle.fromText("nonsense"))
        assertEquals(ClockWidgetStyle(), ClockWidgetStyle.fromText("x;y;z;w;v;u;t;s;r;q;p;o;n;m;l;k"))
    }

    @Test
    fun `an unknown value keeps the default of that value only`() {
        val style = ClockWidgetStyle.fromText(
            "1;50;GONE,true,5,100,GONE,false,1,15;SERIF,false,6,100,END,false,1,15;GONE;GONE;NORMAL,false,1,100,CENTER,false,1,15;GONE;14;x;y;GONE;x;GONE;x;x",
        )

        assertEquals(ClockWidgetStyle().time.font, style.time.font)
        assertEquals(true, style.time.isBold)
        assertEquals(ClockWidgetAlignment.CENTER, style.time.alignment)
        assertEquals(ClockWidgetFont.SERIF, style.date.font)
        assertEquals(ClockWidgetDateSize.MEDIUM, style.dateSize)
        assertEquals(ClockWidgetTimeSize.LARGE, style.timeSize)
        assertEquals(false, style.hasGradient)
        assertEquals(ClockWidgetGradient.DOWN, style.gradient)
    }

    @Test
    fun `opacity stays in its range`() {
        val text = "1;500;LIGHT,false,1,100,CENTER,false,1,15;NORMAL,false,1,100,CENTER,false,1,15;SMALL;ABOVE;NORMAL,false,1,100,CENTER,false,1,15;LARGE;14;false;1;DOWN;false;ABOVE;NORMAL,false,1,100,CENTER,false,1,15;12"

        assertEquals(100, ClockWidgetStyle.fromText(text).backgroundOpacityPercent)
    }

    @Test
    fun `the opacity of a text replaces the transparency of its color`() {
        val text = ClockWidgetText(ClockWidgetFont.NORMAL, color = 0xFF112233.toInt(), opacityPercent = 0)

        assertEquals(0x00112233, text.visibleColor)
        assertEquals(0xFF112233.toInt(), text.copy(opacityPercent = 100).visibleColor)
        assertEquals(0x00000000, text.visibleOutlineColor)
    }

    @Test
    fun `a common alignment sets time and date, and is only common if both agree`() {
        val common = ClockWidgetStyle().withCommonAlignment(ClockWidgetAlignment.END)

        assertEquals(ClockWidgetAlignment.END, common.commonAlignment)
        assertEquals(ClockWidgetAlignment.END, common.time.alignment)
        assertEquals(ClockWidgetAlignment.END, common.date.alignment)
        assertEquals(ClockWidgetStyle().note.alignment, common.note.alignment)

        assertNull(common.copy(date = common.date.copy(alignment = ClockWidgetAlignment.START)).commonAlignment)
    }
}
