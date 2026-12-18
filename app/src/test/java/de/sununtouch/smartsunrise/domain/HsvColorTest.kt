package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class HsvColorTest {

    /** Opening the picker and confirming must not change a color, however slightly. */
    @Test
    fun `every color survives the conversion unchanged`() {
        for (red in 0..255 step 15) {
            for (green in 0..255 step 15) {
                for (blue in 0..255 step 15) {
                    val argb = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
                    assertEquals(argb, HsvColor.fromArgb(argb).toArgb())
                }
            }
        }
    }

    @Test
    fun `the preset colors survive the conversion unchanged`() {
        listOf(0xFF8B0000, 0xFFFF4500, 0xFFFF8C00, 0xFFFFB74D, 0xFFFFF3E0, 0xFF7B1FA2, 0xFF4FC3F7)
            .map { it.toInt() }
            .forEach { assertEquals(it, HsvColor.fromArgb(it).toArgb()) }
    }

    @Test
    fun `hues sit on the wheel clockwise from red`() {
        assertEquals(0xFFFF0000.toInt(), HsvColor(0f, 1f, 1f).toArgb())
        assertEquals(0xFF00FF00.toInt(), HsvColor(120f, 1f, 1f).toArgb())
        assertEquals(0xFF0000FF.toInt(), HsvColor(240f, 1f, 1f).toArgb())
    }

    @Test
    fun `the center of the wheel is white`() {
        val center = HsvColor(120f, 1f, 1f).atWheelPoint(0f, 0f, 100f)

        assertEquals(0xFFFFFFFF.toInt(), center.toArgb())
    }

    @Test
    fun `a point below the center is a quarter turn clockwise`() {
        val point = HsvColor(0f, 0f, 1f).atWheelPoint(0f, 50f, 100f)

        assertEquals(90f, point.hue, 0.01f)
        assertEquals(0.5f, point.saturation, 0.01f)
    }

    @Test
    fun `a point above the center has a positive hue`() {
        assertEquals(270f, HsvColor(0f, 0f, 1f).atWheelPoint(0f, -50f, 100f).hue, 0.01f)
    }

    @Test
    fun `a point beyond the edge stays at full saturation`() {
        assertEquals(1f, HsvColor(0f, 0f, 1f).atWheelPoint(300f, 0f, 100f).saturation, 0f)
    }

    @Test
    fun `the wheel position keeps the brightness`() {
        assertEquals(0.4f, HsvColor(0f, 0f, 0.4f).atWheelPoint(10f, 10f, 100f).value, 0f)
    }

    @Test
    fun `black keeps its hue when the brightness comes back`() {
        val blue = HsvColor(240f, 1f, 1f)

        assertEquals(0xFF000000.toInt(), blue.copy(value = 0f).toArgb())
        assertEquals(blue.toArgb(), blue.copy(value = 0f).copy(value = 1f).toArgb())
    }
}
