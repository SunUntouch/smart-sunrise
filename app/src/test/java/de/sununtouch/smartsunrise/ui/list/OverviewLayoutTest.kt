package de.sununtouch.smartsunrise.ui.list

import org.junit.Assert.assertEquals
import org.junit.Test

class OverviewLayoutTest {

    @Test
    fun `a phone held upright shows the band above the list`() {
        assertEquals(OverviewLayout.PORTRAIT, OverviewLayout.of(360f, 780f))
        assertEquals(OverviewLayout.PORTRAIT, OverviewLayout.of(411f, 915f))
    }

    @Test
    fun `a phone in landscape shows the sky beside the list`() {
        assertEquals(OverviewLayout.LANDSCAPE, OverviewLayout.of(800f, 360f))
        assertEquals(OverviewLayout.LANDSCAPE, OverviewLayout.of(915f, 411f))
    }

    @Test
    fun `a tablet in landscape shows the editor beside the list`() {
        assertEquals(OverviewLayout.TWO_PANE, OverviewLayout.of(1280f, 800f))
    }

    @Test
    fun `a window just wider than 840 dp keeps one column, as the editor would be too narrow beside the list`() {
        assertEquals(OverviewLayout.PORTRAIT, OverviewLayout.of(880f, 1000f))
        assertEquals(OverviewLayout.TWO_PANE, OverviewLayout.of(900f, 1000f))
    }

    @Test
    fun `a tablet held upright keeps one column, with the rail`() {
        assertEquals(OverviewLayout.PORTRAIT, OverviewLayout.of(800f, 1280f))
    }

    @Test
    fun `a narrow window is upright even when it is low`() {
        assertEquals(OverviewLayout.PORTRAIT, OverviewLayout.of(500f, 400f))
    }
}
