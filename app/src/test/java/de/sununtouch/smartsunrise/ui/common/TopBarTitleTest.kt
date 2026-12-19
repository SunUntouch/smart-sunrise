package de.sununtouch.smartsunrise.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test

class TopBarTitleTest {

    @Test
    fun `a hyphen between letters gets a break opportunity after it`() {
        assertEquals("Stoppuhr-\u200BEinstellungen", breakableAtHyphens("Stoppuhr-Einstellungen"))
        assertEquals("Aussehen des Uhr-\u200BWidgets", breakableAtHyphens("Aussehen des Uhr-Widgets"))
        assertEquals("Sonnenaufgang-\u200BHüpfer", breakableAtHyphens("Sonnenaufgang-Hüpfer"))
    }

    @Test
    fun `titles without a hyphen in a word stay as they are`() {
        listOf("Anfragen anderer Apps", "Sonnen-2048", "Timer - 5 min", "-5", "Stopwatch settings").forEach {
            assertEquals(it, breakableAtHyphens(it))
        }
    }
}
