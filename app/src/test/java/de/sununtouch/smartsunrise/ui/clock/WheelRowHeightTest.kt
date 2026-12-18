package de.sununtouch.smartsunrise.ui.clock

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** The wheel rows must never become 0 high, which made the list build all its rows (issue #30). */
class WheelRowHeightTest {
    @Test
    fun zeroHeightKeepsTheLeastRowHeight() {
        assertEquals(48.dp, wheelRowHeight(0.dp))
    }

    @Test
    fun unboundedHeightKeepsTheLeastRowHeight() {
        assertEquals(48.dp, wheelRowHeight(Dp.Infinity))
    }

    @Test
    fun largerHeightIsKept() {
        assertEquals(58.dp, wheelRowHeight(58.dp))
    }
}
