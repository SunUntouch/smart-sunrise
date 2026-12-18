package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TimerAddAmountTest {

    @Test
    fun `whole minutes read as minutes`() {
        assertEquals(TimerAddAmount(1, 0), TimerAddAmount.of(60))
        assertEquals(TimerAddAmount.Kind.MINUTES, TimerAddAmount.of(600).kind)
    }

    @Test
    fun `less than a minute reads as seconds`() {
        assertEquals(TimerAddAmount(0, 30), TimerAddAmount.of(30))
        assertEquals(TimerAddAmount.Kind.SECONDS, TimerAddAmount.of(10).kind)
    }

    @Test
    fun `a mixed time reads as minutes and seconds`() {
        assertEquals(TimerAddAmount(1, 30), TimerAddAmount.of(90))
        assertEquals(TimerAddAmount.Kind.MINUTES_AND_SECONDS, TimerAddAmount.of(90).kind)
    }

    @Test
    fun `a negative time counts as none`() {
        assertEquals(TimerAddAmount(0, 0), TimerAddAmount.of(-5))
    }
}
