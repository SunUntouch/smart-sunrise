package de.sununtouch.smartsunrise.domain

import de.sununtouch.smartsunrise.domain.landscape.LandscapeLayer
import de.sununtouch.smartsunrise.domain.landscape.LandscapeScene
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One moment of the extended sun, ready for the shader. Lengths are in short sides of the screen, places start in the
 * middle of the screen with y up. Colors are red, green and blue from 0 to 1.
 *
 * @property sun The center of the sun (x, y) and the radius of its disc.
 * @property up The direction (x, y) away from the edge the sun belongs to: (0, 1) unless the phone has been turned.
 * @property glowRadius The distance from the center of the sun at which the sky reaches its last color.
 * @property sunColor The color of the disc.
 * @property sky The colors of the sky at the shares 0, 0.3, 0.65 and 1 of [glowRadius], one after the other.
 * @property light How much of its own light the sun gives already, from 0 to 1. It keeps the glow of a sun that is still
 * below the edge from lighting up the night.
 * @property gather The factor of the glow on all distances in the sky. It pulls the bright part of the sky together, or
 * spreads the dark part where that is at the sun, so that the light of the glow does not add up to a brighter picture.
 * @property width How wide the screen is across [up].
 * @property height How high the screen is along [up].
 */
class ExtendedSunFrame(
    val sun: FloatArray,
    val up: FloatArray,
    val glowRadius: Float,
    val sunColor: FloatArray,
    val sky: FloatArray,
    val light: Float,
    val gather: Float,
    val width: Float,
    val height: Float,
) {
    /** How high the center of the sun stands above the edge that points down, for the land in front of it. */
    val sunHeight: Float = sun[0] * up[0] + sun[1] * up[1] + height / 2
}

/**
 * The extended sun ([SunriseEffect.RISING_SUN_EXTENDED]): place, size and colors of [SunScene], with rays, a shimmer of
 * hot air at the sun and a softer glow on top. With all three at 0 it is the picture of the simple sun, and it always is for
 * a light with the simple effect.
 *
 * No point is ever brighter than the sun itself or the sky right beside it. The rays are mostly made of what lies between
 * them, which gets darker, as a sky that is already bright has no room for more light.
 *
 * It gives the shader (`ExtendedSunShader`) its values, and computes the same picture without the pulse for stills: change
 * both together. A landscape stands in front of it, see [LandscapeScene].
 */
class ExtendedSunScene(private val light: ScreenLight) {

    private val scene = SunScene(light)

    /** The landscape in front of the sun, null for none. */
    internal val land: LandscapeScene? = LandscapeScene.of(light, sun = this)

    private val own = if (light.effect.isExtended) 1f else 0f

    /** How strong the rays are, from 0 to 1. */
    val rays: Float = own * light.extendedEffects.sunRaysPercent / 100f

    /** How strongly the air shimmers, from 0 to 1. The root makes low settings visible and keeps the disc whole at high ones. */
    val shimmer: Float = sqrt(own * light.extendedEffects.sunShimmerPercent / 100f)

    /** How far the sun glows into the sky, from 0 to 1. */
    val glow: Float = own * light.extendedEffects.sunGlowPercent / 100f

    /** How strong the light of the glow is right at the disc: less around the pale sun of [SunStyle.CLASSIC] on its dark sky. */
    val haloStrength: Float = glow * if (light.sunStyle == SunStyle.CLASSIC) CLASSIC_HALO else NATURAL_HALO

    /**
     * How much of red, green and blue is missing between the rays. The hue of the first color stays the longest, so that
     * the gaps look warm instead of gray.
     */
    val shade: FloatArray = channels(light.startColor).let { start ->
        val brightest = max(start.max(), 1f / 255f)
        FloatArray(3) { 1f - SHADE_TINT * start[it] / brightest }
    }

    /**
     * @param progress Course of the sunrise from 0 to 1.
     * @param aspect Width divided by height of the screen.
     * @param flatness As in [SunScene.frameAt].
     * @param quarterTurns How far the sun has turned clockwise around the screen to the edge pointing down. Values
     * between whole numbers are on the way from one edge to the next.
     */
    fun frameAt(progress: Float, aspect: Float, flatness: Float = 0f, quarterTurns: Float = 0f): ExtendedSunFrame {
        val width = max(1f, aspect)
        val height = max(1f, 1f / aspect)
        val firstTurn = floor(quarterTurns)
        val onTheWay = quarterTurns - firstTurn
        val isSideways = Math.floorMod(firstTurn.toInt(), 2) == 1

        // A turned sun sees the screen with its sides swapped. Only its height differs, sizes follow the short side.
        fun frame(sideways: Boolean) = scene.frameAt(
            progress,
            width = if (sideways) height else width,
            height = if (sideways) width else height,
            flatness,
        )

        fun aboveMiddle(frame: SunFrame, sideways: Boolean) = (if (sideways) width else height) / 2 - frame.sunY

        val frame = frame(isSideways)
        var distance = aboveMiddle(frame, isSideways)
        if (onTheWay > 0f) distance += (aboveMiddle(frame(!isSideways), !isSideways) - distance) * onTheWay

        fun turned(from: Float, to: Float) = from + (to - from) * onTheWay

        val angle = quarterTurns * (PI / 2).toFloat()
        val up = floatArrayOf(sin(angle), cos(angle))
        val sky = skyOf(frame)
        return ExtendedSunFrame(
            sun = floatArrayOf(up[0] * distance, up[1] * distance, frame.sunRadius),
            up = up,
            glowRadius = frame.glowRadius,
            sunColor = channels(frame.sunColor),
            sky = sky,
            light = lightAt(progress),
            gather = gatherOf(sky),
            width = turned(if (isSideways) height else width, if (isSideways) width else height),
            height = turned(if (isSideways) width else height, if (isSideways) height else width),
        )
    }

    /** The colors of the sky of [frame] at [SKY_FRACTIONS] of its glow, one after the other. */
    private fun skyOf(frame: SunFrame): FloatArray {
        val sky = FloatArray(SKY_FRACTIONS.size * 3)
        SKY_FRACTIONS.forEachIndexed { index, fraction ->
            val color = scene.skyColorAt(frame, frame.sunX + fraction * frame.glowRadius, frame.sunY)
            channels(color).copyInto(sky, index * 3)
        }
        return sky
    }

    /** How much closer to the sun the colors of [sky] lie than in the simple sun. */
    private fun gatherOf(sky: FloatArray): Float = 1f + GATHER * glow * innerExcess(sky)

    /**
     * From 1 for a sky that is far brighter at the sun than at its end down to -0.4 for the opposite, where a full step
     * would cost too much light.
     */
    private fun innerExcess(sky: FloatArray): Float {
        fun brightness(stop: Int) = 0.3f * sky[3 * stop] + 0.6f * sky[3 * stop + 1] + 0.1f * sky[3 * stop + 2]
        val inner = brightness(0)
        val outer = brightness(SKY_FRACTIONS.lastIndex)
        return ((inner - outer) / max(max(inner, outer), 1f / 255f) * 2f).coerceIn(-0.4f, 1f)
    }

    /** Sets [phases], [PHASE_COUNT] angles within one turn, to where rays and shimmer are at [timeMillis]. */
    fun phasesAt(timeMillis: Long, phases: FloatArray) {
        val loop = (timeMillis % LOOP_MILLIS) / LOOP_MILLIS.toDouble()
        // Whole turns per loop, which is what makes the loop seamless; in double, as the shimmer turns many times.
        for (index in phases.indices) phases[index] = ((loop * TURNS_PER_LOOP[index] + STARTS[index]) % 1.0 * 2 * PI).toFloat()
    }

    /** Fills [pixels], [width] times [height] ARGB colors row by row from the top, without the pulse. A landscape stands still in it. */
    fun fill(pixels: IntArray, width: Int, height: Int, progress: Float, timeMillis: Long = 0L) {
        val frame = frameAt(progress, width.toFloat() / height)
        val phases = FloatArray(PHASE_COUNT).also { phasesAt(timeMillis, it) }
        val color = FloatArray(3)
        val shortSide = min(width, height).toFloat()
        val painter = land?.painter(frame, progress, 1f / shortSide)
        val layer = LandscapeLayer()
        for (row in 0 until height) {
            for (column in 0 until width) {
                val x = (column + 0.5f - width / 2f) / shortSide
                val y = (height / 2f - row - 0.5f) / shortSide
                colorAt(frame, phases, x, y, color)
                val aboveEdge = y + frame.height / 2
                if (painter != null && aboveEdge < painter.top) {
                    layer.start(color)
                    painter.paint(x, aboveEdge, layer)
                    layer.color.copyInto(color)
                }
                pixels[row * width + column] = argb(color)
            }
        }
    }

    /**
     * The colors behind the rectangle from ([left], [top]) to ([right], [bottom]), like [SunScene.colorsBehind] in the
     * coordinates of the same [frame] on a screen whose short side is [shortSide] long. They come from the steps of the
     * picture itself, at distances from the sun all through the rectangle. As the rays move, each distance counts with a
     * ray, with the darkest gap between two of them and, if the alarm has a pulse, with its strongest glow.
     */
    fun colorsBehind(
        frame: SunFrame,
        progress: Float,
        shortSide: Float,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ): List<Int> {
        val sky = skyOf(frame)
        val gather = gatherOf(sky)
        val sun = channels(frame.sunColor)
        val sunLight = lightAt(progress)
        // The shimmer brings the disc and its glow a little closer.
        val shimmered = shimmer * SHIMMER_REACH * SHIMMER_WAVES * frame.sunRadius
        val nearest = hypot(frame.sunX.coerceIn(left, right) - frame.sunX, frame.sunY.coerceIn(top, bottom) - frame.sunY)
        val farthest = hypot(max(frame.sunX - left, right - frame.sunX), max(frame.sunY - top, bottom - frame.sunY))
        val plain = FloatArray(3)
        val drawn = FloatArray(3)
        return buildList {
            fun addWithGlow(pulse: Float, fromEdge: Float) {
                val halo = haloAt(sunLight, fromEdge, pulse)
                for (channel in 0..2) drawn[channel] = mix(drawn[channel], sun[channel], halo)
                add(argb(drawn))
            }
            for (step in 0..BEHIND_STEPS) {
                val distance = nearest + (farthest - nearest) * step / BEHIND_STEPS
                val fromEdge = max(distance - frame.sunRadius, 0f) / shortSide
                val glowFromEdge = max(distance - shimmered - frame.sunRadius, 0f) / shortSide
                skyColor(sky, min(distance * gather / max(frame.glowRadius, 1f), 1f), plain)
                plain.copyInto(drawn)
                addWithGlow(pulse = 0f, glowFromEdge)
                if (light.lightPlayPulse != LightPlayPulse.OFF) {
                    plain.copyInto(drawn)
                    addWithGlow(STRONGEST_PULSE, glowFromEdge)
                }
                val strength = rays * (1f - smoothstep(0f, RAY_REACH + RAY_REACH_CHANGE, fromEdge))
                if (strength > 0f) {
                    for (channel in 0..2) drawn[channel] = plain[channel] * (1f - RAY_DEPTH * strength * shade[channel])
                    addWithGlow(pulse = 0f, fromEdge)
                    for (channel in 0..2) drawn[channel] = mix(plain[channel], sky[channel], RAY_LIFT * strength)
                    addWithGlow(pulse = 0f, glowFromEdge)
                }
            }
            if (nearest - shimmered < frame.sunRadius) add(argb(sun))
        }
    }

    private fun lightAt(progress: Float): Float = min(progress * LIGHT_ARRIVAL, 1f)

    /** The color at a place in the coordinates of [frame] into [color], step by step as in the shader. */
    private fun colorAt(frame: ExtendedSunFrame, phases: FloatArray, x: Float, y: Float, color: FloatArray) {
        // Seen from the sun, with its up as y.
        val dx = x - frame.sun[0]
        val dy = y - frame.sun[1]
        var px = dx * frame.up[1] - dy * frame.up[0]
        var py = dx * frame.up[0] + dy * frame.up[1]
        val radius = frame.sun[2]

        val plainX = px
        val plainY = py
        // The shimmer moves the place, most of all at the disc. The rays and the sky stay still.
        val reach = shimmer * SHIMMER_REACH * radius * exp(-SHIMMER_FADE * max(hypot(px, py) - radius, 0f))
        val shimmerX = sin(py * 44f - phases[3]) + 0.6f * sin(py * 71f + px * 23f - phases[4])
        val shimmerY = sin(px * 37f + py * 29f - phases[4])
        px += reach * shimmerX
        py += reach * 0.6f * shimmerY
        val distance = hypot(plainX, plainY)

        skyAt(frame, plainX, plainY, color)

        // The rays.
        if (rays > 0f) {
            val angle = atan2(plainX, plainY)
            val wide = sin(angle * 7f + phases[0])
            val waves = 0.5f * wide + 0.3f * sin(angle * 13f - phases[1]) + 0.2f * sin(angle * 23f + phases[2])
            val ray = smoothstep(-0.8f, 0.8f, waves)
            val strength = rays * (1f - smoothstep(0f, RAY_REACH + RAY_REACH_CHANGE * wide, max(distance - radius, 0f)))
            for (channel in 0..2) {
                color[channel] = mix(color[channel], frame.sky[channel], RAY_LIFT * strength * ray) *
                    (1f - RAY_DEPTH * strength * (1f - ray) * shade[channel])
            }
        }

        withSun(frame, px, py, color)
    }

    /** The sky at a place seen from the sun into [color], as `skyAt` in the shader. */
    internal fun skyAt(frame: ExtendedSunFrame, x: Float, y: Float, color: FloatArray) {
        skyColor(frame.sky, min(hypot(x, y) * frame.gather / frame.glowRadius, 1f), color)
    }

    /** The color of [sky], made by [skyOf], at a [fraction] of the way from the sun to the end of its glow. */
    private fun skyColor(sky: FloatArray, fraction: Float, color: FloatArray) {
        for (channel in 0..2) {
            var value = mix(sky[channel], sky[3 + channel], (fraction / 0.3f).coerceIn(0f, 1f))
            value = mix(value, sky[6 + channel], ((fraction - 0.3f) / 0.35f).coerceIn(0f, 1f))
            color[channel] = mix(value, sky[9 + channel], ((fraction - 0.65f) / 0.35f).coerceIn(0f, 1f))
        }
    }

    /** Lays the glow and then the disc over [color], as `withSun` in the shader without the pulse. */
    internal fun withSun(frame: ExtendedSunFrame, x: Float, y: Float, color: FloatArray) {
        val radius = frame.sun[2]
        val sunDistance = hypot(x, y)
        val halo = haloAt(frame.light, max(sunDistance - radius, 0f), pulse = 0f)
        val softness = DISC_SOFTNESS + GLOW_SOFTNESS * glow
        val disc = ((radius - sunDistance) / max(softness * radius, 1e-4f)).coerceIn(0f, 1f)
        for (channel in 0..2) color[channel] = mix(mix(color[channel], frame.sunColor[channel], halo), frame.sunColor[channel], disc)
    }

    /** How much of the color of the sun its glow adds to the sky, at a distance from the edge of the disc. */
    private fun haloAt(sunLight: Float, fromEdge: Float, pulse: Float): Float =
        mix(haloStrength, 1f, pulse) * sunLight * exp(-fromEdge / (HALO_REACH + HALO_REACH_STEP * glow + PULSE_REACH * pulse))

    companion object {
        /** Rays and shimmer return to their start after this time. */
        const val LOOP_MILLIS = 600_000L

        /** The number of angles that move: three for the rays, two for the shimmer. */
        const val PHASE_COUNT = 5

        /** A ray takes 20 to 50 seconds to the place of its neighbor, the shimmer 2 to 3 seconds from wave to wave. */
        private val TURNS_PER_LOOP = intArrayOf(13, 19, 29, 211, 293)

        /** Where in its turn each one starts, for rays that do not stand in line at the start, which stills show. */
        private val STARTS = doubleArrayOf(0.15, 0.4, 0.7, 0.0, 0.2)

        private val SKY_FRACTIONS = floatArrayOf(0f, 0.3f, 0.65f, 1f)

        /** The light of the sun is all there after a fifth of the sunrise. */
        private const val LIGHT_ARRIVAL = 5f

        private const val SHADE_TINT = 0.6f
        private const val SHIMMER_REACH = 0.035f
        private const val SHIMMER_FADE = 6f

        /** The most its two waves add up to. */
        private const val SHIMMER_WAVES = 1.6f
        private const val RAY_REACH = 1f
        private const val RAY_REACH_CHANGE = 0.4f
        private const val RAY_LIFT = 0.35f
        private const val RAY_DEPTH = 0.32f

        /** The outer part of the disc that fades out, as drawn for the simple sun. */
        private const val DISC_SOFTNESS = 0.15f
        private const val GLOW_SOFTNESS = 0.45f
        private const val NATURAL_HALO = 0.4f
        private const val CLASSIC_HALO = 0.15f
        private const val HALO_REACH = 0.04f
        private const val HALO_REACH_STEP = 0.07f
        private const val GATHER = 0.35f
        private const val PULSE_REACH = 0.3f

        /** The distances from the sun that [colorsBehind] looks at. */
        private const val BEHIND_STEPS = 10

        /** Where the shader stops the pulse. */
        private const val STRONGEST_PULSE = 0.6f

        private fun mix(from: Float, to: Float, share: Float) = from + (to - from) * share

        private fun smoothstep(from: Float, to: Float, x: Float): Float {
            val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        private fun channels(argb: Int) = floatArrayOf(
            ((argb shr 16) and 0xFF) / 255f,
            ((argb shr 8) and 0xFF) / 255f,
            (argb and 0xFF) / 255f,
        )

        private fun argb(color: FloatArray): Int {
            fun channel(index: Int) = (color[index].coerceIn(0f, 1f) * 255f).roundToInt()
            return (0xFF shl 24) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
        }
    }
}
