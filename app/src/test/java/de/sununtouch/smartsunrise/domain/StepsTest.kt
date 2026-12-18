package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StepsTest {

    private val steps = Steps(min = 0, max = 5)

    @Test
    fun `steps by one inside the range`() {
        assertEquals(3, steps.increase(2))
        assertEquals(1, steps.decrease(2))
    }

    @Test
    fun `stops at both ends`() {
        assertFalse(steps.canDecrease(0))
        assertFalse(steps.canIncrease(5))
        assertEquals(0, steps.decrease(0))
        assertEquals(5, steps.increase(5))
        assertTrue(steps.canDecrease(5))
        assertTrue(steps.canIncrease(0))
    }

    @Test
    fun `brings a value from outside back into the range`() {
        assertEquals(5, steps.decrease(9))
        assertEquals(0, steps.increase(-4))
    }

    @Test
    fun `repeats go from the highest number to until stopped and back`() {
        assertEquals(RingBehavior.UNTIL_STOPPED, Steps.REPEATS.increase(10))
        assertEquals(10, Steps.REPEATS.decrease(RingBehavior.UNTIL_STOPPED))
        assertFalse(Steps.REPEATS.canIncrease(RingBehavior.UNTIL_STOPPED))
        assertTrue(Steps.REPEATS.canDecrease(RingBehavior.UNTIL_STOPPED))
    }

    @Test
    fun `repeats stop at none`() {
        assertFalse(Steps.REPEATS.canDecrease(0))
        assertEquals(0, Steps.REPEATS.decrease(0))
        assertEquals(1, Steps.REPEATS.increase(0))
    }

    @Test
    fun `a stored number above the highest steps down to it, not to no limit`() {
        assertEquals(5, Steps.SNOOZE_LIMIT.decrease(7))
        assertEquals(10, Steps.REPEATS.decrease(15))
        assertTrue(Steps.SNOOZE_LIMIT.canDecrease(7))
    }

    @Test
    fun `the snooze limit puts no limit after the highest number, not before the lowest`() {
        assertEquals(0, Steps.SNOOZE_LIMIT.increase(5))
        assertEquals(5, Steps.SNOOZE_LIMIT.decrease(0))
        assertFalse(Steps.SNOOZE_LIMIT.canIncrease(0))
        assertFalse(Steps.SNOOZE_LIMIT.canDecrease(1))
        assertEquals(2, Steps.SNOOZE_LIMIT.increase(1))
    }
}
