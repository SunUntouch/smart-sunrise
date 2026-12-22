package de.sununtouch.smartsunrise.domain.landscape

import de.sununtouch.smartsunrise.domain.Landscape

/**
 * One landscape, drawn twice (smart-sunrise#126): in the shader of the extended sun, where it moves, and on the processor
 * for the simple sun and for stills, where it stands. Each has a file of its own with both, such as [SeaLandscape]; change
 * both together.
 *
 * Both count places from the middle of the edge that points down, with y away from it, in short sides of the screen, and
 * both may only lay colors over the picture (`mix` in the shader, [LandscapeLayer.cover] here) and never read it: the
 * simple sun gets the land as a layer of its own.
 */
internal interface LandscapeScenery {

    /**
     * GLSL that defines `vec3 land(vec2 p, vec3 color)`: the picture with the land in front at `p`, where `color` is the sky
     * with the sun. It may use everything of [LANDSCAPE_GLSL] and of the noise in the header of the shaders; names of its own
     * start with the name of the landscape. With `uLandMotion` at 0 it is the picture of the [painter].
     *
     * Motion follows from `uLandDrift` alone, which jumps from 289 to 0: noise moves by whole multiples of it, everything
     * else through `landBeat` and `landSwing`.
     */
    val glsl: String

    /** The same land without motion, for one moment of the sunrise. */
    fun painter(light: LandscapeLight): LandscapePainter

    companion object {
        /** What draws [landscape], or null for none and for one that is not built yet. */
        fun of(landscape: Landscape): LandscapeScenery? = when (landscape) {
            Landscape.NONE -> null
            Landscape.SEA -> SeaLandscape
            Landscape.LOW_MOUNTAINS -> LowMountainsLandscape
            Landscape.HIGH_MOUNTAINS -> HighMountainsLandscape
            Landscape.DESERT -> DesertLandscape
            Landscape.FOREST -> ForestLandscape
            Landscape.LAKE -> LakeLandscape
            Landscape.CITY -> CityLandscape
        }
    }
}

/** Draws a landscape at one moment of the sunrise. It keeps values between two calls, so each thread needs its own. */
internal interface LandscapePainter {

    /** The height up to which nothing but land shows, over the whole width. */
    val foot: Float

    /** The height above which the land never reaches. */
    val top: Float

    /** Lays the land at the place ([x], [y]) over [onto], the farthest part first. */
    fun paint(x: Float, y: Float, onto: LandscapeLayer)

    /**
     * Tells the darkest and the brightest colors that the land can show between the heights [from] and [to], also while it
     * moves: they decide the colors of the texts and buttons in front of it. [found] must not keep the array.
     */
    fun extremes(from: Float, to: Float, found: (FloatArray) -> Unit)
}

/** One pixel of land: colors laid over each other, starting from nothing or from a picture behind. */
internal class LandscapeLayer {

    /** Red, green and blue from 0 to 1, already multiplied with [opacity]. */
    val color = FloatArray(3)

    /** How much of what is behind the pixel is covered, from 0 to 1. */
    var opacity = 0f
        private set

    /** Starts with nothing. */
    fun clear() {
        color.fill(0f)
        opacity = 0f
    }

    /** Starts with the color of the picture behind. */
    fun start(background: FloatArray) {
        background.copyInto(color)
        opacity = 1f
    }

    /** Lays [over] on top, as `mix(color, over, amount)` in the shader. */
    fun cover(over: FloatArray, amount: Float) {
        for (channel in 0..2) color[channel] += (over[channel] - color[channel]) * amount
        opacity += (1f - opacity) * amount
    }
}
