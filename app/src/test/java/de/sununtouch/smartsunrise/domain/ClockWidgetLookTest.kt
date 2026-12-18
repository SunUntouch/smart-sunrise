package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockWidgetLookTest {
    private val widths = ClockWidgetWidths(time = 2.8f, shortDate = 6f, longDate = 12f)

    private fun look(width: Float, height: Float, size: ClockWidgetDateSize = ClockWidgetDateSize.MEDIUM) =
        ClockWidgetLook.forSize(width, height, widths, size)

    @Test
    fun `a tiny widget only shows the time`() {
        assertEquals(ClockWidgetDate.NONE, look(70f, 50f).date)
        assertEquals(0f, look(70f, 50f).dateSize)
    }

    @Test
    fun `more room shows more of the date`() {
        assertEquals(ClockWidgetDate.SHORT, look(150f, 110f).date)
        assertEquals(ClockWidgetDate.LONG, look(300f, 180f).date)
    }

    @Test
    fun `the time grows with the room, up to very large`() {
        val sizes = listOf(70f, 150f, 300f, 600f).map { look(it, it).timeSize }

        assertEquals(sizes.sorted(), sizes)
        assertTrue(sizes.last() > 150f)
    }

    @Test
    fun `the date keeps the chosen proportion to the time`() {
        for (size in ClockWidgetDateSize.entries) {
            val result = look(400f, 300f, size)

            assertEquals(ClockWidgetDate.LONG, result.date)
            assertTrue(result.dateSize <= result.timeSize * size.shareOfTime + 0.01f)
        }
        assertTrue(look(800f, 400f, ClockWidgetDateSize.SMALL).dateSize < look(800f, 400f, ClockWidgetDateSize.LARGE).dateSize)
    }

    @Test
    fun `a wider font makes the time smaller instead of cutting it off`() {
        val wide = ClockWidgetLook.forSize(200f, 400f, widths.copy(time = 4f), ClockWidgetDateSize.MEDIUM)

        assertTrue(wide.timeSize < look(200f, 400f).timeSize)
    }

    @Test
    fun `a wide and low widget puts the date beside the time`() {
        assertTrue(look(400f, 90f).isSideBySide)
    }

    @Test
    fun `a very low and wide widget still shows the date`() {
        for (height in listOf(50f, 60f)) {
            val result = look(360f, height)

            assertTrue(result.isSideBySide)
            assertTrue(result.date != ClockWidgetDate.NONE)
        }
    }

    @Test
    fun `a tall widget keeps the date below the time`() {
        assertFalse(look(200f, 400f).isSideBySide)
    }

    @Test
    fun `everything fits at any size and a date stays readable`() {
        for (size in ClockWidgetDateSize.entries) {
            for (width in 40..800 step 20) {
                for (height in 40..800 step 20) {
                    val result = look(width.toFloat(), height.toFloat(), size)
                    val roomWidth = width - ClockWidgetLook.PADDING + 0.01f
                    val roomHeight = height - ClockWidgetLook.PADDING + 0.01f
                    val name = "$width x $height at $size"

                    if (result.date != ClockWidgetDate.NONE) assertTrue("date too small, $name", result.dateSize >= 14f)
                    if (result.isSideBySide) {
                        assertTrue("time too wide, $name", result.timeSize * widths.time <= roomWidth / 2)
                        assertTrue("time too high, $name", result.timeSize * 1.2f <= roomHeight)
                        assertTrue("date too high, $name", result.dateSize * 1.2f <= roomHeight)
                    } else {
                        assertTrue("time too wide, $name", result.timeSize * widths.time <= roomWidth)
                        assertTrue("too high, $name", (result.timeSize + result.dateSize) * 1.2f <= roomHeight)
                    }
                    val dateWidth = when (result.date) {
                        ClockWidgetDate.LONG -> widths.longDate
                        ClockWidgetDate.SHORT -> widths.shortDate
                        ClockWidgetDate.NONE -> 0f
                    }
                    val dateRoom = if (result.isSideBySide) roomWidth / 2 else roomWidth
                    assertTrue("date too wide, $name", result.dateSize * dateWidth <= dateRoom)
                }
            }
        }
    }

    @Test
    fun `the group only gets padding if it does not fill the height`() {
        val tall = look(200f, 600f)
        assertFalse(tall.isSideBySide)
        assertTrue(tall.groupPadding(600f, ClockWidgetTimeSize.LARGE) > 0f)

        val filling = look(900f, 300f)
        assertFalse(filling.isSideBySide)
        assertEquals(0f, filling.groupPadding(300f, ClockWidgetTimeSize.LARGE), 0.01f)

        assertEquals(0f, look(400f, 90f).groupPadding(90f, ClockWidgetTimeSize.LARGE))
        assertEquals(0f, look(70f, 50f).groupPadding(50f, ClockWidgetTimeSize.LARGE))
    }

    @Test
    fun `a smaller time setting makes the time smaller and leaves room around it`() {
        val large = ClockWidgetLook.forSize(400f, 300f, widths, ClockWidgetDateSize.MEDIUM, ClockWidgetTimeSize.LARGE)
        val small = ClockWidgetLook.forSize(400f, 300f, widths, ClockWidgetDateSize.MEDIUM, ClockWidgetTimeSize.SMALL)

        assertTrue(small.timeSize < large.timeSize)
        assertEquals(0f to 0f, large.timeFramePadding(400f, 300f, widths, ClockWidgetTimeSize.LARGE))
        assertTrue(small.timeFramePadding(400f, 300f, widths, ClockWidgetTimeSize.SMALL).first > 0f)
    }

    @Test
    fun `a small time always keeps its room at any height`() {
        for (size in listOf(ClockWidgetTimeSize.SMALL, ClockWidgetTimeSize.MEDIUM)) {
            for (height in 40..800 step 10) {
                val result = ClockWidgetLook.forSize(300f, height.toFloat(), widths, ClockWidgetDateSize.MEDIUM, size)
                val (_, frame) = result.timeFramePadding(300f, height.toFloat(), widths, size)
                val dateHeight = if (result.isSideBySide) 0f else result.dateSize * 1.2f
                val left = height - ClockWidgetLook.PADDING - dateHeight - 2 * frame - 2 * result.groupPadding(height.toFloat(), size)

                assertTrue("no room for the time at $height", left >= result.timeSize * 1.2f - 0.01f)
            }
        }
    }

    @Test
    fun `the text of the user needs a minimum size and stays away from a low widget`() {
        assertFalse(ClockWidgetLook.hasRoomForNote(400f, 80f, ClockWidgetNotePosition.BELOW))
        assertFalse(ClockWidgetLook.hasRoomForNote(80f, 300f, ClockWidgetNotePosition.ABOVE))
        assertTrue(ClockWidgetLook.hasRoomForNote(200f, 150f, ClockWidgetNotePosition.BELOW))

        assertTrue(ClockWidgetLook.hasRoomForNote(400f, 80f, ClockWidgetNotePosition.LEFT))
        assertFalse(ClockWidgetLook.hasRoomForNote(150f, 300f, ClockWidgetNotePosition.RIGHT))
        assertFalse(ClockWidgetLook.hasRoomForNote(400f, 40f, ClockWidgetNotePosition.RIGHT))
    }
}
