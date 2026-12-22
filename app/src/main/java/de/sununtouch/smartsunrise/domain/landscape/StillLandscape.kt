package de.sununtouch.smartsunrise.domain.landscape

import de.sununtouch.smartsunrise.domain.ExtendedSunScene
import de.sununtouch.smartsunrise.domain.ScreenLight
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The landscape of the simple sun (smart-sunrise#127): a picture with nothing but the land, transparent where the sky shows.
 * Its shape stays, only the light on it changes, so it is computed for [STEPS] moments of the sunrise, and the screen fades
 * from each to the next. That is a few pictures per minute instead of one for every new picture of the sun.
 */
internal class StillLandscape private constructor(private val sun: ExtendedSunScene, private val land: LandscapeScene) {

    /**
     * The size of the picture for a screen of [width] times [height] pixels: [columns] times [rows], each [scale] pixels of
     * the screen wide and high. It lies in the lower left corner.
     */
    data class Size(val width: Int, val height: Int, val columns: Int, val rows: Int, val scale: Int)

    fun sizeFor(width: Int, height: Int): Size {
        val shortSide = min(width, height)
        val scale = ceil(shortSide / MAX_SHORT_SIDE).toInt().coerceAtLeast(1)
        val top = painterAt(0f, width, height, scale).top * shortSide
        return Size(
            width = width,
            height = height,
            columns = ceil(width / scale.toFloat()).toInt(),
            rows = ceil(min(top, height.toFloat()) / scale).toInt(),
            scale = scale,
        )
    }

    /**
     * Computes the land at the moment [step] as ARGB colors, row by row from the top. It takes a moment, so it belongs on a
     * background thread.
     *
     * @param onRow Called before each row, to throw if nobody waits for the picture any more.
     */
    fun picture(step: Int, size: Size, onRow: () -> Unit = {}): IntArray {
        val painter = painterAt(step.toFloat() / STEPS, size.width, size.height, size.scale)
        val shortSide = min(size.width, size.height).toFloat()
        val pixels = IntArray(size.columns * size.rows)
        val layer = LandscapeLayer()
        for (row in 0 until size.rows) {
            onRow()
            val y = (size.rows - row - 0.5f) * size.scale / shortSide
            for (column in 0 until size.columns) {
                val x = ((column + 0.5f) * size.scale - size.width / 2f) / shortSide
                layer.clear()
                painter.paint(x, y, layer)
                pixels[row * size.columns + column] = argb(layer, column, row)
            }
        }
        return pixels
    }

    private fun painterAt(progress: Float, width: Int, height: Int, scale: Int): LandscapePainter =
        land.painter(sun.frameAt(progress, width.toFloat() / height), progress, scale.toFloat() / min(width, height))

    /** The noise of one step hides the banding of dark gradients, as `grain` in the shaders. */
    private fun argb(layer: LandscapeLayer, column: Int, row: Int): Int {
        val alpha = (layer.opacity * 255f).roundToInt()
        if (alpha == 0) return 0
        val grain = fraction(52.9829189f * fraction(column * 0.06711056f + row * 0.00583715f)) - 0.5f
        fun channel(index: Int) = (layer.color[index] / layer.opacity * 255f + grain).roundToInt().coerceIn(0, 255)
        return (alpha shl 24) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
    }

    private fun fraction(value: Float) = value - floor(value)

    companion object {
        /** So many pictures lead through the sunrise. Between two of them the colors differ by a few shades at most. */
        const val STEPS = 120

        /** More would be sharper than the eye can tell on a phone, and takes longer to compute. */
        private const val MAX_SHORT_SIDE = 540f

        /** The landscape of the simple sun of [light], or null for none. */
        fun of(light: ScreenLight): StillLandscape? {
            val sun = ExtendedSunScene(light)
            return sun.land?.let { StillLandscape(sun, it) }
        }

        /** The last step at or before [progress] that has another one after it. */
        fun stepAt(progress: Float): Int = floor(progress * STEPS).toInt().coerceIn(0, STEPS - 1)
    }
}
