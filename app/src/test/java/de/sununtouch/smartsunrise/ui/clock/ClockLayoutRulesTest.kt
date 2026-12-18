package de.sununtouch.smartsunrise.ui.clock

import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.domain.ReadableColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When timer and stopwatch go side by side, and the text color on a clock of its own color. */
class ClockLayoutRulesTest {
    @Test
    fun phoneHeldSidewaysNextToTheRailGoesSideBySide() {
        assertTrue(isSideBySide(720.dp, 360.dp))
        assertTrue(isSideBySide(1200.dp, 800.dp))
    }

    @Test
    fun narrowOrUprightScreensStack() {
        // A small phone held sideways next to the rail, split screen, and upright.
        assertFalse(isSideBySide(560.dp, 360.dp))
        assertFalse(isSideBySide(411.dp, 300.dp))
        assertFalse(isSideBySide(360.dp, 780.dp))
    }

    @Test
    fun timerGoesSideBySideOnASmallPhoneHeldSidewaysButNotInSplitScreen() {
        assertTrue(isSideBySide(560.dp, 336.dp, TIMER_SIDE_BY_SIDE_MIN_WIDTH))
        assertFalse(isSideBySide(411.dp, 300.dp, TIMER_SIDE_BY_SIDE_MIN_WIDTH))
    }

    @Test
    fun mediumBlueGetsBlackText() {
        // White on #2196F3 only reaches about 3.1:1.
        val blue = 0xFF2196F3.toInt()
        assertEquals(BLACK, clockTextColor(blue))
        assertTrue(ReadableColor.contrast(clockTextColor(blue), blue) >= 4.5)
    }

    @Test
    fun darkColorsGetWhiteTextAndLightOnesBlack() {
        assertEquals(WHITE, clockTextColor(0xFF1A237E.toInt()))
        assertEquals(BLACK, clockTextColor(0xFFFFEB3B.toInt()))
    }

    @Test
    fun seeThroughColorsCountAsOpaque() {
        assertEquals(clockTextColor(0xFF2196F3.toInt()), clockTextColor(0x802196F3.toInt()))
    }

    private companion object {
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
    }
}
