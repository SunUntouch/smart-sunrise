package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastRuleTest {

    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()
    private val grey = 0xFF777777.toInt()

    @Test
    fun `the brightest and darkest point are found`() {
        assertEquals(white, ContrastRule.brightest(listOf(black, grey, white)))
        assertEquals(black, ContrastRule.darkest(listOf(black, grey, white)))
    }

    @Test
    fun `light text is measured at the brightest point behind it`() {
        // White on black is 21:1, but the grey part behind it decides.
        val worst = ContrastRule.worstContrast(white, listOf(black, grey))
        assertEquals(ReadableColor.contrast(white, grey), worst, 1e-9)
    }

    @Test
    fun `text needs 4,5 to 1 and graphics 3 to 1`() {
        // #777 on white is about 4.48:1: enough for an outline, not for text.
        assertFalse(ContrastRule.isReadableText(grey, listOf(white)))
        assertTrue(ContrastRule.isVisibleGraphic(grey, listOf(white)))
        assertTrue(ContrastRule.isReadableText(black, listOf(white, grey)))
    }

    @Test
    fun `a translucent card is composited over the sky`() {
        assertEquals(grey, ContrastRule.composite(grey, 1.0, white))
        assertEquals(white, ContrastRule.composite(grey, 0.0, white))
        val half = ContrastRule.composite(black, 0.5, white)
        assertEquals(0xFF808080.toInt(), half)
    }
}
