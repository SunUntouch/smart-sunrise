package de.sununtouch.smartsunrise.ui.clock

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** The ring of a running timer has the size of the draft where it fits, and shrinks only as far as needed (UH4). */
class TimerRingSizeTest {
    @Test
    fun plentyOfRoomGivesTheSizeOfTheDraft() {
        assertEquals(280.dp, timerRingSize(900.dp))
    }

    @Test
    fun lessRoomShrinksTheRing() {
        assertEquals(208.dp, timerRingSize(208.dp))
    }

    @Test
    fun tinyOrUnknownRoomKeepsAUsableRing() {
        assertEquals(160.dp, timerRingSize(40.dp))
        assertEquals(160.dp, timerRingSize((-20).dp))
        assertEquals(280.dp, timerRingSize(Dp.Infinity))
    }
}
