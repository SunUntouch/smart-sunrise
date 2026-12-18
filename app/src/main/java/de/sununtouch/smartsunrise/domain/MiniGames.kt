package de.sununtouch.smartsunrise.domain

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/*
 * The small games behind the logo in the about dialog. Each plays on a field 1 wide and as high as the screen is in
 * relation to its width, with y growing downwards, so that the logic needs no pixels and can be tested. They step by
 * the time since the last frame, in seconds.
 */

/**
 * The games, with whether a lower score is the better one, as for a reaction time. The last ones are no games but the
 * training of the tasks that stopping an alarm can need, timed in milliseconds, with [task] the kind they train.
 */
enum class MiniGame(val lowerIsBetter: Boolean = false, val task: DismissTaskKind? = null) {
    SUN_HOPPER, SNOOZE_HUNT, EARLY_BIRD, ROOSTER_DUEL(lowerIsBetter = true), SUN_2048,
    TIME_SENSE(lowerIsBetter = true), STAR_SIGNS, SHEEP_COUNT, LIGHT_BEAM,
    TRAIN_MATH(lowerIsBetter = true, task = DismissTaskKind.MATH),
    TRAIN_SUN(lowerIsBetter = true, task = DismissTaskKind.SUN_DRAG),
    TRAIN_MEMORY(lowerIsBetter = true, task = DismissTaskKind.MEMORY),
    TRAIN_SHAKE(lowerIsBetter = true, task = DismissTaskKind.SHAKE),
    ;

    val isTraining: Boolean get() = task != null

    fun isBetter(score: Int, best: Int?): Boolean = best == null || if (lowerIsBetter) score < best else score > best

    companion object {
        private const val ENTRY_SEPARATOR = ";"
        private const val PART_SEPARATOR = "="

        fun scoresToText(scores: Map<MiniGame, Int>): String =
            scores.entries.joinToString(ENTRY_SEPARATOR) { "${it.key.name}$PART_SEPARATOR${it.value}" }

        /** Leaves out what it cannot read, so that a broken entry does not cost the others. */
        fun scoresFromText(text: String?): Map<MiniGame, Int> = text.orEmpty().split(ENTRY_SEPARATOR).mapNotNull { entry ->
            val parts = entry.split(PART_SEPARATOR)
            val game = entries.firstOrNull { it.name == parts.getOrNull(0) }
            val score = parts.getOrNull(1)?.toIntOrNull()
            if (parts.size == 2 && game != null && score != null) game to score else null
        }.toMap()
    }
}

/**
 * A sun to keep in the air past clouds with taps. Each pair of clouds passed is a point, and the clouds come a little
 * faster with every point. A touch at the very edge of the sun does not count, as that felt unfair.
 */
class SunHopper(height: Float, private val random: Random = Random.Default) {
    /** The height of the field, which the screen sets once it knows it. */
    var height = height
        private set

    /** A gap between two clouds, at [x] across and around [gapCenter] down. */
    class Clouds(var x: Float, val gapCenter: Float, var isPassed: Boolean = false)

    var sunY = height / 2
        private set

    /** Takes the measured height of the field, which also centers a sun that has not started yet. */
    fun fit(height: Float) {
        this.height = height
        if (!isStarted) sunY = height / 2
    }
    var velocity = 0f
        private set
    val clouds = mutableListOf<Clouds>()
    var score = 0
        private set
    var isStarted = false
        private set
    var isOver = false
        private set

    /** How far the field has moved, for the layers of the background, which move slower. */
    var distance = 0f
        private set

    /** The speed of the clouds now, which grows with the score up to a limit. */
    val speed: Float get() = (SPEED + score * SPEED_PER_POINT).coerceAtMost(MAX_SPEED)

    fun flap() {
        if (isOver) return
        isStarted = true
        velocity = FLAP
    }

    fun step(seconds: Float) {
        if (!isStarted || isOver) return
        velocity += GRAVITY * seconds
        sunY += velocity * seconds
        distance += speed * seconds
        clouds.forEach { it.x -= speed * seconds }
        clouds.removeAll { it.x < -CLOUD_HALF_WIDTH }
        if (clouds.lastOrNull()?.let { it.x < 1 - SPACING } != false) {
            val margin = GAP / 2 + MARGIN
            clouds += Clouds(1 + CLOUD_HALF_WIDTH, margin + random.nextFloat() * (height - 2 * margin))
        }
        clouds.filter { !it.isPassed && it.x + CLOUD_HALF_WIDTH < SUN_X - RADIUS }.forEach {
            it.isPassed = true
            score++
        }
        if (sunY - RADIUS < 0 || sunY + RADIUS > height || clouds.any(::hits)) isOver = true
    }

    private fun hits(clouds: Clouds): Boolean {
        val reach = RADIUS * HIT_SHARE
        return abs(clouds.x - SUN_X) < CLOUD_HALF_WIDTH + reach &&
            (sunY - reach < clouds.gapCenter - GAP / 2 || sunY + reach > clouds.gapCenter + GAP / 2)
    }

    companion object {
        const val SUN_X = 0.25f
        const val RADIUS = 0.045f
        const val GAP = 0.5f
        const val CLOUD_HALF_WIDTH = 0.08f
        private const val GRAVITY = 2.4f
        private const val FLAP = -0.85f
        private const val SPEED = 0.33f
        private const val SPEED_PER_POINT = 0.006f
        private const val MAX_SPEED = 0.5f
        private const val HIT_SHARE = 0.8f
        private const val SPACING = 0.62f
        private const val MARGIN = 0.1f
    }
}

/**
 * Alarm clocks pop up and must be tapped before they ring out. They come faster, and three missed end the game. A rare
 * golden clock is worth more, a sleeping cat must not be tapped, and quick hits in a row raise the points of each hit.
 */
class SnoozeHunt(height: Float, private val random: Random = Random.Default) {
    /** The height of the field, which the screen sets once it knows it. */
    var height = height
        private set

    fun fit(height: Float) {
        this.height = height
    }

    enum class Kind { NORMAL, GOLDEN, CAT }

    class Clock(val x: Float, val y: Float, val life: Float, val kind: Kind = Kind.NORMAL, var age: Float = 0f) {
        val share: Float get() = (age / life).coerceIn(0f, 1f)
    }

    /** How much a hit is worth now: one more for every [COMBO_STEP] quick hits in a row, up to [MAX_MULTIPLIER]. */
    val multiplier: Int get() = (1 + combo / COMBO_STEP).coerceAtMost(MAX_MULTIPLIER)
    private var combo = 0
    private var lastHitAt = Float.NEGATIVE_INFINITY

    val clocks = mutableListOf<Clock>()
    var score = 0
        private set
    var misses = 0
        private set
    val isOver: Boolean get() = misses >= MAX_MISSES
    private var elapsed = 0f
    private var untilNext = 0f

    fun step(seconds: Float) {
        if (isOver) return
        elapsed += seconds
        untilNext -= seconds
        clocks.forEach { it.age += seconds }
        val rungOut = clocks.filter { it.age >= it.life }
        // A cat only falls asleep again, and costs nothing.
        misses += rungOut.count { it.kind != Kind.CAT }
        if (rungOut.any { it.kind != Kind.CAT }) combo = 0
        clocks.removeAll(rungOut)
        if (untilNext <= 0f) {
            untilNext = (FIRST_INTERVAL - elapsed * INTERVAL_DROP).coerceAtLeast(MIN_INTERVAL)
            val life = (FIRST_LIFE - elapsed * LIFE_DROP).coerceAtLeast(MIN_LIFE)
            // Keeps the ring around a clock inside the field, and the line of misses below free.
            val roll = random.nextFloat()
            val kind = when {
                roll < GOLDEN_SHARE -> Kind.GOLDEN
                roll < GOLDEN_SHARE + CAT_SHARE && elapsed > CATS_FROM -> Kind.CAT
                else -> Kind.NORMAL
            }
            clocks += Clock(
                x = EDGE + random.nextFloat() * (1 - 2 * EDGE),
                y = EDGE + random.nextFloat() * (height - 2 * EDGE - BOTTOM_LINE).coerceAtLeast(0f),
                life = if (kind == Kind.GOLDEN) life * GOLDEN_LIFE else life,
                kind = kind,
            )
        }
    }

    /**
     * Silences the clock at the place of the tap, if there is one, and tells whether there was. Waking a cat counts as
     * a miss and ends the row of quick hits.
     */
    fun tap(x: Float, y: Float): Boolean {
        if (isOver) return false
        val hit = clocks.filter { hypot(it.x - x, it.y - y) <= RADIUS * TOUCH_SLACK }.minByOrNull { hypot(it.x - x, it.y - y) }
            ?: return false
        clocks.remove(hit)
        if (hit.kind == Kind.CAT) {
            misses++
            combo = 0
            return false
        }
        combo = if (elapsed - lastHitAt <= COMBO_SECONDS) combo + 1 else 0
        lastHitAt = elapsed
        score += multiplier * if (hit.kind == Kind.GOLDEN) GOLDEN_POINTS else 1
        return true
    }

    companion object {
        const val RADIUS = 0.08f
        const val MAX_MISSES = 3
        private const val EDGE = RADIUS * 1.35f
        private const val BOTTOM_LINE = 0.12f
        private const val TOUCH_SLACK = 1.3f
        private const val FIRST_INTERVAL = 1.1f
        private const val INTERVAL_DROP = 0.015f
        private const val MIN_INTERVAL = 0.35f
        private const val FIRST_LIFE = 2.6f
        private const val LIFE_DROP = 0.025f
        private const val MIN_LIFE = 0.9f
        private const val GOLDEN_SHARE = 0.06f
        private const val GOLDEN_LIFE = 0.7f
        const val GOLDEN_POINTS = 5
        private const val CAT_SHARE = 0.12f
        private const val CATS_FROM = 6f
        private const val COMBO_SECONDS = 0.9f
        const val COMBO_STEP = 3
        const val MAX_MULTIPLIER = 4
    }
}

/**
 * A bird at the bottom catches falling worms and dodges falling alarm clocks, which cost one of three lives. A big
 * worm is worth more, and coffee slows everything down for a while.
 */
class EarlyBird(height: Float, private val random: Random = Random.Default) {
    /** The height of the field, which the screen sets once it knows it. */
    var height = height
        private set

    fun fit(height: Float) {
        this.height = height
    }

    enum class Kind { WORM, BIG_WORM, CLOCK, COFFEE }

    class Item(val x: Float, var y: Float, val kind: Kind) {
        val isWorm: Boolean get() = kind == Kind.WORM || kind == Kind.BIG_WORM
    }

    /** The seconds of slow motion left, after a coffee. */
    var slowSeconds = 0f
        private set

    var birdX = 0.5f
        private set
    val birdY: Float get() = height - BIRD_LIFT
    val items = mutableListOf<Item>()
    var score = 0
        private set
    var lives = LIVES
        private set
    val isOver: Boolean get() = lives <= 0
    private var elapsed = 0f
    private var untilNext = 0f

    fun moveBird(x: Float) {
        birdX = x.coerceIn(BIRD_HALF_WIDTH, 1 - BIRD_HALF_WIDTH)
    }

    /** Moves the bird by [dx], for steering by tilting the phone. */
    fun nudgeBird(dx: Float) = moveBird(birdX + dx)

    fun step(seconds: Float) {
        if (isOver) return
        elapsed += seconds
        // The slow motion slows the fall and the new items, but not the time that makes the game harder.
        val pace = if (slowSeconds > 0f) SLOW_PACE else 1f
        slowSeconds = (slowSeconds - seconds).coerceAtLeast(0f)
        untilNext -= seconds * pace
        val speed = FIRST_SPEED + elapsed * SPEED_GAIN
        items.forEach { it.y += speed * pace * seconds }
        val caught = items.filter { abs(it.y - birdY) < CATCH_DEPTH && abs(it.x - birdX) < BIRD_HALF_WIDTH + ITEM_RADIUS }
        caught.forEach { item ->
            when (item.kind) {
                Kind.WORM -> score++
                Kind.BIG_WORM -> score += BIG_WORM_POINTS
                Kind.CLOCK -> lives--
                Kind.COFFEE -> slowSeconds = SLOW_SECONDS
            }
        }
        items.removeAll(caught)
        items.removeAll { it.y > height + ITEM_RADIUS }
        if (untilNext <= 0f) {
            untilNext = (FIRST_INTERVAL - elapsed * INTERVAL_DROP).coerceAtLeast(MIN_INTERVAL)
            val roll = random.nextFloat()
            val kind = when {
                roll < COFFEE_SHARE -> Kind.COFFEE
                roll < COFFEE_SHARE + BIG_WORM_SHARE -> Kind.BIG_WORM
                roll < WORM_SHARE -> Kind.WORM
                else -> Kind.CLOCK
            }
            items += Item(ITEM_RADIUS + random.nextFloat() * (1 - 2 * ITEM_RADIUS), -ITEM_RADIUS, kind)
        }
    }

    companion object {
        const val BIRD_HALF_WIDTH = 0.09f
        const val ITEM_RADIUS = 0.04f
        const val LIVES = 3
        private const val BIRD_LIFT = 0.15f
        private const val CATCH_DEPTH = 0.05f
        private const val FIRST_SPEED = 0.35f
        private const val SPEED_GAIN = 0.01f
        private const val FIRST_INTERVAL = 0.9f
        private const val INTERVAL_DROP = 0.008f
        private const val MIN_INTERVAL = 0.3f
        private const val WORM_SHARE = 0.7f
        private const val COFFEE_SHARE = 0.04f
        private const val BIG_WORM_SHARE = 0.1f
        const val BIG_WORM_POINTS = 3
        const val SLOW_SECONDS = 5f
        private const val SLOW_PACE = 0.5f
    }
}

/**
 * A reaction duel: after a random wait the clock rings, and the time until the tap counts, in milliseconds. A game has
 * [ROUNDS] rounds, a false start counts as [FALSE_START_MILLIS], and the result is the average of all rounds.
 */
class RoosterDuel(private val random: Random = Random.Default) {
    sealed interface State {
        /** Before a round, also after a pause, which ends a wait without counting it. */
        data object Idle : State
        data class Waiting(val ringsAt: Long) : State
        data class Ringing(val since: Long) : State
        data class Done(val millis: Int) : State
        data object TooEarly : State
    }

    var state: State = State.Idle
        private set

    /** Ends a wait or a ring without a result, as when the game pauses. */
    fun cancel() {
        if (state is State.Waiting || state is State.Ringing) state = State.Idle
    }

    /** The times of the rounds so far, with a false start as its penalty. */
    val times = mutableListOf<Int>()
    val isOver: Boolean get() = times.size >= ROUNDS

    /** The average of the rounds, which is the result of the game once it is over. */
    val average: Int get() = if (times.isEmpty()) 0 else times.sum() / times.size

    fun start(now: Long) {
        state = State.Waiting(now + MIN_WAIT_MILLIS + random.nextLong(WAIT_SPREAD_MILLIS))
    }

    /** Lets the clock ring once its time has come. */
    fun update(now: Long) {
        val waiting = state as? State.Waiting ?: return
        if (now >= waiting.ringsAt) state = State.Ringing(waiting.ringsAt)
    }

    /** Ends the round, which is too early while it is still waiting. Returns the time once it rang. */
    fun tap(now: Long): Int? {
        update(now)
        return when (val current = state) {
            is State.Waiting -> {
                state = State.TooEarly
                times += FALSE_START_MILLIS
                null
            }
            is State.Ringing -> ((now - current.since).toInt()).also {
                state = State.Done(it)
                times += it
            }
            else -> null
        }
    }

    companion object {
        private const val MIN_WAIT_MILLIS = 1500L
        private const val WAIT_SPREAD_MILLIS = 3500L
        const val ROUNDS = 5
        const val FALSE_START_MILLIS = 1000
    }
}

/**
 * Sun 2048 on a board of 4 by 4: tiles of the same level merge into the next one, from night through dawn up to the
 * full sun. A level of 0 is an empty place, and level n stands for the number 2 to the power of n.
 */
class Sun2048(private val random: Random = Random.Default) {
    enum class Direction { LEFT, RIGHT, UP, DOWN }

    var board = IntArray(SIZE * SIZE)
        private set
    var score = 0
        private set

    /** The board and score before the last move, for the one undo of a game. */
    private var previous: Pair<IntArray, Int>? = null
    var undoUsed = false
        private set
    val canUndo: Boolean get() = previous != null && !undoUsed

    /** The highest tile on the board, as its level. */
    val highestLevel: Int get() = board.max()

    val isOver: Boolean get() = Direction.entries.none { moved(board, it).second }
    val hasSun: Boolean get() = board.any { it >= SUN_LEVEL }

    init {
        spawn()
        spawn()
    }

    /** Moves all tiles, and adds a new one if anything moved. Returns whether it did. */
    fun move(direction: Direction): Boolean {
        val (next, didMove, gained) = moved(board, direction)
        if (!didMove) return false
        previous = board.copyOf() to score
        board = next
        score += gained
        spawn()
        return true
    }

    /** Takes back the last move, once per game. */
    fun undo(): Boolean {
        val (lastBoard, lastScore) = previous?.takeIf { !undoUsed } ?: return false
        board = lastBoard
        score = lastScore
        previous = null
        undoUsed = true
        return true
    }

    /** For tests and for continuing a game: sets the board as given. */
    fun setBoard(levels: IntArray) {
        require(levels.size == SIZE * SIZE)
        board = levels.copyOf()
    }

    private fun spawn() {
        val free = board.indices.filter { board[it] == 0 }
        if (free.isEmpty()) return
        board[free.random(random)] = if (random.nextFloat() < HIGHER_SHARE) 2 else 1
    }

    companion object {
        const val SIZE = 4
        const val SUN_LEVEL = 11
        private const val HIGHER_SHARE = 0.1f

        /** The board after a move, whether anything moved, and the points of the merges. */
        private fun moved(board: IntArray, direction: Direction): Triple<IntArray, Boolean, Int> {
            val next = IntArray(SIZE * SIZE)
            var gained = 0
            for (line in 0 until SIZE) {
                // The places of one line, in the order the tiles move towards.
                val places = (0 until SIZE).map { step ->
                    when (direction) {
                        Direction.LEFT -> line * SIZE + step
                        Direction.RIGHT -> line * SIZE + (SIZE - 1 - step)
                        Direction.UP -> step * SIZE + line
                        Direction.DOWN -> (SIZE - 1 - step) * SIZE + line
                    }
                }
                val tiles = places.map { board[it] }.filter { it > 0 }
                val merged = mutableListOf<Int>()
                var index = 0
                while (index < tiles.size) {
                    if (index + 1 < tiles.size && tiles[index] == tiles[index + 1]) {
                        val level = tiles[index] + 1
                        merged += level
                        gained += 1 shl level
                        index += 2
                    } else {
                        merged += tiles[index]
                        index++
                    }
                }
                merged.forEachIndexed { step, level -> next[places[step]] = level }
            }
            return Triple(next, !next.contentEquals(board), gained)
        }
    }
}

/**
 * The duel for two players on one phone, each on one half of the screen. After a random wait the clock rings, and the
 * first tap after that wins the round. A tap before it gives the round to the other player. [WINS] rounds win.
 */
class RoosterMatch(private val random: Random = Random.Default) {
    sealed interface State {
        data object Idle : State
        data class Waiting(val ringsAt: Long) : State
        data class Ringing(val since: Long) : State

        /** [player] won the round, after [millis] or by a false start of the other one. */
        data class RoundWon(val player: Int, val millis: Int?, val byFalseStart: Boolean) : State
    }

    var state: State = State.Idle
        private set
    val wins = IntArray(2)
    val winner: Int? get() = wins.indexOfFirst { it >= WINS }.takeIf { it >= 0 }

    /** Ends a wait or a ring without a winner, as when the game pauses. */
    fun cancel() {
        if (state is State.Waiting || state is State.Ringing) state = State.Idle
    }

    fun start(now: Long) {
        if (winner != null) return
        state = State.Waiting(now + MIN_WAIT_MILLIS + random.nextLong(WAIT_SPREAD_MILLIS))
    }

    fun update(now: Long) {
        val waiting = state as? State.Waiting ?: return
        if (now >= waiting.ringsAt) state = State.Ringing(waiting.ringsAt)
    }

    /** A tap of [player], 0 or 1. Returns whether it ended the round. */
    fun tap(player: Int, now: Long): Boolean {
        update(now)
        state = when (val current = state) {
            is State.Waiting -> State.RoundWon(1 - player, millis = null, byFalseStart = true)
            is State.Ringing -> State.RoundWon(player, millis = (now - current.since).toInt(), byFalseStart = false)
            else -> return false
        }
        wins[(state as State.RoundWon).player]++
        return true
    }

    companion object {
        const val WINS = 3
        private const val MIN_WAIT_MILLIS = 1500L
        private const val WAIT_SPREAD_MILLIS = 3500L
    }
}
