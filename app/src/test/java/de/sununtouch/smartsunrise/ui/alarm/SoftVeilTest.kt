package de.sununtouch.smartsunrise.ui.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoftVeilTest {

    @Test
    fun `the veil is full behind the whole content`() {
        assertEquals(1f, veilStrength(-20f, -5f, reach = 6f))
        assertEquals(1f, veilStrength(0f, 0f, reach = 6f))
        assertEquals(1f, veilStrength(-20f, 0f, reach = 6f))
    }

    @Test
    fun `the veil only gets weaker outwards and ends without an edge`() {
        var last = 1f
        for (step in 0..60) {
            val strength = veilStrength(step / 10f, -3f, reach = 6f)
            assertTrue("no rise at $step", strength <= last)
            assertTrue("no edge at $step", last - strength < 0.03f)
            last = strength
        }
        assertEquals(0f, last)
        // Around a corner it ends at the same distance.
        assertEquals(0f, veilStrength(4.3f, 4.3f, reach = 6f))
    }
}
