package de.sununtouch.smartsunrise.domain

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Computes slowly drifting clouds of color from a few overlaid sine waves. It fills a small picture, which
 * the screen scales up, as the soft shapes lose nothing by that and it takes very little power. The [seed]
 * chooses the waves, so that every sunrise looks different.
 *
 * For [SunriseEffect.PLASMA_EXTENDED] it computes the same picture as the shader (`PlasmaShader`), swirl included, for
 * stills: change both together.
 *
 * @param mapColor Changes every color of the palette once, such as the brightness limit of the sky behind the app.
 * Null for the colors of the sunrise as they are.
 */
class PlasmaScene(
    private val light: ScreenLight,
    seed: Int = 0,
    private val mapColor: ((Int) -> Int)? = null,
) {

    private val waves = PlasmaWaves(light, seed)
    private val swirl = if (light.effect == SunriseEffect.PLASMA_EXTENDED) light.extendedEffects.plasmaSwirlPercent / 100f else 0f
    private val wavePalette = WavePalette(light)
    private val palette = IntArray(PALETTE_SIZE)
    private var paletteProgress = Float.NaN
    private var columnWaves = FloatArray(0)
    private var diagonalWaves = FloatArray(0)

    /** Fills [pixels], which holds [width] times [height] ARGB colors, row by row. */
    fun fill(
        pixels: IntArray,
        width: Int,
        height: Int,
        progress: Float,
        timeMillis: Long,
        lightLevel: Float = progress,
    ) {
        if (progress != paletteProgress) {
            wavePalette.fillTable(palette, progress, lightLevel)
            mapColor?.let { map -> for (index in palette.indices) palette[index] = map(palette[index]) }
            paletteProgress = progress
        }
        if (columnWaves.size != width || diagonalWaves.size != width + height) {
            columnWaves = FloatArray(width)
            diagonalWaves = FloatArray(width + height)
        }

        val phase = waves.loopPhase(timeMillis)
        fun wavePhase(index: Int) = waves.phase(index, phase)

        val scale = waves.radiansPerShortSide / minOf(width, height)
        val centerX = width / 2f * (1f + sin(wavePhase(0)))
        val centerY = height / 2f * (1f + sin(wavePhase(1)))
        val columnPhase = wavePhase(2)
        val rowPhase = wavePhase(3)
        val diagonalPhase = wavePhase(4)
        val ringPhase = wavePhase(5)
        if (swirl > 0f) {
            fillSwirled(pixels, width, height, scale, FloatArray(PlasmaWaves.PHASE_COUNT) { wavePhase(it) })
            return
        }

        // Each wave along a line is computed once, which leaves one sine per pixel.
        for (x in 0 until width) columnWaves[x] = sin(x * scale + columnPhase)
        for (i in diagonalWaves.indices) diagonalWaves[i] = sin(i * scale * 0.6f - diagonalPhase)

        // Four waves overlap: along the rows, along the columns, along a diagonal, and in rings around a center
        // that wanders over the screen. The rings are what keep the picture from looking like a plain pattern.
        var pixel = 0
        for (y in 0 until height) {
            val rowWave = sin(y * scale * 0.9f + rowPhase)
            for (x in 0 until width) {
                // Going the other way across the screen mirrors the diagonal, so that it stays in the table.
                val diagonal = if (waves.diagonalSign > 0) x + y else width - 1 - x + y
                val sum = rowWave + columnWaves[x] + diagonalWaves[diagonal] +
                    sin(hypot(x - centerX, y - centerY) * scale * 0.8f - ringPhase)
                val wave = (sum / WAVE_COUNT * CONTRAST + 1f) / 2f
                pixels[pixel++] = palette[(wave.coerceIn(0f, 1f) * (PALETTE_SIZE - 1)).toInt()]
            }
        }
    }

    /**
     * The picture with the clouds swirled: each point takes its color from a place moved by three layers of sine waves,
     * finer and weaker from one to the next. Moving the place bends every wave, so nothing fits a table any more.
     */
    private fun fillSwirled(pixels: IntArray, width: Int, height: Int, scale: Float, phases: FloatArray) {
        val centerX = width * scale / 2f * (1f + sin(phases[0]))
        val centerY = height * scale / 2f * (1f + sin(phases[1]))
        for (row in 0 until height) {
            for (column in 0 until width) {
                var x = column * scale
                var y = row * scale
                var frequency = SWIRL_FREQUENCY
                for (layer in 0 until SWIRL_LAYERS) {
                    val reach = swirl * SWIRL_REACH / frequency
                    val movedX = x + reach * sin(y * frequency + phases[layer])
                    y += reach * sin(x * frequency + phases[layer + 2])
                    x = movedX
                    frequency *= SWIRL_FREQUENCY_STEP
                }
                val diagonal = if (waves.diagonalSign > 0) x + y else width * scale - x + y
                val sum = sin(y * 0.9f + phases[3]) + sin(x + phases[2]) + sin(diagonal * 0.6f - phases[4]) +
                    sin(hypot(x - centerX, y - centerY) * 0.8f - phases[5])
                val wave = (sum / WAVE_COUNT * CONTRAST + 1f) / 2f
                pixels[row * width + column] = palette[(wave.coerceIn(0f, 1f) * (PALETTE_SIZE - 1)).toInt()]
            }
        }
    }

    companion object {
        /** At the normal speed, all waves return to their start after this time. */
        const val LOOP_MILLIS = PlasmaWaves.LOOP_MILLIS

        private const val PALETTE_SIZE = 256
        private const val WAVE_COUNT = 4f

        /** Four waves rarely add up to their extremes, which this makes up for. */
        private const val CONTRAST = 1.6f

        private const val SWIRL_LAYERS = 3
        private const val SWIRL_FREQUENCY = 0.6f
        private const val SWIRL_FREQUENCY_STEP = 1.8f

        /** How far the first layer moves a point at full swirl, in radians of the waves times its frequency. */
        private const val SWIRL_REACH = 1.1f
    }
}

/**
 * The waves that [seed] chooses for the plasma of [light], and where they are at a time. The picture on the processor
 * and the shader share them, so that both show the same clouds at the same moment.
 */
class PlasmaWaves(light: ScreenLight, seed: Int) {
    /** Where each wave starts. */
    private val offsets: FloatArray

    /** How many times each wave passes by during one loop: whole numbers, which is what makes the loop seamless. */
    private val turns: IntArray

    /** The direction of the diagonal wave, 1 or -1. */
    val diagonalSign: Int

    /** How far the waves run along the short side of the screen, in radians: fewer for larger clouds. */
    val radiansPerShortSide: Float

    // A higher speed shortens the loop. The time alone decides the phase, so the movement needs no state.
    private val loopMillis = LOOP_MILLIS * 100 / light.plasmaSpeedPercent.coerceAtLeast(1)

    init {
        // The order of the draws decides what a seed looks like.
        val random = Random(seed)
        offsets = FloatArray(PHASE_COUNT) { random.nextFloat() * TWO_PI }
        turns = CYCLES_PER_LOOP.shuffled(random).toIntArray()
        diagonalSign = if (random.nextBoolean()) 1 else -1
        val seedSize = MIN_SEED_SIZE + random.nextFloat() * (MAX_SEED_SIZE - MIN_SEED_SIZE)
        radiansPerShortSide = WAVES_PER_SHORT_SIDE * TWO_PI / (seedSize * light.plasmaSizePercent.coerceAtLeast(1) / 100f)
    }

    /** How far the loop has come at [timeMillis], from 0 to a full turn. */
    fun loopPhase(timeMillis: Long): Float = (timeMillis % loopMillis) / loopMillis.toFloat() * TWO_PI

    /** The phase of the wave [index] when the loop has come to [loopPhase], in radians. */
    fun phase(index: Int, loopPhase: Float): Float = loopPhase * turns[index] + offsets[index]

    companion object {
        /** At the normal speed, all waves return to their start after this time. */
        const val LOOP_MILLIS = 600_000L

        /** The number of waves and moving centers with a phase of their own. */
        const val PHASE_COUNT = 6

        private const val TWO_PI = (2 * PI).toFloat()
        private val CYCLES_PER_LOOP = listOf(2, 3, 4, 5, 6, 7)
        private const val WAVES_PER_SHORT_SIDE = 1.6f
        private const val MIN_SEED_SIZE = 0.8f
        private const val MAX_SEED_SIZE = 1.25f
    }
}
