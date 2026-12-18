package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class NewGamesTest {

    @Test
    fun `the time sense adds up how far each of five rounds was off`() {
        val game = TimeSense(Random(1))
        repeat(TimeSense.ROUNDS) {
            val target = game.targetMillis
            assertTrue(target in 3_000..10_000)
            game.start(0)
            assertEquals(100, game.stop(target + 100L))
        }

        assertTrue(game.isOver)
        assertEquals(500, game.total)
        assertNull(game.stop(1))
    }

    @Test
    fun `a paused round of the time sense counts nothing`() {
        val game = TimeSense()
        game.start(0)
        game.cancel()

        assertFalse(game.isRunning)
        assertNull(game.stop(5_000))
        assertTrue(game.differences.isEmpty())
    }

    @Test
    fun `the stars keep apart, and a sign drawn right grows by one star`() {
        val game = StarSigns(2f, Random(4))
        game.stars.forEachIndexed { index, star ->
            game.stars.drop(index + 1).forEach { other -> assertTrue(hypot(star.x - other.x, star.y - other.y) >= 0.2f) }
        }

        val length = game.sequence.size
        game.sequence.dropLast(1).forEach { assertEquals(StarSigns.Outcome.NEXT, game.press(it)) }
        assertEquals(StarSigns.Outcome.ROUND_DONE, game.press(game.sequence.last()))
        assertEquals(1, game.score)
        assertEquals(length + 1, game.sequence.size)
        assertTrue(game.sequence.zipWithNext().none { (a, b) -> a == b })
    }

    @Test
    fun `a wrong star ends the signs`() {
        val game = StarSigns(2f, Random(4))
        val wrong = (0 until StarSigns.STAR_COUNT).first { it != game.sequence.first() }

        assertEquals(StarSigns.Outcome.WRONG, game.press(wrong))
        assertTrue(game.isOver)
    }

    @Test
    fun `a sheep tapped right over the fence is worth two, a near one one, and a missed jump counts`() {
        val game = SheepCount()
        game.step(game.nextBeat)
        assertEquals(SheepCount.Judgement.PERFECT, game.tap())

        game.step(game.nextBeat - game.time + 0.15f)
        assertEquals(SheepCount.Judgement.GOOD, game.tap())
        assertEquals(SheepCount.PERFECT_POINTS + 1, game.score)

        // No tap at the next jump.
        assertTrue(game.step(game.nextBeat - game.time + SheepCount.GOOD_WINDOW + 0.01f))
        assertEquals(1, game.misses)
        assertTrue(game.interval < SheepCount.FIRST_INTERVAL)
    }

    @Test
    fun `a tap between two jumps is a miss and leaves the next jump as it is`() {
        val game = SheepCount()
        val beat = game.nextBeat

        assertEquals(SheepCount.Judgement.MISS, game.tap())
        assertEquals(1, game.misses)
        assertEquals(beat, game.nextBeat, 0f)
    }

    @Test
    fun `a mirror turns the light as its slant says`() {
        assertEquals(LightBeam.Direction.UP, LightBeam.turn(LightBeam.Direction.RIGHT, slant = true))
        assertEquals(LightBeam.Direction.DOWN, LightBeam.turn(LightBeam.Direction.RIGHT, slant = false))
        assertEquals(LightBeam.Direction.LEFT, LightBeam.turn(LightBeam.Direction.DOWN, slant = true))
    }

    @Test
    fun `every level of the light beam starts unsolved, and its own mirrors can solve it`() {
        repeat(30) { seed ->
            val game = LightBeam(Random(seed))
            assertFalse(game.isSolved)
            assertTrue(game.mirrors.size >= 2)
            // Tries every setting of the mirrors, which are few enough on the first level.
            val cells = game.mirrors.keys.toList()
            val solvable = (0 until (1 shl cells.size)).any { mask ->
                cells.forEachIndexed { index, cell -> game.mirrors[cell] = (mask shr index) and 1 == 1 }
                game.isSolved
            }
            assertTrue("seed $seed", solvable)
        }
    }

    @Test
    fun `solving a level moves on, and the time running out ends the game`() {
        val game = LightBeam(Random(2))
        val cells = game.mirrors.keys.toList()
        val mask = (0 until (1 shl cells.size)).first { mask ->
            cells.forEachIndexed { index, cell -> game.mirrors[cell] = (mask shr index) and 1 == 1 }
            game.isSolved
        }
        // Back one mirror, then the tap that solves it.
        val last = cells.last()
        game.mirrors[last] = !(((mask shr cells.lastIndex) and 1) == 1)
        game.tap(last)
        assertEquals(1, game.level)

        game.step(1_000f)
        assertTrue(game.isOver)
    }
}
