package de.sununtouch.smartsunrise.domain

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Stops a hidden stopwatch as close as possible to a given time. A game has [ROUNDS] rounds, and the result is the sum
 * of the differences in milliseconds, so that a lower one is better.
 */
class TimeSense(private val random: Random = Random.Default) {
    /** The time to hit in this round, in milliseconds, from three to ten seconds in steps of half a second. */
    var targetMillis = newTarget()
        private set
    private var startedAt: Long? = null
    val differences = mutableListOf<Int>()
    val isRunning: Boolean get() = startedAt != null
    val isOver: Boolean get() = differences.size >= ROUNDS
    val total: Int get() = differences.sum()

    fun start(now: Long) {
        if (!isOver) startedAt = now
    }

    /** Stops the watch, and returns how far off it was, in milliseconds. */
    fun stop(now: Long): Int? {
        val started = startedAt ?: return null
        startedAt = null
        val difference = abs((now - started).toInt() - targetMillis)
        differences += difference
        if (!isOver) targetMillis = newTarget()
        return difference
    }

    /** Ends a running round without a result, as when the game pauses. */
    fun cancel() {
        startedAt = null
    }

    private fun newTarget(): Int = (MIN_STEPS + random.nextInt(STEP_SPREAD + 1)) * STEP_MILLIS

    companion object {
        const val ROUNDS = 5
        private const val STEP_MILLIS = 500
        private const val MIN_STEPS = 6
        private const val STEP_SPREAD = 14
    }
}

/**
 * Stars light up one after the other and are tapped again in the same order, which draws their sign. Every round
 * adds one star, and a wrong star ends the game. The score is the number of signs drawn.
 */
class StarSigns(height: Float, private val random: Random = Random.Default) {
    class Star(val x: Float, val y: Float)

    enum class Outcome { NEXT, ROUND_DONE, WRONG }

    var height = height
        private set
    var stars: List<Star> = place(height)
        private set
    val sequence = mutableListOf<Int>()
    var progress = 0
        private set
    var score = 0
        private set
    var isOver = false
        private set

    init {
        repeat(FIRST_LENGTH) { grow() }
    }

    /** Places the stars anew for the measured height, which is only done before the first tap. */
    fun fit(height: Float) {
        if (height == this.height || score > 0 || progress > 0) return
        this.height = height
        stars = place(height)
    }

    fun press(star: Int): Outcome {
        if (isOver) return Outcome.WRONG
        if (sequence[progress] != star) {
            isOver = true
            return Outcome.WRONG
        }
        progress++
        if (progress < sequence.size) return Outcome.NEXT
        score++
        progress = 0
        grow()
        return Outcome.ROUND_DONE
    }

    /** One more star, never the one before it, so that the sign always goes somewhere. */
    private fun grow() {
        var star: Int
        do {
            star = random.nextInt(STAR_COUNT)
        } while (star == sequence.lastOrNull())
        sequence += star
    }

    /** Spread out over the field, apart from each other far enough to be tapped one by one. */
    private fun place(height: Float): List<Star> {
        val placed = mutableListOf<Star>()
        var tries = 0
        while (placed.size < STAR_COUNT && tries < MAX_TRIES) {
            tries++
            val star = Star(EDGE + random.nextFloat() * (1 - 2 * EDGE), EDGE + random.nextFloat() * (height - 2 * EDGE).coerceAtLeast(0f))
            if (placed.none { hypot(it.x - star.x, it.y - star.y) < MIN_DISTANCE }) placed += star
        }
        // A very small field cannot keep the distance, and then the stars only have to fit.
        while (placed.size < STAR_COUNT) placed += Star(random.nextFloat(), random.nextFloat() * height)
        return placed
    }

    companion object {
        const val STAR_COUNT = 9
        const val TOUCH_RADIUS = 0.09f
        private const val FIRST_LENGTH = 3
        private const val EDGE = 0.1f
        private const val MIN_DISTANCE = 0.2f
        private const val MAX_TRIES = 2_000
    }
}

/**
 * Sheep jump over a fence to a beat, and each jump is tapped at the moment the sheep is over the fence. A tap close to
 * it is worth two points, a near one one point, and a beat without a fitting tap is a miss. Three misses end it, and
 * the beat grows a little quicker with every sheep.
 */
class SheepCount {
    enum class Judgement { PERFECT, GOOD, MISS }

    /** The seconds since the start. */
    var time = 0f
        private set
    var interval = FIRST_INTERVAL
        private set

    /** The moment of the next jump that was not tapped yet. */
    var nextBeat = FIRST_BEAT
        private set
    var score = 0
        private set
    var misses = 0
        private set
    var jumps = 0
        private set
    val isOver: Boolean get() = misses >= MAX_MISSES

    /** Moves on, and counts a beat whose time to be tapped has passed as a miss. Returns whether one was missed. */
    fun step(seconds: Float): Boolean {
        if (isOver) return false
        time += seconds
        if (time <= nextBeat + GOOD_WINDOW) return false
        misses++
        advance()
        return true
    }

    /** Judges a tap against the nearest jump. A tap far from any jump is a miss as well. */
    fun tap(): Judgement {
        if (isOver) return Judgement.MISS
        val offset = abs(time - nextBeat)
        val judgement = when {
            offset <= PERFECT_WINDOW -> Judgement.PERFECT
            offset <= GOOD_WINDOW -> Judgement.GOOD
            else -> Judgement.MISS
        }
        when (judgement) {
            Judgement.PERFECT -> score += PERFECT_POINTS
            Judgement.GOOD -> score++
            Judgement.MISS -> misses++
        }
        // A tap that hits no jump leaves the beat as it is, so that the next jump can still be tapped.
        if (judgement != Judgement.MISS) advance()
        return judgement
    }

    private fun advance() {
        jumps++
        interval = (interval * SPEED_UP).coerceAtLeast(MIN_INTERVAL)
        nextBeat += interval
    }

    companion object {
        const val FIRST_INTERVAL = 1.1f
        private const val FIRST_BEAT = 1.5f
        private const val MIN_INTERVAL = 0.45f
        private const val SPEED_UP = 0.985f
        const val PERFECT_WINDOW = 0.08f
        const val GOOD_WINDOW = 0.18f
        const val PERFECT_POINTS = 2
        const val MAX_MISSES = 3
    }
}

/**
 * Mirrors on a grid lead the light of the morning sun to the window of a sleeping house. A tap turns a mirror between
 * its two slants. Each level is made from a path that reaches the window, whose mirrors are then turned at random, and
 * a few more mirrors stand in the way. The time of a level grows shorter, and the score is the number of levels solved.
 */
class LightBeam(private val random: Random = Random.Default) {
    enum class Direction(val dx: Int, val dy: Int) { RIGHT(1, 0), LEFT(-1, 0), UP(0, -1), DOWN(0, 1) }

    /** A cell of the grid, by column and row. */
    data class Cell(val column: Int, val row: Int)

    var level = 0
        private set
    var size = FIRST_SIZE
        private set

    /** The mirrors by cell: true for one like `/`, false for one like `\`. */
    val mirrors = mutableMapOf<Cell, Boolean>()

    /** The row where the light comes in from the left. */
    var sourceRow = 0
        private set

    /** The cell outside the grid where the window is. */
    var window = Cell(0, 0)
        private set
    var secondsLeft = 0f
        private set

    /** The whole time of the current level, for showing how much of it is left. */
    var levelSeconds = 0f
        private set
    var isOver = false
        private set

    init {
        newLevel()
    }

    /** The cells the light passes, in order, and the cell just outside the grid where it leaves. */
    fun trace(): Pair<List<Cell>, Cell> {
        val passed = mutableListOf<Cell>()
        var cell = Cell(0, sourceRow)
        var direction = Direction.RIGHT
        var steps = 0
        while (cell.column in 0 until size && cell.row in 0 until size && steps < size * size * 2) {
            passed += cell
            mirrors[cell]?.let { slant -> direction = turn(direction, slant) }
            cell = Cell(cell.column + direction.dx, cell.row + direction.dy)
            steps++
        }
        return passed to cell
    }

    val isSolved: Boolean get() = trace().second == window

    /** Turns the mirror of a cell, if there is one, and moves on to the next level once the light reaches the window. */
    fun tap(cell: Cell): Boolean {
        if (isOver) return false
        val slant = mirrors[cell] ?: return false
        mirrors[cell] = !slant
        if (isSolved) {
            level++
            newLevel()
        }
        return true
    }

    fun step(seconds: Float) {
        if (isOver) return
        secondsLeft -= seconds
        if (secondsLeft <= 0f) {
            secondsLeft = 0f
            isOver = true
        }
    }

    /** A path from the light to an edge with a few turns, its mirrors turned at random, and some more in the way. */
    private fun newLevel() {
        size = (FIRST_SIZE + level / LEVELS_PER_SIZE).coerceAtMost(MAX_SIZE)
        levelSeconds = (FIRST_SECONDS - level * SECONDS_LESS).coerceAtLeast(MIN_SECONDS)
        secondsLeft = levelSeconds
        do {
            buildPath()
        } while (mirrors.size < MIN_TURNS)
        val pathCells = trace().first.toSet()
        // The mirrors of the path are turned until the light misses the window, so that there is always work to do.
        var tries = 0
        do {
            mirrors.keys.toList().forEach { cell -> mirrors[cell] = random.nextBoolean() }
            tries++
        } while (isSolved && tries < MAX_SCRAMBLES)
        val free = (0 until size).flatMap { column -> (0 until size).map { row -> Cell(column, row) } } - pathCells
        free.shuffled(random).take(level / 2 + 1).forEach { mirrors[it] = random.nextBoolean() }
        if (isSolved) mirrors[mirrors.keys.first()] = !mirrors.getValue(mirrors.keys.first())
    }

    private fun buildPath() {
        mirrors.clear()
        sourceRow = random.nextInt(size)
        val visited = mutableSetOf<Cell>()
        var cell = Cell(0, sourceRow)
        var direction = Direction.RIGHT
        while (cell.column in 0 until size && cell.row in 0 until size) {
            visited += cell
            val turns = listOf(true, false).map { slant -> slant to turn(direction, slant) }.filter { (_, turned) ->
                val next = Cell(cell.column + turned.dx, cell.row + turned.dy)
                next !in visited && turned != Direction.LEFT
            }
            val ahead = Cell(cell.column + direction.dx, cell.row + direction.dy)
            val mustTurn = ahead in visited
            if (turns.isNotEmpty() && (mustTurn || random.nextFloat() < TURN_SHARE) && cell.column > 0) {
                val (slant, turned) = turns.random(random)
                mirrors[cell] = slant
                direction = turned
            }
            cell = Cell(cell.column + direction.dx, cell.row + direction.dy)
            if (cell in visited) {
                // Ran into itself, which a new try avoids.
                mirrors.clear()
                return
            }
        }
        window = cell
    }

    companion object {
        const val FIRST_SIZE = 5
        private const val MAX_SIZE = 7
        private const val LEVELS_PER_SIZE = 3
        private const val FIRST_SECONDS = 40f
        private const val SECONDS_LESS = 2f
        private const val MIN_SECONDS = 15f
        private const val TURN_SHARE = 0.4f
        private const val MIN_TURNS = 2
        private const val MAX_SCRAMBLES = 50

        /** How a mirror turns the light: `/` sends it up from the left, `\` sends it down. */
        fun turn(direction: Direction, slant: Boolean): Direction = if (slant) {
            when (direction) {
                Direction.RIGHT -> Direction.UP
                Direction.UP -> Direction.RIGHT
                Direction.LEFT -> Direction.DOWN
                Direction.DOWN -> Direction.LEFT
            }
        } else {
            when (direction) {
                Direction.RIGHT -> Direction.DOWN
                Direction.DOWN -> Direction.RIGHT
                Direction.LEFT -> Direction.UP
                Direction.UP -> Direction.LEFT
            }
        }
    }
}
