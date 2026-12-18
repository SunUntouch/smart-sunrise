package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MandelbrotZoomTest {

    private val width = 40
    private val height = 80

    private fun waves(view: MandelbrotView): FloatArray {
        val waves = FloatArray(width * height)
        MandelbrotZoom().fill(waves, width, height, view, overscan = 1.2f)
        return waves
    }

    @Test
    fun `every picture goes twice as deep as the one before`() {
        val zoom = MandelbrotZoom()

        assertEquals(zoom.viewAt(0).level + 1, zoom.viewAt(1).level)
        assertEquals(zoom.viewAt(0).target, zoom.viewAt(1).target)
    }

    @Test
    fun `it moves on to another place after the deepest picture`() {
        val zoom = MandelbrotZoom()
        val next = zoom.viewAt(MandelbrotZoom.LEVELS_PER_TARGET)

        assertNotEquals(zoom.viewAt(0).target, next.target)
        assertEquals(zoom.viewAt(0).level, next.level)
    }

    @Test
    fun `the zoom starts at the chosen depth`() {
        val zoom = MandelbrotZoom(levelsPerTarget = 3, firstLevel = 10)

        assertEquals(10, zoom.viewAt(0).level)
        assertEquals(12, zoom.viewAt(2).level)
        assertEquals(10, zoom.viewAt(3).level)
    }

    @Test
    fun `a shorter stay moves on to the next place sooner`() {
        val zoom = MandelbrotZoom(levelsPerTarget = 5)

        assertEquals(zoom.viewAt(0).target, zoom.viewAt(4).target)
        assertNotEquals(zoom.viewAt(4).target, zoom.viewAt(5).target)
        assertEquals(zoom.viewAt(0).level, zoom.viewAt(5).level)
    }

    @Test
    fun `it runs through all places and starts over`() {
        val zoom = MandelbrotZoom()
        val round = MandelbrotZoom.LEVELS_PER_TARGET * MandelbrotZoom.TARGETS.size

        assertEquals(zoom.viewAt(0), zoom.viewAt(round))
    }

    @Test
    fun `filling the rows in parts gives the same picture`() {
        val zoom = MandelbrotZoom()
        val view = zoom.viewAt(3)
        val whole = FloatArray(width * height)
        val parts = FloatArray(width * height)

        zoom.fill(whole, width, height, view, overscan = 1f)
        zoom.fill(parts, width, height, view, overscan = 1f, rows = 30 until height)
        zoom.fill(parts, width, height, view, overscan = 1f, rows = 0 until 30)

        assertTrue(whole.contentEquals(parts))
    }

    @Test
    fun `the rings setting changes the picture`() {
        val view = MandelbrotZoom().viewAt(0)
        val normal = FloatArray(width * height)
        val fine = FloatArray(width * height)

        MandelbrotZoom(ringsPercent = 100).fill(normal, width, height, view, overscan = 1f)
        MandelbrotZoom(ringsPercent = 200).fill(fine, width, height, view, overscan = 1f)

        assertTrue(!normal.contentEquals(fine))
        assertTrue(fine.all { it in 0f..1f })
    }

    @Test
    fun `seeds start at different places`() {
        val firstViews = (0 until 40).map { MandelbrotZoom(it).viewAt(0).target }.toSet()

        assertTrue(firstViews.size > 1)
    }

    @Test
    fun `all values stay in the range of the palette`() {
        MandelbrotZoom.TARGETS.forEach { target ->
            assertTrue(waves(MandelbrotView(target, 8)).all { it in 0f..1f })
        }
    }

    /** A picture without structure would leave the screen dark or flat for the seconds it is shown. */
    @Test
    fun `every picture of every place shows shapes`() {
        MandelbrotZoom.TARGETS.forEach { target ->
            // All depths that the two settings can reach together.
            val levels = 0 until MandelbrotZoom.MAX_FIRST_LEVEL + MandelbrotZoom.MAX_LEVELS_PER_TARGET
            levels.forEach { level ->
                val waves = waves(MandelbrotView(target, level))
                val inside = waves.count { it == 0f }
                val distinct = waves.map { (it * 20).toInt() }.toSet().size

                assertTrue("$target at level $level is mostly inside: $inside", inside < waves.size * 0.7)
                assertTrue("$target at level $level is flat: $distinct", distinct >= 4)
            }
        }
    }
}
