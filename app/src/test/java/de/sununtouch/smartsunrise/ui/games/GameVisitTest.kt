package de.sununtouch.smartsunrise.ui.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

/** The visit of a game keeps its state across a rotation (#66) and drops the state of rounds gone by. */
class GameVisitTest {

    @Test
    fun theSameRoundGetsTheSameState() {
        val visit = GameVisit()
        val board = visit.keep("board", 0) { IntArray(16) }
        assertSame(board, visit.keep("board", 0) { IntArray(16) })
    }

    @Test
    fun aNewRoundGetsNewStateAndDropsTheOld() {
        val visit = GameVisit()
        val first = visit.keep("board", 0) { IntArray(16) }
        visit.keep("reported", 0) { false }
        val second = visit.keep("board", 1) { IntArray(16) }
        assertNotSame(first, second)
        assertEquals(1, visit.size)
    }

    @Test
    fun stateWithoutARoundStaysForTheWholeVisit() {
        val visit = GameVisit()
        val height = visit.keep("height", null) { floatArrayOf(1.8f) }
        visit.keep("board", 0) { 0 }
        visit.keep("board", 1) { 1 }
        assertSame(height, visit.keep("height", null) { floatArrayOf(0f) })
    }

    @Test
    fun theSessionIsKeptWithItsPhase() {
        val visit = GameVisit()
        visit.session.start()
        visit.session.pause()
        assertEquals(GamePhase.PAUSED, visit.session.phase)
    }
}
