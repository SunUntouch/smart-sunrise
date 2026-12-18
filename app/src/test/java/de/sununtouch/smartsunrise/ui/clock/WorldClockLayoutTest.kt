package de.sununtouch.smartsunrise.ui.clock

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Tile columns of the world clock (UH2, F6) and choosing a dot on its map (UH3). */
class WorldClockLayoutTest {
    @Test
    fun phoneGetsTwoTileColumns() {
        assertEquals(2, tileColumns(328.dp, 1f))
    }

    @Test
    fun largeFontOnPhoneGetsOneColumn() {
        assertEquals(1, tileColumns(328.dp, 2f))
    }

    @Test
    fun wideScreenGetsAtMostFourColumns() {
        assertEquals(4, tileColumns(688.dp, 1f))
        assertEquals(4, tileColumns(1200.dp, 1f))
    }

    @Test
    fun smallFontDoesNotGiveMoreColumns() {
        assertEquals(2, tileColumns(328.dp, 0.85f))
    }

    @Test
    fun tapChoosesTheNearestDotWithinReach() {
        val dots = listOf("Tokyo" to Offset(100f, 100f), "Here" to Offset(110f, 100f), "Unknown" to null)
        assertEquals("Here", nearestMark(dots, Offset(108f, 102f), 30f))
    }

    @Test
    fun tapFarFromEveryDotChoosesNothing() {
        val dots = listOf("Tokyo" to Offset(100f, 100f))
        assertNull(nearestMark(dots, Offset(200f, 200f), 30f))
    }
}
