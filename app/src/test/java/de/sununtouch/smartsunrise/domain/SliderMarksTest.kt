package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SliderMarksTest {

    @Test
    fun `a value near a mark is caught, and one further away is left alone`() {
        val marks = SliderMarks.of(30, minor = listOf(60))

        assertEquals(30, marks.snap(32, 0..100))
        assertEquals(60, marks.snap(59, 0..100))
        assertEquals(33, marks.snap(33, 0..100))
    }

    @Test
    fun `the ends of the range stay within reach next to a mark`() {
        val marks = SliderMarks.of(99)

        assertEquals(100, marks.snap(100, 1..100))
        assertEquals(1, SliderMarks.of(2).snap(1, 1..100))
        assertEquals(99, marks.snap(98, 1..100))
    }

    @Test
    fun `marks too close to each other or to a taken place are left out, the default first`() {
        val marks = SliderMarks.of(99, minor = listOf(25, 50, 75, 97))

        val spaced = marks.spacedOut(1..100, width = 99f, spacing = 10f, taken = listOf(99f))

        assertEquals(emptyList<Int>(), spaced.main)
        assertEquals(listOf(25, 50, 75), spaced.minor)
        assertEquals(98, spaced.snap(98, 1..100))
        assertEquals(marks, marks.spacedOut(1..100, width = 0f, spacing = 10f))
    }

    @Test
    fun `the nearest mark wins`() {
        val marks = SliderMarks(main = listOf(100), minor = listOf(103))

        assertEquals(103, marks.snap(102, 0..200))
    }

    @Test
    fun `a short range does not catch at all`() {
        assertEquals(3, SliderMarks.of(2).snap(3, 0..10))
    }

    @Test
    fun `round values skip the ends of the range and repeat the default only once`() {
        assertEquals(listOf(25, 50, 75), SliderMarks.quarters(0..100))
        assertEquals(listOf(15, 30, 45, 60, 75, 90), SliderMarks.every(15, 0..100))
        assertEquals(listOf(60, 120, 180, 240), SliderMarks.every(60, 0..300))
        assertEquals(listOf(25, 75), SliderMarks.of(50, minor = SliderMarks.quarters(0..100)).minor)
    }

    @Test
    fun `marks are known as such`() {
        val marks = SliderMarks.of(10, minor = listOf(20))

        assertTrue(marks.isMark(10))
        assertTrue(marks.isMark(20))
        assertFalse(marks.isMark(15))
    }
}
