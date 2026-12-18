package de.sununtouch.smartsunrise.ui.games

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A game gives way to a ringing alarm or timer (#65), and plays in a portrait-like box in landscape. */
class GameGiveWayTest {

    @Test
    fun onlyATimerThatStartsToRingCounts() {
        assertFalse(startsRinging(before = emptySet(), now = emptySet()))
        assertTrue(startsRinging(before = emptySet(), now = setOf(3L)))
        assertTrue(startsRinging(before = setOf(3L), now = setOf(3L, 4L)))
        assertFalse(startsRinging(before = setOf(3L, 4L), now = setOf(4L)))
    }

    @Test
    fun ringingPausesARunningRoundAndWeiterGoesOn() {
        val session = GameSession(GamePhase.PLAYING)
        session.pause()
        assertEquals(GamePhase.PAUSED, session.phase)
        // "Weiter" while it still rings: the pause comes only with the change to ringing, so the game goes on.
        session.start()
        assertEquals(GamePhase.PLAYING, session.phase)
    }

    @Test
    fun ringingDoesNotTouchTheStartOrEndCard() {
        val ready = GameSession()
        ready.pause()
        assertEquals(GamePhase.READY, ready.phase)
        val over = GameSession(GamePhase.OVER)
        over.pause()
        assertEquals(GamePhase.OVER, over.phase)
    }

    @Test
    fun theFieldIsNarrowedOnlyInLandscape() {
        assertEquals(360.dp, fieldBoxWidth(360.dp, 700.dp))
        assertEquals(210.dp, fieldBoxWidth(800.dp, 280.dp))
        // A field only a little wider than high still gets the portrait-like box.
        assertEquals(360.dp, fieldBoxWidth(500.dp, 480.dp))
    }

    @Test
    fun anUprightFieldNarrowsOnlyForAKeptRoundThatNeedsMoreHeight() {
        // A round laid out 1.6 widths high still fits a field of 360 x 700, so the whole width stays.
        assertEquals(360.dp, fieldBoxWidth(360.dp, 700.dp, keepHeight = 1.6f))
        // In a field of 360 x 480 it needs a box of 300 dp, so that its things keep inside.
        assertEquals(300.dp, fieldBoxWidth(360.dp, 480.dp, keepHeight = 1.6f))
    }

    @Test
    fun theMotifOfATilePictureFitsWhole() {
        // The draft's space is 160 x 84: a wide tile scales by its height, a high one by its width.
        assertEquals(1f, artFitFactor(320f, 84f), 0.001f)
        assertEquals(0.5f, artFitFactor(80f, 84f), 0.001f)
        assertEquals(2f, artFitFactor(320f, 168f), 0.001f)
    }
}
