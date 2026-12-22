package de.sununtouch.smartsunrise.domain.landscape

import de.sununtouch.smartsunrise.domain.ExtendedSunFrame
import de.sununtouch.smartsunrise.domain.ExtendedSunScene
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.ShaderMath.hash
import de.sununtouch.smartsunrise.domain.ShaderMath.mix
import de.sununtouch.smartsunrise.domain.ShaderMath.noise
import de.sununtouch.smartsunrise.domain.ShaderMath.smoothstep
import kotlin.math.floor

/**
 * The color that a part of a landscape has by day in white light, from 0 to 1. The end color of the alarm still tints it.
 * In a shader it stands for its color in that light, so that both ways of drawing share the numbers.
 */
internal class LandTone(val red: Float, val green: Float, val blue: Float) {
    override fun toString(): String = "landTone(vec3($red, $green, $blue))"
}

/**
 * The light on a landscape at one moment of the sunrise, and the helpers of [LANDSCAPE_GLSL] on the processor: change both
 * together. Colors are red, green and blue from 0 to 1 and are written into an array of the caller, as this runs for every
 * pixel. Motion is left out, since everything drawn here stands still.
 *
 * @param pixel The size of one pixel in short sides of the screen.
 */
internal class LandscapeLight(
    light: ScreenLight,
    land: LandscapeScene,
    private val sun: ExtendedSunScene,
    private val frame: ExtendedSunFrame,
    val progress: Float,
    pixel: Float,
) {
    val width: Float = frame.width
    val height: Float = frame.height

    /** The height of the landscape, for water that of the horizon. */
    val horizon: Float = height * land.heightShare

    /** The settings: the haze from 0 to 1, and the style from 0 for a silhouette to 1 for haze. */
    val haze: Float = land.haze
    val soft: Float = land.soft

    /** How high the center of the sun stands, and the radius of its disc. */
    val sunHeight: Float = frame.sunHeight
    val sunRadius: Float = frame.sun[2]
    val sunColor: FloatArray = frame.sunColor

    /** How much of its own light the sun gives already, from 0 to 1. */
    val sunLight: Float = frame.light

    /** Half a pixel and a little more, for smooth edges, as `landPixel`. */
    val pixel: Float = 0.75f * pixel

    val startColor: FloatArray = channels(light.startColor)
    val endColor: FloatArray = channels(if (light.fadeBetweenColors) light.endColor else light.startColor)

    /** How little of the colors of the land is left in the light of a colorful end color. */
    private val colorful = smoothstep(0.2f, 0.9f, endColor.max() - endColor.min())

    /** How far the day has come for the land, see `landDaylight`. */
    val daylight: Float = smoothstep(0.35f, 1f, progress)

    private val airColor = FloatArray(3)

    /** The sky without the sun, as `landSky`. */
    fun sky(x: Float, y: Float, into: FloatArray) = sun.skyAt(frame, x, y - sunHeight, into)

    /** The sky with the disc and its glow, as `landSkyAndSun`. */
    fun skyAndSun(x: Float, y: Float, into: FloatArray) {
        sky(x, y, into)
        sun.withSun(frame, x, y - sunHeight, into)
    }

    /** The color of the land by day in the light of the end color, as `landTone`. */
    fun tone(own: LandTone): FloatArray = floatArrayOf(own.red, own.green, own.blue).also {
        for (channel in 0..2) it[channel] = mix(it[channel], 0.75f, colorful) * endColor[channel]
    }

    /** What far things fade into, as `landAir`. */
    fun air(x: Float, into: FloatArray) = sky(x * 0.7f, horizon + 0.06f, into)

    /** The color of a layer of land from [near] 0 for the farthest to 1 for the nearest one, as `landColor`. */
    fun landColor(tone: FloatArray, near: Float, x: Float, into: FloatArray) {
        air(x, airColor)
        val night = mix(0.16f, 0.30f, soft)
        val day = mix(mix(0.92f, 0.58f, near), mix(1f, 0.86f, near), soft)
        val veil = ((1f - near) * mix(0.62f, 0.9f, soft) * (0.35f + 1.1f * haze)).coerceIn(0f, 0.94f)
        for (channel in 0..2) {
            val body = mix(airColor[channel] * night, tone[channel] * day, daylight)
            into[channel] = mix(body, airColor[channel], veil)
        }
    }

    /** Lays the mist at the foot of a layer over [color], as `landMist`. */
    fun mist(color: FloatArray, x: Float, y: Float, depth: Float, reach: Float, flow: Float) {
        val base = smoothstep(0f, reach, depth) * soft * (0.25f + 1.1f * haze)
        if (base <= 0f) return
        val drift = 1f + 0.6f * (noise(x * 3f + flow * STILL_DRIFT, y * 7f) - 0.5f)
        air(x, airColor)
        val amount = (base * drift).coerceIn(0f, 0.9f)
        for (channel in 0..2) color[channel] = mix(color[channel], airColor[channel], amount)
    }

    /** How much of a pixel lies inside of a shape, [depth] deep below its edge, as `landCover`. */
    fun cover(depth: Float, blur: Float): Float = smoothstep(-pixel - blur, pixel, depth)

    /**
     * Hands [found] the blends of [color] with up to [share] of [other], one after the other in [into], for
     * [LandscapePainter.extremes]. Two hues can give a darker blend than each of them, mostly close to the darker one, so
     * the steps are the smallest near [color].
     */
    fun blends(color: FloatArray, other: FloatArray, share: Float, into: FloatArray, found: (FloatArray) -> Unit) {
        for (step in 0..BLEND_STEPS) {
            val part = share * step * step / (BLEND_STEPS * BLEND_STEPS)
            for (channel in 0..2) into[channel] = mix(color[channel], other[channel], part)
            found(into)
        }
    }

    companion object {
        private const val BLEND_STEPS = 6

        /** Where the drift stands without motion, as `uLandDrift`. */
        const val STILL_DRIFT = 40f

        /** As `landNoise1`. */
        fun noise1(x: Float, seed: Float): Float {
            val cell = floor(x)
            val f = x - cell
            return mix(hash(cell, seed), hash(cell + 1f, seed), f * f * (3f - 2f * f))
        }

        /** The noise with its slope along x and y, as `landNoiseSlope`. */
        fun noiseSlope(x: Float, y: Float, into: FloatArray) {
            val cellX = floor(x)
            val cellY = floor(y)
            val fx = x - cellX
            val fy = y - cellY
            val ux = fx * fx * (3f - 2f * fx)
            val uy = fy * fy * (3f - 2f * fy)
            val a = hash(cellX, cellY)
            val b = hash(cellX + 1f, cellY)
            val c = hash(cellX, cellY + 1f)
            val twist = a - b - c + hash(cellX + 1f, cellY + 1f)
            into[0] = a + (b - a) * ux + (c - a) * uy + twist * ux * uy
            into[1] = 6f * fx * (1f - fx) * (b - a + twist * uy)
            into[2] = 6f * fy * (1f - fy) * (c - a + twist * ux)
        }

        private fun channels(argb: Int) = floatArrayOf(
            ((argb shr 16) and 0xFF) / 255f,
            ((argb shr 8) and 0xFF) / 255f,
            (argb and 0xFF) / 255f,
        )
    }
}
