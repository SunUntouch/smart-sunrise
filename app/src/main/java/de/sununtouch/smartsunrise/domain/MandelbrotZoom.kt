package de.sununtouch.smartsunrise.domain

import kotlin.math.abs
import kotlin.math.ln
import kotlin.random.Random

/**
 * An endless zoom into the Mandelbrot set. Computing every frame would take far too much power, so it only
 * computes a still picture every few seconds. Each one shows half the width of the one before, and the
 * screen enlarges them in between, which costs next to nothing.
 *
 * After [levelsPerTarget] doublings it moves on to the next place of the set, chosen first by the [seed].
 */
class MandelbrotZoom(
    seed: Int = 0,
    ringsPercent: Int = 100,
    private val levelsPerTarget: Int = LEVELS_PER_TARGET,
    private val firstLevel: Int = FIRST_LEVEL,
) {

    private val firstTarget = Random(seed).nextInt(TARGETS.size)
    private val iterationsPerRing = stepsPerRing(ringsPercent)

    /** The target and depth of the picture with this running [index]. */
    fun viewAt(index: Int): MandelbrotView {
        val target = TARGETS[(firstTarget + index / levelsPerTarget) % TARGETS.size]
        return MandelbrotView(target, firstLevel + index % levelsPerTarget)
    }

    /**
     * Fills [waves], which holds [width] times [height] values, row by row with a height of 0.0..1.0 for
     * the [WavePalette]. Points inside the set have the lowest one, so that they form its dark valleys.
     *
     * @param overscan How much further the picture reaches than a screen, as seen from its center.
     * @param rows The rows to fill, so that several threads can share the work on a large picture.
     */
    fun fill(
        waves: FloatArray,
        width: Int,
        height: Int,
        view: MandelbrotView,
        overscan: Float,
        rows: IntRange = 0 until height,
    ) {
        val pointsPerPixel = START_WIDTH * overscan / (1L shl view.level) / minOf(width, height)
        val left = view.target.x - pointsPerPixel * width / 2
        val top = view.target.y - pointsPerPixel * height / 2
        val maxIterations = BASE_ITERATIONS + ITERATIONS_PER_LEVEL * view.level

        for (row in rows) {
            var index = row * width
            val y = top + row * pointsPerPixel
            for (column in 0 until width) {
                waves[index++] = waveAt(left + column * pointsPerPixel, y, maxIterations)
            }
        }
    }

    /**
     * Applies z = z * z + c from z = 0 with the point as c. Points of the set never leave the escape radius,
     * and how fast the others leave it makes the rings of color. The squares are kept from one step to the
     * next, as this loop runs for every pixel and hundreds of times.
     */
    private fun waveAt(x: Double, y: Double, maxIterations: Int): Float {
        var real = 0.0
        var imaginary = 0.0
        var realSquared = 0.0
        var imaginarySquared = 0.0
        var iteration = 0
        while (realSquared + imaginarySquared <= ESCAPE_RADIUS_SQUARED) {
            if (iteration == maxIterations) return 0f
            imaginary = 2 * real * imaginary + y
            real = realSquared - imaginarySquared + x
            realSquared = real * real
            imaginarySquared = imaginary * imaginary
            iteration++
        }
        // The fraction removes the visible steps between the whole numbers of iterations.
        val fraction = ln(ln(realSquared + imaginarySquared) / 2 / LN_2) / LN_2
        val rings = (iteration + 1 - fraction) / iterationsPerRing
        // Rises and falls again, so that the colors have no hard edge where a ring ends.
        return (abs((rings % 2.0) - 1.0)).toFloat()
    }

    companion object {
        /** Places on the edge of the set, where there are new shapes at any depth. */
        internal val TARGETS = listOf(
            MandelbrotPoint(-0.743643887037151, 0.13182590420533, deepestLevel = 20),
            MandelbrotPoint(-0.77568377, 0.13646737),
            MandelbrotPoint(0.001643721971153, -0.822467633298876),
            MandelbrotPoint(-0.16070135, 1.0375665, deepestLevel = 20),
            MandelbrotPoint(0.360240443437614, -0.641313061064803),
            MandelbrotPoint(-0.101096363845622, 0.956286510809142),
        )

        /** The default number of pictures at one place. */
        const val LEVELS_PER_TARGET = 5

        /** The default depth of the first picture at one place. */
        const val FIRST_LEVEL = 2

        /** Together these stay above the depth where the pictures of some places turn nearly flat. */
        const val MAX_LEVELS_PER_TARGET = 10
        const val MAX_FIRST_LEVEL = 10

        /** The width of the short side of the screen at depth 0, which shows the whole set. */
        internal const val START_WIDTH = 3.0

        /** Larger than the mathematical 4, which makes the fraction between the iterations more even. */
        internal const val ESCAPE_RADIUS_SQUARED = 256.0

        /** Deeper places take longer to escape and would look as if inside the set without more steps. */
        internal const val BASE_ITERATIONS = 80
        internal const val ITERATIONS_PER_LEVEL = 24

        /** The steps for one ring of color at a setting of 100 %. */
        private const val ITERATIONS_PER_RING = 24.0
        private val LN_2 = ln(2.0)

        /** The steps for one ring of color at a setting of [ringsPercent]. */
        internal fun stepsPerRing(ringsPercent: Int): Double = ITERATIONS_PER_RING * 100.0 / ringsPercent.coerceAtLeast(1)
    }
}

/**
 * A place in the Mandelbrot set that a zoom can head for.
 *
 * @property deepestLevel How deep the extended fractal may go here. Further down, some places end inside the set, where all
 * is dark, or take far more steps per pixel.
 */
data class MandelbrotPoint(val x: Double, val y: Double, val deepestLevel: Int = 30)

/** A place of the Mandelbrot set, shown at a width of half for every [level]. */
data class MandelbrotView(val target: MandelbrotPoint, val level: Int)
