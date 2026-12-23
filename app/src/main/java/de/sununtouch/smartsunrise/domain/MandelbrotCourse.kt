package de.sununtouch.smartsunrise.domain

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The way of the zoom of [SunriseEffect.MANDELBROT_EXTENDED] through the places of [MandelbrotZoom], for a graphics chip
 * that computes every frame anew (smart-sunrise#119). Speed, first depth, places and turning are those of the simple
 * fractal; the depth setting only lets it stay longer at a place and so go deeper there.
 *
 * Each place comes with its reference [orbit]: the way of the point the zoom heads for, computed here in double precision.
 * The chip only computes how far a pixel is away from it. A 32-bit float of its own tells the pixels at 1/8 of the
 * resolution apart up to about level 17, at 1/2 up to about 14, which the simple fractal already exceeds; the distance to
 * the orbit stays exact at any depth used here.
 *
 * It is moved by [advance], which allocates next to nothing. Computing an orbit takes [ORBIT_POINTS] steps, far
 * less than one picture, so it needs no thread of its own.
 */
class MandelbrotCourse(light: ScreenLight, private val seed: Int) {

    // The database may hold a value out of range.
    private val firstLevel = light.fractalStartLevel.coerceAtLeast(0)
    private val jumps = light.fractalJumps.coerceAtLeast(1)
    private val depth = light.extendedEffects.fractalDepthPercent / 100f
    private val speed = light.fractalSpeedPercent.coerceAtLeast(1) / 100.0
    private val turns = light.fractalRotation
    private val zoom = MandelbrotZoom(seed, light.fractalRingsPercent, jumps, firstLevel)

    /** How many places have been passed; the first one does not fade in. */
    private var place = 0

    /** How many times the width has halved at this place. */
    private var halvings = 0.0
    private var turn = 0.0
    private var lastMillis: Long? = null

    /** The steps for one ring of color. */
    val stepsPerRing: Float = MandelbrotZoom.stepsPerRing(light.fractalRingsPercent).toFloat()

    /** The points of the reference orbit one after the other as x and y, [orbitLength] of them, starting with 0, 0. */
    val orbit = FloatArray(2 * ORBIT_POINTS)
    var orbitLength = 0
        private set

    /** Where the zoom heads for now. Kept, as every picture asks for it several times. */
    var target: MandelbrotPoint = zoom.viewAt(0).target
        private set

    /** The depth of the picture, as [MandelbrotView.level] but without steps. */
    val level: Double
        get() = firstLevel + halvings

    /** What the short side of the screen shows of the plane. */
    val width: Float
        get() = (MandelbrotZoom.START_WIDTH * 2.0.pow(-level)).toFloat()

    /** After how many steps a point counts as inside the set. It grows evenly, so that new rings appear softly. */
    val maxSteps: Float
        get() = min(MandelbrotZoom.BASE_ITERATIONS + MandelbrotZoom.ITERATIONS_PER_LEVEL * level, MAX_STEPS.toDouble()).toFloat()

    /**
     * How clear the picture is, from 0 for an even color to 1. The zoom leaves a place into the even color and comes out
     * of it at the next one, so that the chip never has to compute two places for one picture.
     */
    val contrast: Float
        get() {
            val left = halvingsAt(target) - halvings
            val nearest = if (place == 0) left else min(left, halvings)
            val part = (nearest / FADE_HALVINGS).coerceIn(0.0, 1.0)
            return (part * part * (3 - 2 * part)).toFloat()
        }

    /** The angle of the picture in radians, clockwise. */
    val angle: Float
        get() = (turn * 2 * PI).toFloat()
    val cosine: Float
        get() = cos(angle)
    val sine: Float
        get() = sin(angle)

    init {
        startPlace()
    }

    /** Moves on to the picture at [timeMillis]. A gap, as while the screen was off, does not count. */
    fun advance(timeMillis: Long) {
        val elapsed = (timeMillis - (lastMillis ?: timeMillis)).coerceIn(0L, MAX_STEP_MILLIS)
        lastMillis = timeMillis
        halvings += elapsed * speed / MILLIS_PER_HALVING
        if (turns) turn = (turn + elapsed * speed / MILLIS_PER_TURN) % 1.0
        if (halvings < halvingsAt(target)) return
        while (halvings >= halvingsAt(target)) {
            halvings -= halvingsAt(target)
            place++
            target = zoom.viewAt(place * jumps).target
        }
        startPlace()
    }

    /**
     * Goes on where [previous] is, so that changing a setting does not start the zoom over. A new seed does.
     *
     * @return Whether it goes on.
     */
    fun continueFrom(previous: MandelbrotCourse): Boolean {
        if (previous.seed != seed) return false
        place = previous.place
        halvings = previous.halvings
        turn = previous.turn
        lastMillis = previous.lastMillis
        startPlace()
        return true
    }

    /** How long the zoom stays at the first [places] places. */
    fun millisFor(places: Int): Long =
        ((0 until places).sumOf { halvingsAt(zoom.viewAt(it * jumps).target) } * MILLIS_PER_HALVING / speed).toLong()

    /** How far the zoom goes at [target]: to the depth of the simple fractal and [depth] of the way from there down. */
    private fun halvingsAt(target: MandelbrotPoint): Int =
        jumps + (depth * (target.deepestLevel - firstLevel - jumps).coerceAtLeast(0)).roundToInt()

    /** Heads for the target of [place] and computes its [orbit]. */
    private fun startPlace() {
        target = zoom.viewAt(place * jumps).target
        val center = target
        var x = 0.0
        var y = 0.0
        orbitLength = 0
        // One of the places lies a hair outside of the set. Its orbit ends early, which the shader copes with.
        while (orbitLength < ORBIT_POINTS && x * x + y * y <= MandelbrotZoom.ESCAPE_RADIUS_SQUARED) {
            orbit[2 * orbitLength] = x.toFloat()
            orbit[2 * orbitLength + 1] = y.toFloat()
            orbitLength++
            val nextX = x * x - y * y + center.x
            y = 2 * x * y + center.y
            x = nextX
        }
    }

    companion object {
        /**
         * The points of the orbit the shader gets. A pixel that needs more steps goes back to the start of the orbit; with
         * 256 points that costs no visible precision at any place and depth, with 128 it does.
         */
        const val ORBIT_POINTS = 256

        /** The most steps for one pixel. Enough for the deepest level of every place. */
        const val MAX_STEPS = 560

        /** As the simple fractal, which computes a new picture for every doubling. */
        internal const val MILLIS_PER_HALVING = 20_000.0
        internal const val MILLIS_PER_TURN = 180_000.0

        /** The part of the zoom in which a place fades out, and the next one in. */
        private const val FADE_HALVINGS = 0.25
        private const val MAX_STEP_MILLIS = 1_000L
    }
}
