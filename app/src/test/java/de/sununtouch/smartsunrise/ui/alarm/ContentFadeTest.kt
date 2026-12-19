package de.sununtouch.smartsunrise.ui.alarm

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which changes of a content color on the alarm screen are taken at once instead of faded. */
class ContentFadeTest {
    @Test
    fun `one shade of the light is taken at once`() {
        assertTrue(isUnseenStep(Color(0xFF0A0200), Color(0xFF0B0200)))
        assertTrue(isUnseenStep(Color(0xFF0A0200), Color(0xFF0C0402)))
    }

    @Test
    fun `an unchanged color is taken at once`() {
        assertTrue(isUnseenStep(Color(0xFF123456), Color(0xFF123456)))
    }

    @Test
    fun `a step of a few shades is faded`() {
        assertFalse(isUnseenStep(Color(0xFF0A0200), Color(0xFF0D0200)))
        assertFalse(isUnseenStep(Color(0xFF404040), Color(0xFF464646)))
    }

    @Test
    fun `the switch from white to black is faded`() {
        assertFalse(isUnseenStep(Color.White, Color.Black))
    }

    @Test
    fun `a veil that stays invisible is taken at once, whatever its color`() {
        assertTrue(isUnseenStep(Color(0xFF0A0200).copy(alpha = 0f), Color(0xFFE03000).copy(alpha = 0f)))
    }

    @Test
    fun `a veil that appears or changes its opacity by one step of 40 is faded`() {
        assertFalse(isUnseenStep(Color(0xFF0A0200).copy(alpha = 0f), Color(0xFF0A0200).copy(alpha = 0.025f)))
        assertFalse(isUnseenStep(Color(0xFF0A0200).copy(alpha = 0.5f), Color(0xFF0A0200).copy(alpha = 0.525f)))
    }
}
