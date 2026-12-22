package de.sununtouch.smartsunrise.domain

import de.sununtouch.smartsunrise.domain.ShaderMath.noise
import de.sununtouch.smartsunrise.domain.ShaderMath.smoothstep
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * The picture of [SunriseEffect.GRADIENT_EXTENDED] on the processor, for stills and for the colors of the texts on the
 * alarm screen. The formulas follow the shader (`GradientShader`) and have to change with it.
 *
 * The clouds are parts of the sky where the sunrise has not come as far yet: they show an earlier color of the simple
 * gradient, which is darker or nearer to the first color.
 *
 * @param mapColor Changes every color, such as the brightness limit of the sky behind the app. Null for the colors as
 * they are.
 */
class GradientScene(
    private val light: ScreenLight,
    seed: Int = 0,
    private val mapColor: ((Int) -> Int)? = null,
) {
    private val clouds = GradientClouds(light, seed)

    /**
     * Fills [pixels], which holds [width] times [height] ARGB colors, row by row from the top.
     *
     * @param progressAt How far the sunrise has come at a height from 0 (bottom) to 1 (top). It is the same everywhere on
     * the alarm screen; a still can show several moments at once.
     */
    fun fill(pixels: IntArray, width: Int, height: Int, timeMillis: Long, progressAt: (Float) -> Float) {
        val offsets = FloatArray(GradientClouds.OFFSET_COUNT).also { clouds.offsetsAt(timeMillis, it) }
        val shortSide = min(width, height).toFloat()
        for (row in 0 until height) {
            // From the bottom, as in the shader.
            val y = (height - row - 0.5f) / shortSide
            val progress = progressAt((height - row - 0.5f) / height)
            for (column in 0 until width) {
                val cloud = if (clouds.depth > 0f) cloudAt((column + 0.5f) / shortSide, y, offsets) else 0f
                val color = colorAt(progress, cloud, clouds.depth)
                pixels[row * width + column] = mapColor?.invoke(color) ?: color
            }
        }
    }

    /**
     * The colors that can lie behind a text at a [progress] of the sunrise, from the clear sky to the thickest cloud.
     * With the pulse, a thin cloud can come and go even where none is set.
     */
    fun colorsAt(progress: Float): List<Int> {
        val depth = if (light.lightPlayPulse == LightPlayPulse.OFF) clouds.depth else max(clouds.depth, GradientClouds.PULSE_DEPTH)
        return List(COLOR_STEPS + 1) { step -> colorAt(progress, step.toFloat() / COLOR_STEPS, depth) }
    }

    /** The color of a cloud of medium thickness at a [progress] of the sunrise. */
    fun typicalColorAt(progress: Float): Int = colorAt(progress, 0.5f, clouds.depth)

    private fun colorAt(progress: Float, cloud: Float, depth: Float): Int {
        val clear = progress.coerceIn(0f, 1f)
        val reached = clear * (1f - depth * cloud)
        // Never brighter than the clear sky, also where the second color is the darker one.
        fun channel(shift: Int) = min(channelAt(reached, shift), channelAt(clear, shift)).roundToInt() shl shift
        return BLACK or channel(16) or channel(8) or channel(0)
    }

    /** One channel of the simple gradient, as in [SunriseTimeline]. */
    private fun channelAt(progress: Float, shift: Int): Float {
        val start = (light.startColor ushr shift) and 0xFF
        if (!light.fadeBetweenColors) return start * progress
        val end = (light.endColor ushr shift) and 0xFF
        return start * min(progress * 2f, 1f) + (end - start) * max(progress * 2f - 1f, 0f)
    }

    private fun cloudAt(x: Float, y: Float, offsets: FloatArray): Float {
        // Bent, so that the grid of the noise does not show, and wider than high.
        var qx = (x + 0.1f * sin(y * 3.1f)) * 1.5f
        var qy = (y + 0.1f * sin(x * 2.3f)) * 2.7f
        var sum = 0f
        var share = 0.57f
        for (layer in 0 until GradientClouds.LAYERS) {
            sum += share * noise(qx + offsets[2 * layer], qy + offsets[2 * layer + 1])
            val turnedX = (0.8f * qx - 0.6f * qy) * GradientClouds.LAYER_STEP
            qy = (0.6f * qx + 0.8f * qy) * GradientClouds.LAYER_STEP
            qx = turnedX
            share *= 0.5f
        }
        return smoothstep(0.25f, 0.8f, sum)
    }

    private companion object {
        const val BLACK = 0xFF000000.toInt()
        const val COLOR_STEPS = 4
    }
}

/**
 * How thick the clouds of the extended gradient are and where they have drifted to, for the shader and the picture on the
 * processor. The time alone decides the place, so the drift needs no state; the seed chooses the clouds.
 */
class GradientClouds(light: ScreenLight, seed: Int) {
    /** How much of the sunrise the thickest cloud is behind, from 0 (no clouds) to [MAX_DEPTH]. */
    val depth: Float = light.extendedEffects.gradientCloudsPercent / 100f * MAX_DEPTH

    private val starts: DoubleArray
    private val cellsPerMilli: DoubleArray

    init {
        val random = Random(seed)
        starts = DoubleArray(OFFSET_COUNT) { random.nextDouble() * PERIOD }
        val speed = light.extendedEffects.gradientCloudSpeedPercent / 100.0 / 1000.0
        val direction = if (random.nextBoolean()) 1 else -1
        // The drift in the cells of each layer, turned and scaled like the layer itself.
        var x = direction * CELLS_PER_SECOND_X
        var y = CELLS_PER_SECOND_Y
        cellsPerMilli = DoubleArray(OFFSET_COUNT)
        for (layer in 0 until LAYERS) {
            cellsPerMilli[2 * layer] = x * speed * LAYER_SPEEDS[layer]
            cellsPerMilli[2 * layer + 1] = y * speed * LAYER_SPEEDS[layer]
            val turnedX = (0.8 * x - 0.6 * y) * LAYER_STEP
            y = (0.6 * x + 0.8 * y) * LAYER_STEP
            x = turnedX
        }
    }

    /**
     * Writes the place of each layer at [timeMillis] into [offsets], x and y after each other, in cells of its noise. The
     * noise repeats after [PERIOD] cells, so starting over there shows no jump, and the values stay small and exact.
     */
    fun offsetsAt(timeMillis: Long, offsets: FloatArray) {
        for (index in offsets.indices) {
            offsets[index] = (starts[index] + timeMillis * cellsPerMilli[index]).mod(PERIOD).toFloat()
        }
    }

    companion object {
        /** The layers of noise, each finer and weaker than the one before. */
        const val LAYERS = 3

        /** The values of [offsetsAt]. */
        const val OFFSET_COUNT = 2 * LAYERS

        /** How much finer each layer is. */
        const val LAYER_STEP = 2.1f

        /** At 100 % the thickest clouds are only half as far into the sunrise as the clear sky. */
        const val MAX_DEPTH = 0.5f

        /** The depth of the clouds the pulse brings along where there are fewer, as it needs something to move. */
        const val PULSE_DEPTH = 0.1f

        /** The noise of the shaders repeats after this many cells. */
        const val PERIOD = 289.0

        /** At the normal speed, a cloud needs about 100 seconds along the short side of the screen. */
        private const val CELLS_PER_SECOND_X = 0.015
        private const val CELLS_PER_SECOND_Y = 0.003

        /** The finer layers drift a little faster or slower, so that the clouds slowly change their shape. */
        private val LAYER_SPEEDS = doubleArrayOf(1.0, 1.25, 0.8)
    }
}
