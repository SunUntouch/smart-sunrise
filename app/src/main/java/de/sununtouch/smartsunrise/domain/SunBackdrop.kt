package de.sununtouch.smartsunrise.domain

import de.sununtouch.smartsunrise.domain.landscape.LandscapeLayer
import de.sununtouch.smartsunrise.domain.landscape.LandscapePainter
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What the alarm screen shows behind its texts and buttons with a rising sun, simple or extended: the sky, the disc, the
 * rays and the landscape. It decides their colors (AL1), see [AlarmScreenColors].
 */
class SunBackdrop(light: ScreenLight) {

    private val scene = SunScene(light)
    private val extended = ExtendedSunScene(light)
    private val isExtended = light.effect.isExtended

    /**
     * The backdrop on a screen of [width] times [height] pixels, at [progress] of the sunrise and with the [flatness] of
     * [SunScene.frameAt].
     */
    fun at(progress: Float, width: Float, height: Float, flatness: Float): Moment = Moment(progress, width, height, flatness)

    /** The backdrop at one moment, in the coordinates of the screen. */
    inner class Moment internal constructor(
        private val progress: Float,
        private val width: Float,
        private val height: Float,
        flatness: Float,
    ) {
        private val frame = scene.frameAt(progress, width, height, flatness)
        private val shortSide = min(width, height)

        /** Nothing is left of the land once the phone lies flat. */
        private val landShow = 1f - flatness
        private val land: LandscapePainter? = extended.land?.takeIf { landShow > 0f }
            ?.painter(extended.frameAt(progress, width / height, flatness), progress, 1f / shortSide)

        private fun heightOf(y: Float) = (height - y) / shortSide

        /**
         * The colors that show somewhere behind the rectangle from ([left], [top]) to ([right], [bottom]), the darkest and the
         * brightest ones among them. Where the land covers the sky, only those of the land count.
         */
        fun colorsBehind(left: Float, top: Float, right: Float, bottom: Float): List<Int> {
            if (land == null || heightOf(bottom) >= land.top) return skyBehind(left, top, right, bottom)
            return buildList {
                val foot = height - land.foot * shortSide
                // While the land fades away for a flat phone, the sky shines through all of it.
                val skyEnd = if (landShow < 1f) bottom else min(bottom, foot)
                if (top < skyEnd) addAll(skyBehind(left, top, right, skyEnd))
                // A landscape names hundreds of blends. Only the two at the ends decide, and the texts look at each one often.
                var darkest = 0
                var brightest = 0
                var least = Double.MAX_VALUE
                var most = -1.0
                land.extremes(heightOf(bottom), min(heightOf(top), land.top)) { found ->
                    val color = argb(found)
                    val luminance = ReadableColor.luminance(color)
                    if (luminance < least) {
                        least = luminance
                        darkest = color
                    }
                    if (luminance > most) {
                        most = luminance
                        brightest = color
                    }
                }
                if (most >= 0) {
                    add(darkest)
                    add(brightest)
                }
            }
        }

        /** The typical color behind the rectangle, which the veils take: the sky at its middle, or the average with the land. */
        fun typicalBehind(left: Float, top: Float, right: Float, bottom: Float): Int {
            val middle = scene.skyColorAt(frame, (left + right) / 2, (top + bottom) / 2)
            if (land == null || heightOf(bottom) >= land.top) return middle
            val sum = FloatArray(3)
            val layer = LandscapeLayer()
            for (row in 0 until SAMPLES) {
                for (column in 0 until SAMPLES) {
                    val x = left + (right - left) * (column + 0.5f) / SAMPLES
                    val y = top + (bottom - top) * (row + 0.5f) / SAMPLES
                    val sky = scene.skyColorAt(frame, x, y)
                    layer.clear()
                    land.paint((x - width / 2) / shortSide, heightOf(y), layer)
                    for (channel in 0..2) {
                        val behind = ((sky shr (16 - 8 * channel)) and 0xFF) / 255f
                        sum[channel] += behind + (layer.color[channel] - behind * layer.opacity) * landShow
                    }
                }
            }
            for (channel in 0..2) sum[channel] /= SAMPLES * SAMPLES
            return argb(sum)
        }

        private fun skyBehind(left: Float, top: Float, right: Float, bottom: Float): List<Int> =
            if (isExtended) {
                extended.colorsBehind(frame, progress, shortSide, left, top, right, bottom)
            } else {
                scene.colorsBehind(frame, left, top, right, bottom)
            }
    }

    private companion object {
        /** So many places in each direction, enough for an average that changes as slowly as the light. */
        const val SAMPLES = 6

        fun argb(color: FloatArray): Int {
            fun channel(index: Int) = (color[index].coerceIn(0f, 1f) * 255f).roundToInt()
            return (0xFF shl 24) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
        }
    }
}
