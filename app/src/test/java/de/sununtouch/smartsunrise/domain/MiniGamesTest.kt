package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MiniGamesTest {

    @Test
    fun `a better score is higher, apart from the reaction time`() {
        assertTrue(MiniGame.SUN_HOPPER.isBetter(5, 4))
        assertFalse(MiniGame.SUN_HOPPER.isBetter(4, 4))
        assertTrue(MiniGame.ROOSTER_DUEL.isBetter(180, 220))
        assertTrue(MiniGame.ROOSTER_DUEL.isBetter(500, null))
    }

    @Test
    fun `scores survive the text they are stored as`() {
        val scores = mapOf(MiniGame.SUN_2048 to 1024, MiniGame.ROOSTER_DUEL to 201)

        assertEquals(scores, MiniGame.scoresFromText(MiniGame.scoresToText(scores)))
        assertEquals(mapOf(MiniGame.EARLY_BIRD to 3), MiniGame.scoresFromText("EARLY_BIRD=3;GONE=4;SUN_HOPPER=x"))
    }

    @Test
    fun `the sun falls, rises on a tap, and ends when it leaves the sky`() {
        val game = SunHopper(height = 2f, random = Random(1))
        game.step(1f)
        assertEquals(1f, game.sunY)

        game.flap()
        game.step(0.1f)
        assertTrue(game.sunY < 1f)

        repeat(200) { game.step(0.05f) }
        assertTrue(game.isOver)
    }

    @Test
    fun `passing a pair of clouds is a point`() {
        val game = SunHopper(height = 2f, random = Random(3))
        game.flap()
        // Keeps the sun in the middle of each gap, as a perfect player would.
        var steps = 0
        while (game.score == 0 && !game.isOver && steps < 2000) {
            val gap = game.clouds.firstOrNull { !it.isPassed }?.gapCenter ?: 1f
            if (game.sunY > gap && game.velocity > -0.2f) game.flap()
            game.step(0.01f)
            steps++
        }
        assertEquals(1, game.score)
    }

    @Test
    fun `a clock tapped in time is a point, and three that ring out end the hunt`() {
        val game = SnoozeHunt(height = 2f, random = Random(2))
        game.step(0.01f)
        val clock = game.clocks.single()

        assertTrue(game.tap(clock.x, clock.y))
        assertEquals(1, game.score)
        assertFalse(game.tap(clock.x, clock.y))

        repeat(2000) { game.step(0.01f) }
        assertTrue(game.isOver)
        assertTrue(game.misses >= SnoozeHunt.MAX_MISSES)
    }

    @Test
    fun `the bird catches worms and loses lives to clocks`() {
        val game = EarlyBird(height = 2f, random = Random(5))
        var caughtWorm = false
        repeat(3000) {
            // Follows the lowest worm and avoids nothing, so clocks cost lives in the end.
            game.items.filter { it.isWorm }.maxByOrNull { it.y }?.let { game.moveBird(it.x) }
            game.step(0.01f)
            if (game.score > 0) caughtWorm = true
        }
        assertTrue(caughtWorm)
        assertTrue(game.lives < EarlyBird.LIVES)
    }

    @Test
    fun `a tap while waiting is too early, and after the ring it counts`() {
        val duel = RoosterDuel(Random(1))
        duel.start(now = 0)
        assertNull(duel.tap(now = 100))
        assertEquals(RoosterDuel.State.TooEarly, duel.state)

        duel.start(now = 0)
        val ringsAt = (duel.state as RoosterDuel.State.Waiting).ringsAt
        duel.update(now = ringsAt)
        assertEquals(230, duel.tap(now = ringsAt + 230))
    }

    @Test
    fun `equal tiles merge once into the next level, and a move without change adds nothing`() {
        val game = Sun2048(Random(1))
        game.setBoard(intArrayOf(1, 1, 1, 1, 2, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 3))

        assertTrue(game.move(Sun2048.Direction.LEFT))
        // The new tile may land anywhere free, so only the merged ones are certain.
        assertArrayEquals(intArrayOf(2, 2), game.board.copyOfRange(0, 2))
        assertEquals(3, game.board[4])
        assertEquals(4 + 4 + 8, game.score)

        game.setBoard(intArrayOf(1, 2, 3, 4, 2, 3, 4, 5, 3, 4, 5, 6, 4, 5, 6, 7))
        assertFalse(game.move(Sun2048.Direction.LEFT))
        assertTrue(game.isOver)
    }

    @Test
    fun `a new game starts with two tiles`() {
        assertEquals(2, Sun2048(Random(4)).board.count { it > 0 })
    }
}
