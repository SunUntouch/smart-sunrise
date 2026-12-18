package de.sununtouch.smartsunrise.domain

import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.random.Random

/** The small task that stopping an alarm needs, or none. Each needs no permission and no internet. */
enum class DismissTaskKind { NONE, MATH, SUN_DRAG, MEMORY, SHAKE }

/** How hard the task is. It sets the numbers of a sum, the rounds of the sun, the length of a sequence or the shakes. */
enum class DismissTaskLevel { EASY, MEDIUM, HARD }

/**
 * A task to solve before an alarm stops, so that it is not stopped half asleep. Only stopping needs it: snoozing stays
 * free, and an alarm nobody reacts to still ends after its ring time, so that the task can never make an alarm endless.
 *
 * @property count How many sums in a row, only for [DismissTaskKind.MATH].
 * @property sounds Whether each tile plays a note of its own, only for [DismissTaskKind.MEMORY].
 * @property soundVolumePercent How loud those notes are, measured against the alarm volume.
 */
data class DismissTask(
    val kind: DismissTaskKind = DismissTaskKind.NONE,
    val level: DismissTaskLevel = DismissTaskLevel.EASY,
    val count: Int = 1,
    val sounds: Boolean = false,
    val soundVolumePercent: Int = DEFAULT_SOUND_VOLUME,
) {
    val isEnabled: Boolean get() = kind != DismissTaskKind.NONE

    companion object {
        val COUNT_RANGE = 1..3
        const val DEFAULT_SOUND_VOLUME = 40
        val SOUND_VOLUME_RANGE = 10..100
    }
}

/** One sum, with the answer it expects. */
data class MathProblem(val text: String, val answer: Int) {
    /** Leading zeros and spaces do not matter, so that a typo of that kind is no wrong answer. */
    fun isSolvedBy(input: String): Boolean = input.trim().toIntOrNull() == answer

    companion object {
        /** Easy adds or subtracts up to 20, medium uses two digits or the small times table, hard a product plus a number. */
        fun create(level: DismissTaskLevel, random: Random = Random.Default): MathProblem = when (level) {
            DismissTaskLevel.EASY -> plusOrMinus(random.nextInt(2, 21), random.nextInt(2, 21), random)
            DismissTaskLevel.MEDIUM -> if (random.nextBoolean()) {
                plusOrMinus(random.nextInt(12, 100), random.nextInt(12, 100), random)
            } else {
                val a = random.nextInt(3, 10)
                val b = random.nextInt(3, 10)
                MathProblem("$a × $b", a * b)
            }
            DismissTaskLevel.HARD -> {
                val a = random.nextInt(4, 13)
                val b = random.nextInt(6, 16)
                val c = random.nextInt(11, 100)
                MathProblem("$a × $b + $c", a * b + c)
            }
        }

        /** Never below zero, as a minus key on the number pad would only be in the way. */
        private fun plusOrMinus(a: Int, b: Int, random: Random): MathProblem =
            if (random.nextBoolean()) MathProblem("$a + $b", a + b) else MathProblem("${maxOf(a, b)} − ${minOf(a, b)}", maxOf(a, b) - minOf(a, b))
    }
}

/**
 * The goal of a sun to drag over the horizon, in fractions of the field: the sun starts below the horizon at
 * [HORIZON], and has to be let go inside the circle of the goal, which lies somewhere in the sky above it.
 */
data class SunGoal(val x: Float, val y: Float, val radius: Float) {
    /** [x] and [y] in fractions of the width and height, [aspect] the height divided by the width. */
    fun isHitBy(x: Float, y: Float, aspect: Float): Boolean = hypot(x - this.x, (y - this.y) * aspect) <= radius

    companion object {
        const val HORIZON = 0.7f

        fun rounds(level: DismissTaskLevel): Int = when (level) {
            DismissTaskLevel.EASY -> 1
            DismissTaskLevel.MEDIUM -> 2
            DismissTaskLevel.HARD -> 3
        }

        fun create(level: DismissTaskLevel, random: Random = Random.Default): SunGoal {
            val radius = when (level) {
                DismissTaskLevel.EASY -> 0.16f
                DismissTaskLevel.MEDIUM -> 0.13f
                DismissTaskLevel.HARD -> 0.1f
            }
            return SunGoal(x = random.nextFloat() * 0.5f + 0.25f, y = random.nextFloat() * 0.3f + 0.15f, radius = radius)
        }
    }
}

/** A sequence of tiles to repeat. After a wrong tile the same sequence plays again, from the start. */
class TileSequence(val tiles: List<Int>) {
    private var position = 0

    enum class Outcome { NEXT, WRONG, DONE }

    /** How many tiles were already pressed right in this attempt. */
    val progress: Int get() = position

    fun press(tile: Int): Outcome {
        if (tiles[position] != tile) {
            position = 0
            return Outcome.WRONG
        }
        position++
        return if (position == tiles.size) Outcome.DONE else Outcome.NEXT
    }

    companion object {
        const val TILE_COUNT = 9

        /** A pentatonic scale from C4 up, in hertz, so that any order of tiles sounds like a little tune. */
        private val NOTES = doubleArrayOf(261.63, 293.66, 329.63, 392.00, 440.00, 523.25, 587.33, 659.25, 783.99)

        fun noteHz(tile: Int): Double = NOTES[tile]

        fun length(level: DismissTaskLevel): Int = when (level) {
            DismissTaskLevel.EASY -> 4
            DismissTaskLevel.MEDIUM -> 5
            DismissTaskLevel.HARD -> 7
        }

        /** No tile twice in a row, as a tile that lights up twice is hard to tell from one that stays lit. */
        fun create(level: DismissTaskLevel, random: Random = Random.Default): TileSequence {
            val tiles = mutableListOf<Int>()
            repeat(length(level)) {
                var tile: Int
                do {
                    tile = random.nextInt(TILE_COUNT)
                } while (tile == tiles.lastOrNull())
                tiles += tile
            }
            return TileSequence(tiles)
        }
    }
}

/**
 * Counts shakes from the readings of the acceleration sensor. A shake is a reading well above gravity. The next one only
 * counts once the force has dropped again, and after a short pause, so that one swing is not counted many times.
 */
class ShakeCounter(val needed: Int, private val gapMillis: Long = GAP_MILLIS) {
    var count: Int = 0
        private set
    private var lastShakeAt = Long.MIN_VALUE / 2
    private var isArmed = true

    val isDone: Boolean get() = count >= needed

    /** Takes one reading in m/s², and returns whether it counted as a shake. */
    fun onReading(x: Float, y: Float, z: Float, now: Long): Boolean {
        val force = sqrt(x * x + y * y + z * z) / GRAVITY
        if (force < REST_FORCE) isArmed = true
        if (force < SHAKE_FORCE || !isArmed || now - lastShakeAt < gapMillis || isDone) return false
        isArmed = false
        lastShakeAt = now
        count++
        return true
    }

    companion object {
        private const val GRAVITY = 9.81f
        private const val SHAKE_FORCE = 1.6f
        private const val REST_FORCE = 1.15f
        const val GAP_MILLIS = 200L

        fun needed(level: DismissTaskLevel): Int = when (level) {
            DismissTaskLevel.EASY -> 10
            DismissTaskLevel.MEDIUM -> 20
            DismissTaskLevel.HARD -> 30
        }
    }
}
