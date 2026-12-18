package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DismissTaskTest {

    @Test
    fun `no task is the default, so that existing alarms stop as before`() {
        assertFalse(DismissTask().isEnabled)
        assertFalse(Alarm(time = java.time.LocalTime.NOON).dismissTask.isEnabled)
        assertTrue(DismissTask(DismissTaskKind.SHAKE).isEnabled)
    }

    @Test
    fun `every sum has the answer of its text, and none is below zero`() {
        val random = Random(7)
        DismissTaskLevel.entries.forEach { level ->
            repeat(500) {
                val problem = MathProblem.create(level, random)
                assertEquals(problem.text, evaluate(problem.text), problem.answer)
                assertTrue(problem.answer >= 0)
            }
        }
    }

    @Test
    fun `an answer counts with spaces and leading zeros, but not a wrong one or none`() {
        val problem = MathProblem("3 + 4", 7)

        assertTrue(problem.isSolvedBy(" 07"))
        assertFalse(problem.isSolvedBy("8"))
        assertFalse(problem.isSolvedBy(""))
    }

    @Test
    fun `the sun hits the goal inside its circle only, measured on the real field`() {
        val goal = SunGoal(x = 0.5f, y = 0.3f, radius = 0.1f)

        assertTrue(goal.isHitBy(0.55f, 0.3f, aspect = 1.2f))
        assertFalse(goal.isHitBy(0.65f, 0.3f, aspect = 1.2f))
        // A tenth of the height is more than a tenth of the width on a tall field.
        assertFalse(goal.isHitBy(0.5f, 0.39f, aspect = 1.2f))
    }

    @Test
    fun `goals lie in the sky above the horizon`() {
        val random = Random(3)
        repeat(200) {
            val goal = SunGoal.create(DismissTaskLevel.HARD, random)
            assertTrue(goal.y + goal.radius < SunGoal.HORIZON)
            assertTrue(goal.x - goal.radius > 0f && goal.x + goal.radius < 1f)
        }
    }

    @Test
    fun `a sequence has the length of its level and never the same tile twice in a row`() {
        val random = Random(11)
        DismissTaskLevel.entries.forEach { level ->
            val tiles = TileSequence.create(level, random).tiles
            assertEquals(TileSequence.length(level), tiles.size)
            assertTrue(tiles.zipWithNext().none { (a, b) -> a == b })
            assertTrue(tiles.all { it in 0 until TileSequence.TILE_COUNT })
        }
    }

    @Test
    fun `every tile has its own note, rising from the first to the last`() {
        val notes = (0 until TileSequence.TILE_COUNT).map(TileSequence::noteHz)

        assertEquals(notes.sorted(), notes)
        assertEquals(notes.size, notes.toSet().size)
    }

    @Test
    fun `a wrong tile starts the sequence again, and the right ones finish it`() {
        val sequence = TileSequence(listOf(1, 4, 2))

        assertEquals(TileSequence.Outcome.NEXT, sequence.press(1))
        assertEquals(TileSequence.Outcome.WRONG, sequence.press(2))
        assertEquals(0, sequence.progress)
        assertEquals(TileSequence.Outcome.NEXT, sequence.press(1))
        assertEquals(TileSequence.Outcome.NEXT, sequence.press(4))
        assertEquals(TileSequence.Outcome.DONE, sequence.press(2))
    }

    @Test
    fun `only strong readings count as shakes, and one swing counts once`() {
        val counter = ShakeCounter(needed = 2)
        val gap = ShakeCounter.GAP_MILLIS

        // Lying still, only gravity.
        assertFalse(counter.onReading(0f, 0f, 9.81f, now = 0))
        assertTrue(counter.onReading(25f, 0f, 9.81f, now = 1_000))
        // Still the same swing, as the force has not dropped yet, even after the pause.
        assertFalse(counter.onReading(25f, 0f, 9.81f, now = 1_000 + gap))
        // After it dropped, the next swing counts.
        val start = 2_000L
        assertFalse(counter.onReading(0f, 0f, 9.81f, now = start))
        assertTrue(counter.onReading(-25f, 0f, 9.81f, now = start + 10))
        assertTrue(counter.isDone)
        assertFalse(counter.onReading(0f, 0f, 9.81f, now = 5_000))
        assertFalse(counter.onReading(25f, 0f, 9.81f, now = 6_000))
        assertEquals(2, counter.count)
    }

    @Test
    fun `a second shake right after the first does not count`() {
        val counter = ShakeCounter(needed = 5)

        counter.onReading(25f, 0f, 9.81f, now = 1_000)
        counter.onReading(0f, 0f, 9.81f, now = 1_050)
        assertFalse(counter.onReading(-25f, 0f, 9.81f, now = 1_100))
        counter.onReading(0f, 0f, 9.81f, now = 1_150)
        assertTrue(counter.onReading(-25f, 0f, 9.81f, now = 1_000 + ShakeCounter.GAP_MILLIS))
        assertEquals(2, counter.count)
    }

    /** Works out the sums of [MathProblem], which only use one operator or a product plus a number. */
    private fun evaluate(text: String): Int {
        val parts = text.split(" ")
        var result = parts[0].toInt()
        var index = 1
        while (index < parts.size) {
            val number = parts[index + 1].toInt()
            result = when (parts[index]) {
                "+" -> result + number
                "−" -> result - number
                "×" -> result * number
                else -> error("Unknown operator in $text")
            }
            index += 2
        }
        return result
    }
}
