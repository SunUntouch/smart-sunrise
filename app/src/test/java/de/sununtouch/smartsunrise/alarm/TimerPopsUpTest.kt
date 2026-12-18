package de.sununtouch.smartsunrise.alarm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a ringing timer shows as a heads-up over the app in use (smart-sunrise#64). */
class TimerPopsUpTest {
    @Test
    fun `it pops up over another app`() {
        assertTrue(timerPopsUp(isTimerScreenVisible = false, isAlarmActive = false, hasIsland = false))
    }

    @Test
    fun `it never lies over an alarm, the timer screen or beside the island`() {
        assertFalse(timerPopsUp(isTimerScreenVisible = false, isAlarmActive = true, hasIsland = false))
        assertFalse(timerPopsUp(isTimerScreenVisible = true, isAlarmActive = false, hasIsland = false))
        assertFalse(timerPopsUp(isTimerScreenVisible = false, isAlarmActive = false, hasIsland = true))
    }
}
