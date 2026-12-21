package de.sununtouch.smartsunrise.domain

import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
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
}

/**
 * The tuning of [SunriseEffect.LIGHT_PLAY] in one place: how large the computed picture is, how often it is drawn and
 * which style a new alarm gets. The measurements behind them are in smart-sunrise#104: the processor cost follows the
 * frame rate only, the graphics cost the number of pixels only.
 */
object ShaderTuning {
    /**
     * The computed picture in parts of the screen along each side. The display enlarges it at no cost, and the soft
     * light of the effect loses little by it; 0.25 is a sixteenth of the pixels.
     */
    const val RENDER_SCALE = 0.25f

    /** Pictures per second while the light moves. */
    const val FRAMES_PER_SECOND = 24

    /**
     * The name of the style a new alarm starts with. A constant, as the database column takes it as its default; see
     * [DEFAULT_STYLE].
     */
    const val DEFAULT_STYLE_NAME = "RAYS"

    /** The style a new alarm starts with. */
    val DEFAULT_STYLE: LightPlayStyle = LightPlayStyle.valueOf(DEFAULT_STYLE_NAME)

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
    fun pictureSize(width: Int, height: Int, scale: Float = RENDER_SCALE): Pair<Int, Int> =
        max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())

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
     * that a frame the system drops does not slow the light down. The first frame takes the planned interval.
     */
    fun stepLength(elapsedNanos: Long?, framesPerSecond: Int = FRAMES_PER_SECOND): Float =
        if (elapsedNanos == null || elapsedNanos <= 0) {
            STEP_RATE / framesPerSecond
        } else {
            (elapsedNanos / NANOS_PER_SECOND * STEP_RATE).toFloat().coerceAtMost(MAX_STEPS_PER_FRAME)
        }

    private const val DEFAULT_REFRESH_RATE = 60f
    private const val NANOS_PER_SECOND = 1e9
}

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
    fun colorAt(x: Float, y: Float, progress: Float, aspect: Float): Int {
        val p = progress.coerceIn(0f, 1f)
        val sunX = (x - SUN_X) * aspect
        val sunY = y - sunHeight(p)
        val distance = sqrt(sunX * sunX + sunY * sunY)
        val sun = sunColor(p)
        var added = when (light.lightPlayStyle) {
            LightPlayStyle.RAYS -> rays(sunX, sunY, distance, sun)
            LightPlayStyle.AURORA -> aurora(x, y, p, aspect, sun)
            LightPlayStyle.CLOUDS -> clouds(x, y, p, aspect, distance, sun)
        }
        if (light.lightPlayStyle == LightPlayStyle.RAYS) added += sun * (smoothstep(HALO_OUTER, HALO_INNER, distance) * HALO)
        val disc = smoothstep(DISC_OUTER, DISC_INNER, distance)
        return finish(sky(y, p) + added * STILL_LIGHT + sun * (DISC_LIGHT * disc)).toArgb()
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

    /**
     * The color behind the middle of the screen, where the texts are, as the text on top of it has to suit it. The
     * light that moves through it is left out, as it comes and goes.
     */
    fun typicalColorAt(progress: Float): Int = finish(sky(TYPICAL_HEIGHT, progress.coerceIn(0f, 1f))).toArgb()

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

    private fun rays(sunX: Float, sunY: Float, distance: Float, sun: Rgb): Rgb {
        val angle = atan2(sunY, sunX)
        val ray = (0.5f + 0.5f * sin(angle * 9f + 2f * sin(distance * 14f))).pow(12) *
            smoothstep(0.06f, 0.09f, distance) * smoothstep(0.55f, 0.1f, distance)
        return sun * (ray * 0.03f)
    }

    private fun aurora(x: Float, y: Float, progress: Float, aspect: Float, sun: Rgb): Rgb {
        val height = 0.62f + 0.14f * (noise(x * 2.5f, 0f) - 0.5f)
        val band = exp(-((y - height) * 20f).pow(2))
        val streaks = 0.2f + 0.8f * noise(x * aspect * 18f, 0f)
        val night = AURORA_GREEN.mix(AURORA_VIOLET, smoothstep(height - 0.05f, height + 0.12f, y))
        return night.mix(sun, smoothstep(0.3f, 0.9f, progress)) * (band * streaks * 0.04f)
    }

    private fun clouds(x: Float, y: Float, progress: Float, aspect: Float, distance: Float, sun: Rgb): Rgb {
        val cloudX = x * aspect * 3.5f
        val cloudY = y * 3.5f
        val n = 0.65f * noise(cloudX, cloudY) + 0.35f * noise(cloudX * 2.3f + 7f, cloudY * 2.3f + 7f)
        val cloud = smoothstep(0.42f, 0.72f, n)
        val lit = (0.25f + 0.75f / (1f + 6f * distance)) * (0.3f + 0.7f * progress)
        return sun * (cloud * lit * 0.03f)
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
        const val TYPICAL_HEIGHT = 0.5f
        const val HALO = 0.025f
        const val HALO_INNER = 0.05f
        const val HALO_OUTER = 0.11f
        const val DISC_INNER = 0.06f
        const val DISC_OUTER = 0.075f
        const val DISC_LIGHT = 1.6f
        const val TONE = 1.4f

        /** A single frame has no feedback to pile its light up, so it is raised to look about the same. */
        const val STILL_LIGHT = 12f

        val NIGHT = Rgb(0.015f, 0.015f, 0.05f)
        val DAY_TOP = Rgb(0.10f, 0.13f, 0.36f)
        val AURORA_GREEN = Rgb(0.10f, 0.85f, 0.45f)
        val AURORA_VIOLET = Rgb(0.65f, 0.25f, 0.85f)

        fun mix(from: Float, to: Float, share: Float) = from + (to - from) * share

        fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        fun hash(x: Float, y: Float): Float {
            val value = sin(x * 127.1 + y * 311.7) * 43758.5453
            return (value - floor(value)).toFloat()
        }

        /** Smooth value noise from 0 to 1, as in the shader. */
        fun noise(x: Float, y: Float): Float {
            val cellX = floor(x)
            val cellY = floor(y)
            val fx = x - cellX
            val fy = y - cellY
            val ux = fx * fx * (3f - 2f * fx)
            val uy = fy * fy * (3f - 2f * fy)
            val bottom = mix(hash(cellX, cellY), hash(cellX + 1f, cellY), ux)
            val top = mix(hash(cellX, cellY + 1f), hash(cellX + 1f, cellY + 1f), ux)
            return mix(bottom, top, uy)
        }
    }
}
