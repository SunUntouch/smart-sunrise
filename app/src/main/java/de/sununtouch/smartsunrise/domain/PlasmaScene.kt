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
 * @param mapColor Changes every color of the palette once, such as the brightness limit of the sky behind the app.
 * Null for the colors of the sunrise as they are.
 */
class PlasmaScene(
    private val light: ScreenLight,
    seed: Int = 0,
    private val mapColor: ((Int) -> Int)? = null,
) {

    private val waves = Random(seed).let { random ->
        Waves(
            offsets = FloatArray(PHASE_COUNT) { random.nextFloat() * TWO_PI },
            // Whole numbers of turns per loop, which is what makes the loop seamless.
            turns = CYCLES_PER_LOOP.shuffled(random).toIntArray(),
            diagonalSign = if (random.nextBoolean()) 1 else -1,
            size = MIN_SEED_SIZE + random.nextFloat() * (MAX_SEED_SIZE - MIN_SEED_SIZE),
        )
    }
    // A higher speed shortens the loop. The time alone decides the phase, so the movement needs no state.
    private val loopMillis = LOOP_MILLIS * 100 / light.plasmaSpeedPercent.coerceAtLeast(1)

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

        val phase = (timeMillis % loopMillis) / loopMillis.toFloat() * TWO_PI
        fun wavePhase(index: Int) = phase * waves.turns[index] + waves.offsets[index]

        val size = waves.size * light.plasmaSizePercent / 100f
        val scale = WAVES_PER_SHORT_SIDE * TWO_PI / (minOf(width, height) * size)
        val centerX = width / 2f * (1f + sin(wavePhase(0)))
        val centerY = height / 2f * (1f + sin(wavePhase(1)))
        val columnPhase = wavePhase(2)
        val rowPhase = wavePhase(3)
        val diagonalPhase = wavePhase(4)
        val ringPhase = wavePhase(5)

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
     * What the seed decides.
     *
     * @property offsets Where each wave starts.
     * @property turns How many times each wave passes by during one loop.
     * @property diagonalSign The direction of the diagonal wave, 1 or -1.
     * @property size A factor for the size of the clouds, on top of the setting.
     */
    private class Waves(
        val offsets: FloatArray,
        val turns: IntArray,
        val diagonalSign: Int,
        val size: Float,
    )

    companion object {
        /** At the normal speed, all waves return to their start after this time. */
        const val LOOP_MILLIS = 600_000L

        private const val PALETTE_SIZE = 256
        private const val TWO_PI = (2 * PI).toFloat()
        private const val PHASE_COUNT = 6
        private val CYCLES_PER_LOOP = listOf(2, 3, 4, 5, 6, 7)
        private const val WAVE_COUNT = 4f
        private const val WAVES_PER_SHORT_SIDE = 1.6f
        private const val MIN_SEED_SIZE = 0.8f
        private const val MAX_SEED_SIZE = 1.25f

        /** Four waves rarely add up to their extremes, which this makes up for. */
        private const val CONTRAST = 1.6f
    }
}
