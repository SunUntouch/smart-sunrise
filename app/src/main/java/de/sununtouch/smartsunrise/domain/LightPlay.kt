package de.sununtouch.smartsunrise.domain

import de.sununtouch.smartsunrise.domain.ShaderMath.mix
import de.sununtouch.smartsunrise.domain.ShaderMath.noise
import de.sununtouch.smartsunrise.domain.ShaderMath.smoothstep
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What the light of [SunriseEffect.LIGHT_PLAY] adds to its picture each moment. The order is the index the shader
 * reads (`uPreset`), so new styles go at the end.
 */
enum class LightPlayStyle {
    /** Rays and rings of light that stream out of the sun. */
    RAYS,

    /** A curtain of light that sways and rises, green and violet at night, in the sunrise colors later. */
    AURORA,

    /** Soft clouds that drift sideways, lit by the sun. */
    CLOUDS,

    /**
     * The three one after the other over the sunrise, with soft blends: the aurora at night, clouds at dawn and rays
     * once the sun is up. One picture whose motion and light blend, so it costs no more than a single style.
     */
    JOURNEY,

    /**
     * The three at once, each with its own trails and motion, put together at the end. About three times the graphics
     * work of a single style, which the small picture easily carries.
     */
    LAYERED,
}

/**
 * How strongly the light pulses with the playing sound, see [AudioEnvelope].
 *
 * @property amplitude The factor on the loudness and the onsets that reach the shader. [GENTLE] is the calm pulse
 * chosen on the phone (smart-sunrise#104); the stronger ones only scale it.
 */
enum class LightPlayPulse(val amplitude: Float) {
    OFF(0f),
    GENTLE(1f),
    MEDIUM(1.6f),
    STRONG(2.2f),
}

/**
 * How large the computed picture is, in parts of the screen along each side. The display enlarges it at no cost, and
 * the soft light loses little by it: on the phone 1/8 looked the same as 1/4 (smart-sunrise#104).
 */
enum class LightPlayScale(val factor: Float) {
    EIGHTH(0.125f),
    QUARTER(0.25f),
    HALF(0.5f),
}

/**
 * The tuning of [SunriseEffect.LIGHT_PLAY] in one place: the defaults of a new alarm and the timing of the drawing.
 * The measurements behind them are in smart-sunrise#104: the processor cost follows the frame rate only, the graphics
 * cost the number of pixels only. Defaults that are database column defaults are constants of their name or text.
 */
object ShaderTuning {
    /** The name of the style a new alarm starts with; see [DEFAULT_STYLE]. */
    const val DEFAULT_STYLE_NAME = "RAYS"

    /** The style a new alarm starts with. */
    val DEFAULT_STYLE: LightPlayStyle = LightPlayStyle.valueOf(DEFAULT_STYLE_NAME)

    /** The name of the picture size of a new alarm; see [DEFAULT_SCALE]. */
    const val DEFAULT_SCALE_NAME = "EIGHTH"

    /** The picture size of a new alarm: no visible difference to 1/4 on the phone, at a quarter of the pixels. */
    val DEFAULT_SCALE: LightPlayScale = LightPlayScale.valueOf(DEFAULT_SCALE_NAME)

    /** The name of the pulse of a new alarm; see [DEFAULT_PULSE]. */
    const val DEFAULT_PULSE_NAME = "OFF"

    /** A new optional feature starts switched off. */
    val DEFAULT_PULSE: LightPlayPulse = LightPlayPulse.valueOf(DEFAULT_PULSE_NAME)

    /** The frame rates to choose from. */
    val FRAME_RATES: List<Int> = listOf(20, 24, 30, 60)

    /** Pictures per second of a new alarm: 30 looked a little smoother on the phone, 24 is fine at less power. */
    const val DEFAULT_FRAMES_PER_SECOND = 24

    /** [DEFAULT_FRAMES_PER_SECOND] as the text of the database column default. */
    const val DEFAULT_FRAMES_PER_SECOND_TEXT = "24"

    /** [framesPerSecond] if it is one of [FRAME_RATES], else the default, for values read from a file or the database. */
    fun frameRateOrDefault(framesPerSecond: Int): Int =
        if (framesPerSecond in FRAME_RATES) framesPerSecond else DEFAULT_FRAMES_PER_SECOND

    /** How often a still picture follows the sunrise while animations are switched off in the system. */
    const val STILL_FRAME_MILLIS = 2_000L

    /** How often the pulse is aligned with the playing sound again. */
    const val PULSE_SYNC_MILLIS = 1_000L

    /**
     * The simulation rate the speeds of the shader are tuned for: one step of 1/30 s moves the light by its tuned
     * distance, so the speed stays the same at every frame rate.
     */
    const val STEP_RATE = 30f

    /** A late frame moves the light by at most this many steps, so that a pause does not end in a jump. */
    const val MAX_STEPS_PER_FRAME = 3f

    /** The size of the computed picture for a view of [width] by [height] pixels, at least one pixel each way. */
    fun pictureSize(width: Int, height: Int, scale: Float): Pair<Int, Int> =
        max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())

    /**
     * How many pixels the short side of the picture of [light] gets whatever the size of the screen, or null where the
     * picture is a part of the screen, see [LightPlayScale]. The fractal is all fine lines, which the small picture of
     * the soft effects breaks into blocks, so it has the quality of the simple fractal instead (smart-sunrise#131).
     */
    fun fixedShortSide(light: ScreenLight): Int? =
        if (light.effect == SunriseEffect.MANDELBROT_EXTENDED) light.fractalQuality.shortSide else null

    /** The size of the computed picture of [light] for a view of [width] by [height] pixels, never larger than the view. */
    fun pictureSize(width: Int, height: Int, light: ScreenLight): Pair<Int, Int> {
        val shortSide = fixedShortSide(light) ?: return pictureSize(width, height, light.lightPlayScale.factor)
        return pictureSize(width, height, min(1f, shortSide.toFloat() / max(1, min(width, height))))
    }

    /**
     * The delay until the next frame is asked for. The callback comes on the first display refresh after the delay, so
     * half a refresh is taken off to land close to the wanted interval.
     */
    fun frameDelayMillis(framesPerSecond: Int, refreshRate: Float): Long {
        val refresh = if (refreshRate > 0f) refreshRate else DEFAULT_REFRESH_RATE
        return max(0, (1000f / framesPerSecond - 500f / refresh).roundToInt()).toLong()
    }

    /**
     * The length of the step from the last frame to this one in units of 1/30 s, from the real time between them, so
     * that a frame the system drops does not slow the light down. The first frame, [elapsedNanos] 0 or less, takes the
     * planned interval. A plain Long, so that the frame loop allocates nothing.
     */
    fun stepLength(elapsedNanos: Long, framesPerSecond: Int): Float =
        if (elapsedNanos <= 0) {
            STEP_RATE / framesPerSecond
        } else {
            (elapsedNanos / NANOS_PER_SECOND * STEP_RATE).toFloat().coerceAtMost(MAX_STEPS_PER_FRAME)
        }

    private const val DEFAULT_REFRESH_RATE = 60f
    private const val NANOS_PER_SECOND = 1e9
}

/**
 * The shares of rays, aurora and clouds in [LightPlayStyle.JOURNEY] at a [progress] of the sunrise: the aurora at
 * night, the clouds at dawn and the rays once the sun is up, with soft blends that add up to 1. The shader uses the
 * same edges (`journeyWeights` in `LightPlayShaders`).
 */
fun journeyWeights(progress: Float): FloatArray {
    fun smooth(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
    val aurora = 1f - smooth(JOURNEY_AURORA_END, JOURNEY_CLOUDS_FULL, progress)
    val rays = smooth(JOURNEY_RAYS_START, JOURNEY_RAYS_FULL, progress)
    return floatArrayOf(rays, aurora, (1f - aurora - rays).coerceAtLeast(0f))
}

private const val JOURNEY_AURORA_END = 0.15f
private const val JOURNEY_CLOUDS_FULL = 0.35f
private const val JOURNEY_RAYS_START = 0.5f
private const val JOURNEY_RAYS_FULL = 0.7f

/**
 * The picture of [SunriseEffect.LIGHT_PLAY] without its motion, as the shader draws a single frame without feedback:
 * the sky, the light of the style and the sun disc. For still pictures (alarm cards, the sky of the list) and for the
 * colors of the texts on the alarm screen. The formulas follow `LightPlayShaders` and have to change with them.
 */
class LightPlayScene(private val light: ScreenLight) {

    private val start = Rgb.of(light.startColor)
    private val end = if (light.fadeBetweenColors) Rgb.of(light.endColor) else start

    /**
     * The color at [x] (0 left .. 1 right) and [y] (0 bottom .. 1 top) of a picture of [aspect] = width / height, at a
     * [progress] of the sunrise from 0 to 1, as ARGB.
     */
    fun colorAt(x: Float, y: Float, progress: Float, aspect: Float): Int =
        colorAt(x, y, progress, aspect, STILL_LIGHT, isPeak = false)

    /**
     * The color with the light of the style raised by [strength]. With [isPeak] every ray, streak and cloud is right here, as
     * they all move through each place sooner or later.
     */
    private fun colorAt(x: Float, y: Float, progress: Float, aspect: Float, strength: Float, isPeak: Boolean): Int {
        val p = progress.coerceIn(0f, 1f)
        val sunX = (x - SUN_X) * aspect
        val sunY = y - sunHeight(p)
        val distance = sqrt(sunX * sunX + sunY * sunY)
        val sun = sunColor(p)
        fun raysWithHalo() = rays(sunX, sunY, distance, sun, isPeak) + sun * (smoothstep(HALO_OUTER, HALO_INNER, distance) * HALO)
        val added = when (light.lightPlayStyle) {
            LightPlayStyle.RAYS -> raysWithHalo()
            LightPlayStyle.AURORA -> aurora(x, y, p, aspect, sun, isPeak)
            LightPlayStyle.CLOUDS -> clouds(x, y, p, aspect, distance, sun, isPeak)
            LightPlayStyle.JOURNEY -> {
                val weights = journeyWeights(p)
                raysWithHalo() * weights[0] + aurora(x, y, p, aspect, sun, isPeak) * weights[1] +
                    clouds(x, y, p, aspect, distance, sun, isPeak) * weights[2]
            }
            LightPlayStyle.LAYERED ->
                (raysWithHalo() + aurora(x, y, p, aspect, sun, isPeak) + clouds(x, y, p, aspect, distance, sun, isPeak)) * LAYER_SHARE
        }
        val disc = smoothstep(DISC_OUTER, DISC_INNER, distance)
        return finish(sky(y, p) + added * strength + sun * (DISC_LIGHT * disc)).toArgb()
    }

    /** Fills [pixels], [width] times [height] ARGB colors row by row from the top, with the picture at [progress]. */
    fun fill(pixels: IntArray, width: Int, height: Int, progress: Float) {
        val aspect = width.toFloat() / height
        for (row in 0 until height) {
            val y = 1f - (row + 0.5f) / height
            for (column in 0 until width) {
                pixels[row * width + column] = colorAt((column + 0.5f) / width, y, progress, aspect)
            }
        }
    }

    /** The sky at a height [y] from 0 (bottom) to 1 (top), without the light that moves through it. */
    fun skyColorAt(y: Float, progress: Float): Int = finish(sky(y, progress.coerceIn(0f, 1f))).toArgb()

    /**
     * The colors that can lie behind the rectangle from ([left], [top]) to ([right], [bottom]), in pixels from the top left
     * of a picture of [width] times [height]: the bare sky, the strongest light of the style on it, and the sun disc where
     * it reaches in. Only the extremes are returned, the darkest and brightest one and those of each channel, as all
     * others lie between them.
     */
    fun colorsBehind(
        progress: Float,
        width: Float,
        height: Float,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ): Set<Int> {
        val aspect = width / height
        val rows = List(BEHIND_ROWS + 1) { 1f - (top + (bottom - top) * it / BEHIND_ROWS) / height }
        val columns = List(BEHIND_COLUMNS + 1) { (left + (right - left) * it / BEHIND_COLUMNS) / width }
        val colors = buildList {
            fun addPlace(x: Float, y: Float) {
                add(colorAt(x, y, progress, aspect, strength = 0f, isPeak = true))
                add(colorAt(x, y, progress, aspect, STILL_LIGHT, isPeak = true))
            }
            for (y in rows) for (x in columns) addPlace(x, y)
            // The place nearest to the sun, so that a disc between the others counts as well.
            addPlace(SUN_X.coerceIn(columns.first(), columns.last()), sunHeight(progress).coerceIn(rows.last(), rows.first()))
        }
        val measures = listOf<(Int) -> Double>(
            { ReadableColor.luminance(it) },
            { ((it shr 16) and 0xFF).toDouble() },
            { ((it shr 8) and 0xFF).toDouble() },
            { (it and 0xFF).toDouble() },
        )
        return measures.flatMapTo(mutableSetOf()) { measure -> listOf(colors.minBy(measure), colors.maxBy(measure)) }
    }

    /** The sun climbs from near the lower edge to below the middle over the sunrise. */
    private fun sunHeight(progress: Float) = mix(SUN_LOW, SUN_HIGH, progress)

    private fun sunColor(progress: Float): Rgb {
        val dim = start * START_SHADE
        val middle = start.mix(end, 0.5f)
        return when {
            progress < THIRD -> dim.mix(start, progress / THIRD)
            progress < 2 * THIRD -> start.mix(middle, (progress - THIRD) / THIRD)
            else -> middle.mix(end, (progress - 2 * THIRD) / (1f - 2 * THIRD))
        }
    }

    private fun sky(y: Float, progress: Float): Rgb {
        val top = NIGHT.mix(DAY_TOP, smoothstep(0f, 0.8f, progress))
        val low = NIGHT.mix(start * LOW_SKY_SHADE, smoothstep(0.1f, 1f, progress))
        return low.mix(top, smoothstep(0f, 0.9f, y)) * (0.2f + 0.8f * progress)
    }

    private fun rays(sunX: Float, sunY: Float, distance: Float, sun: Rgb, isPeak: Boolean): Rgb {
        val angle = atan2(sunY, sunX)
        val beam = if (isPeak) 1f else (0.5f + 0.5f * sin(angle * 9f + 2f * sin(distance * 14f))).pow(12)
        val ray = beam *
            smoothstep(0.06f, 0.09f, distance) * smoothstep(0.55f, 0.1f, distance)
        return sun * (ray * 0.03f)
    }

    private fun aurora(x: Float, y: Float, progress: Float, aspect: Float, sun: Rgb, isPeak: Boolean): Rgb {
        val height = if (isPeak) y.coerceIn(0.55f, 0.69f) else 0.62f + 0.14f * (noise(x * 2.5f, 0f) - 0.5f)
        val band = exp(-((y - height) * 20f).pow(2))
        val streaks = if (isPeak) 1f else 0.2f + 0.8f * noise(x * aspect * 18f, 0f)
        val night = AURORA_GREEN.mix(AURORA_VIOLET, smoothstep(height - 0.05f, height + 0.12f, y))
        return night.mix(sun, smoothstep(0.3f, 0.9f, progress)) * (band * streaks * 0.04f)
    }

    private fun clouds(x: Float, y: Float, progress: Float, aspect: Float, distance: Float, sun: Rgb, isPeak: Boolean): Rgb {
        val cloud = if (isPeak) 1f else cloudAt(x, y, aspect)
        val lit = (0.25f + 0.75f / (1f + 6f * distance)) * (0.3f + 0.7f * progress)
        return sun * (cloud * lit * 0.075f)
    }

    private fun cloudAt(x: Float, y: Float, aspect: Float): Float {
        // Wider than high, with a swirl of the shape itself (domain warp), as in the shader at time 0.
        var qx = x * aspect * 2.2f
        var qy = y * 4f
        val warpX = noise(qx * 0.7f, qy * 0.7f)
        val warpY = noise(qx * 0.7f + 4f, qy * 0.7f + 4f)
        qx += 0.2f * warpX
        qy += 0.2f * warpY
        // Four turned octaves.
        var n = 0f
        var amplitude = 0.5f
        repeat(CLOUD_OCTAVES) {
            n += amplitude * noise(qx, qy)
            val turnedX = 0.8f * qx - 0.6f * qy
            val turnedY = 0.6f * qx + 0.8f * qy
            qx = turnedX * 2.1f + 3.7f
            qy = turnedY * 2.1f + 3.7f
            amplitude *= 0.45f
        }
        return smoothstep(0.42f, 0.74f, n / CLOUD_AMPLITUDE_SUM)
    }

    /** Soft tone mapping, which keeps added light from clipping. */
    private fun finish(color: Rgb) = Rgb(
        1f - exp(-TONE * color.red),
        1f - exp(-TONE * color.green),
        1f - exp(-TONE * color.blue),
    )

    /** A color with channels from 0 to 1, as in the shader. */
    private data class Rgb(val red: Float, val green: Float, val blue: Float) {
        operator fun plus(other: Rgb) = Rgb(red + other.red, green + other.green, blue + other.blue)
        operator fun times(factor: Float) = Rgb(red * factor, green * factor, blue * factor)
        fun mix(other: Rgb, share: Float) = Rgb(
            red + (other.red - red) * share,
            green + (other.green - green) * share,
            blue + (other.blue - blue) * share,
        )

        fun toArgb(): Int {
            fun channel(value: Float) = (value.coerceIn(0f, 1f) * 255f).roundToInt()
            return (0xFF shl 24) or (channel(red) shl 16) or (channel(green) shl 8) or channel(blue)
        }

        companion object {
            fun of(argb: Int) = Rgb(
                ((argb shr 16) and 0xFF) / 255f,
                ((argb shr 8) and 0xFF) / 255f,
                (argb and 0xFF) / 255f,
            )
        }
    }

    private companion object {
        const val SUN_X = 0.5f
        const val SUN_LOW = 0.06f
        const val SUN_HIGH = 0.42f
        const val THIRD = 0.33f
        const val START_SHADE = 0.55f
        const val LOW_SKY_SHADE = 0.85f
        const val HALO = 0.025f
        const val HALO_INNER = 0.05f
        const val HALO_OUTER = 0.11f
        const val DISC_INNER = 0.06f
        const val DISC_OUTER = 0.075f
        const val DISC_LIGHT = 1.6f
        const val TONE = 1.4f

        /** A single frame has no feedback to pile its light up, so it is raised to look about the same. */
        const val STILL_LIGHT = 12f

        const val CLOUD_OCTAVES = 4

        /** The grid of [colorsBehind]. */
        const val BEHIND_ROWS = 8
        const val BEHIND_COLUMNS = 6

        /** 0.5 + 0.225 + 0.10125 + 0.0455625: the sum of the octave amplitudes, so the clouds run from 0 to 1. */
        const val CLOUD_AMPLITUDE_SUM = 0.8718125f

        /** Each layer of [LightPlayStyle.LAYERED] adds this share of its light, so that three are not three times as bright. */
        const val LAYER_SHARE = 0.7f

        val NIGHT = Rgb(0.015f, 0.015f, 0.05f)
        val DAY_TOP = Rgb(0.10f, 0.13f, 0.36f)
        val AURORA_GREEN = Rgb(0.10f, 0.85f, 0.45f)
        val AURORA_VIOLET = Rgb(0.65f, 0.25f, 0.85f)
    }
}
