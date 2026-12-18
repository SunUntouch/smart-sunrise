package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The additions of the polished games: kinds of clocks and items, rounds of the duel, and the undo of Sun 2048. */
class MiniGamesMoreTest {

    @Test
    fun `the clouds of the sun hopper come faster with the score, up to a limit`() {
        val game = SunHopper(2f, Random(1))
        val start = game.speed

        game.flap()
        repeat(2_000) {
            game.step(0.01f)
            if (game.sunY > 1.2f) game.flap()
        }

        assertTrue(game.distance > 0f)
        assertTrue(game.speed >= start)
        assertTrue(game.speed <= 0.5f)
    }

    @Test
    fun `quick hits in a row raise the points of each hit`() {
        val game = SnoozeHunt(2f, Random(5))
        var hits = 0
        // Taps each clock as soon as it appears, which is always within the time of a combo.
        repeat(600) {
            game.step(0.02f)
            game.clocks.firstOrNull { it.kind != SnoozeHunt.Kind.CAT }?.let { clock ->
                if (game.tap(clock.x, clock.y)) hits++
            }
            game.clocks.removeAll { it.kind == SnoozeHunt.Kind.CAT }
        }

        assertTrue(hits >= SnoozeHunt.COMBO_STEP)
        assertTrue(game.score > hits)
        assertTrue(game.multiplier in 1..SnoozeHunt.MAX_MULTIPLIER)
    }

    @Test
    fun `tapping a sleeping cat is a miss, and a cat that falls asleep costs nothing`() {
        val game = SnoozeHunt(2f)
        game.clocks += SnoozeHunt.Clock(0.5f, 0.5f, life = 1f, kind = SnoozeHunt.Kind.CAT)

        assertFalse(game.tap(0.5f, 0.5f))
        assertEquals(1, game.misses)

        game.clocks.clear()
        game.clocks += SnoozeHunt.Clock(0.5f, 0.5f, life = 0.01f, kind = SnoozeHunt.Kind.CAT)
        game.step(0.02f)
        assertEquals(1, game.misses)
    }

    @Test
    fun `a golden clock is worth more than a normal one`() {
        val game = SnoozeHunt(2f)
        game.clocks += SnoozeHunt.Clock(0.5f, 0.5f, life = 5f, kind = SnoozeHunt.Kind.GOLDEN)

        assertTrue(game.tap(0.5f, 0.5f))
        assertEquals(SnoozeHunt.GOLDEN_POINTS, game.score)
    }

    @Test
    fun `a big worm is worth more, and coffee slows everything down for a while`() {
        val game = EarlyBird(2f)
        game.moveBird(0.5f)
        game.items += EarlyBird.Item(0.5f, game.birdY, EarlyBird.Kind.BIG_WORM)
        game.step(0.001f)
        assertEquals(EarlyBird.BIG_WORM_POINTS, game.score)

        game.items += EarlyBird.Item(0.5f, game.birdY, EarlyBird.Kind.COFFEE)
        game.step(0.001f)
        assertEquals(EarlyBird.SLOW_SECONDS, game.slowSeconds, 0.01f)
        assertEquals(EarlyBird.LIVES, game.lives)
    }

    @Test
    fun `the duel has five rounds, a false start counts as a second, and the result is the average`() {
        val duel = RoosterDuel(Random(2))
        repeat(RoosterDuel.ROUNDS - 1) {
            duel.start(0)
            val ringsAt = (duel.state as RoosterDuel.State.Waiting).ringsAt
            duel.update(ringsAt)
            duel.tap(ringsAt + 200)
        }
        assertFalse(duel.isOver)
        duel.start(0)
        duel.tap(1)

        assertTrue(duel.isOver)
        assertEquals(listOf(200, 200, 200, 200, RoosterDuel.FALSE_START_MILLIS), duel.times)
        assertEquals((4 * 200 + RoosterDuel.FALSE_START_MILLIS) / 5, duel.average)
    }

    @Test
    fun `in the duel of two the first tap after the ring wins, and a false start gives the round away`() {
        val match = RoosterMatch(Random(3))
        match.start(0)
        assertTrue(match.tap(player = 0, now = 1))
        assertEquals(RoosterMatch.State.RoundWon(1, null, byFalseStart = true), match.state)

        match.start(0)
        match.update(10_000)
        match.tap(player = 0, now = 10_150)
        match.start(0)
        match.update(10_000)
        match.tap(player = 0, now = 10_150)
        assertNull(match.winner)
        match.start(0)
        match.update(10_000)
        match.tap(player = 0, now = 10_150)

        assertEquals(0, match.winner)
        assertArrayEquals(intArrayOf(3, 1), match.wins)
    }

    @Test
    fun `sun 2048 takes back one move per game`() {
        val game = Sun2048(Random(1))
        game.setBoard(intArrayOf(1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0))
        val before = game.board.copyOf()

        assertTrue(game.move(Sun2048.Direction.LEFT))
        assertTrue(game.canUndo)
        assertTrue(game.undo())
        assertArrayEquals(before, game.board)
        assertEquals(0, game.score)

        game.move(Sun2048.Direction.LEFT)
        assertFalse(game.canUndo)
        assertFalse(game.undo())
        assertEquals(2, game.highestLevel)
    }
}
