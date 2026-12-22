package de.sununtouch.smartsunrise.domain.landscape

import de.sununtouch.smartsunrise.domain.ShaderMath.hash
import de.sununtouch.smartsunrise.domain.ShaderMath.mix
import de.sununtouch.smartsunrise.domain.ShaderMath.smoothstep
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * A clearing in a forest of spruces, smart-sunrise#126: five rows of trees behind each other, on ground that rises to both
 * sides.
 *
 * With motion the tops sway in slow gusts, strands of mist pass between the rows, and fireflies glow in the dark first part
 * of the sunrise, see [fireflyLight]. A still picture has none of them.
 *
 * Both versions go from the nearest row to the farthest one and stop where nothing behind can show. Trees are only looked for
 * between the ground of a row and the height of its tallest tree.
 */
internal object ForestLandscape : LandscapeScenery {

    /**
     * How bright a firefly gets at most, as a share of the brightest channel of the sun. The small lights in the dark may
     * outshine the night sky, but never come near the sun, so that they do not wake anybody.
     */
    const val FIREFLY_LIGHT = 0.5f

    private const val FIREFLY_COME = 0.28f
    private const val FIREFLY_GO = 0.30f
    private const val FIREFLY_GONE = 0.52f

    /** The share of a firefly at its brightest in the color of its pixel: it grows with the sunrise and goes with the day. */
    fun fireflyLight(sunColor: FloatArray, progress: Float): Float = FIREFLY_LIGHT * sunColor.max() *
        smoothstep(0.02f, FIREFLY_COME, progress) * (1f - smoothstep(FIREFLY_GO, FIREFLY_GONE, progress))

    override val glsl = """
// The size of the trees and the hills: 1 for the usual height on a portrait phone, smaller for a lower landscape and on a wide
// screen, and larger for a higher one, but not by as much.
float forestScale() {
    float share = uLandHorizon / 0.644;
    return min(share, 0.5 + 0.5 * share);
}

// Depth below the edge of the spruce in the cell of p.x and its two neighbors. No tree is higher than 3.4 times `size`.
float forestTrees(vec2 p, float ground, float size, float seed, float sway) {
    // The wind bends the tops, the foot stays where it is.
    float up = clamp((p.y - ground) / (3.0 * size), 0.0, 1.0);
    float x = p.x / size - sway * up * up;
    float cell = floor(x);
    float best = ground - p.y;
    for (int i = -1; i <= 1; i++) {
        float id = cell + float(i);
        float chance = hash(vec2(id, seed));
        float fall = ground + size * (1.7 + 1.7 * fract(7.0 * chance + 0.37)) - p.y;
        // Branches in steps, wider towards the ground.
        float wide = fall * 0.19 * (0.62 + 0.55 * fract(fall / size * 3.4)) + 0.004 * size;
        best = max(best, min((wide - abs(x - id - 0.2 - 0.6 * chance) * size) * 1.6, fall));
    }
    return best;
}

// Long strands of mist that pass between the rows, only with motion.
vec3 forestStrands(vec3 color, vec2 p, float depth, float flow, float seed) {
    if (uLandMotion <= 0.0 || depth <= 0.0) return color;
    float wide = noise(vec2(p.x * 3.0 + flow * uLandDrift + seed, p.y * 11.0 + seed));
    float fine = noise(vec2(p.x * 7.0 + 2.0 * flow * uLandDrift, p.y * 28.0 + 2.0 * wide + seed));
    float amount = smoothstep(0.42, 0.80, 0.65 * wide + 0.35 * fine) * smoothstep(0.0, 0.12, depth);
    return mix(color, landAir(p.x), amount * min(1.5 * uLandMotion, 1.0) * (0.30 + 0.45 * uLandHaze));
}

// How much of a firefly shows. One lives in three of ten cells of a grid and never leaves it. It glows up and dies down softly
// within 6 to 9 seconds.
float forestFireflies(vec2 p) {
    float light = $FIREFLY_LIGHT * max(uSunColor[0], max(uSunColor[1], uSunColor[2])) * min(2.0 * uLandMotion, 1.0)
        * smoothstep(0.02, $FIREFLY_COME, uProgress) * (1.0 - smoothstep($FIREFLY_GO, $FIREFLY_GONE, uProgress))
        * (1.0 - smoothstep(0.95, 1.25, p.y / uLandHorizon));
    if (light <= 0.0) return 0.0;
    const float CELL = 0.12;
    vec2 cell = floor(p / CELL);
    float a = hash(cell + vec2(50.0, 0.0));
    if (a > 0.3) return 0.0;
    float b = hash(cell + vec2(90.0, 60.0));
    vec2 at = 0.5 + 0.26 * vec2(landSwing(70.0 + floor(90.0 * b), a), landSwing(60.0 + floor(140.0 * a), b));
    vec2 d = (fract(p / CELL) - at) * CELL;
    float glow = 0.5 + 0.5 * landSwing(200.0 + floor(100.0 * b), a + b);
    return light * glow * glow * min(exp(-dot(d, d) / 0.00002) + 0.22 * exp(-dot(d, d) / 0.00022), 1.0);
}

vec3 land(vec2 p, vec3 color) {
    float scale = forestScale();
    // Above the tallest trees at the edge of the screen, of the farthest row or of the nearest one.
    if (p.y > max(0.98 * uLandHorizon + 0.342 * scale, 1.104 * scale - 0.12 * uLandHorizon)) return color;
    float aside = p.x / uLandSize[0];
    float gust = uLandMotion <= 0.0 ? 0.0 : uLandMotion * 1.1 * (landNoise1(p.x * 1.2 - 2.0 * uLandDrift, 224.0) - 0.5);
    float firefly = forestFireflies(p);
    // From the front to the back: the colors so far, and how much of what comes behind them still shows.
    vec3 front = firefly * vec3(0.86, 0.95, 0.42);
    float open = 1.0 - firefly;
    for (int i = 4; i >= 0; i--) {
        float n = float(i), near = n / 4.0;
        float side = mod(n, 2.0) * 2.0 - 1.0;
        float size = scale * mix(0.034, 0.17, near * near);
        // A clearing: the ground rises to both sides.
        float ground = uLandHorizon * mix(0.98, -0.12, near) + scale * aside * (aside * mix(0.5, 1.7, near) + side * 0.10);
        if (p.y > ground + 0.05 * scale + 3.4 * size) continue;
        ground += scale * 0.08 * (landNoise1(p.x * 3.0 / scale + 5.0 * n, 220.0 + n) - 0.5);
        float depth = ground - p.y;
        // Slow gusts wander through the wood, with a little trembling on top.
        if (depth < 0.01) depth = forestTrees(p, ground, size, 230.0 + n, gust + 0.15 * uLandMotion * landSwing(290.0 + 10.0 * n, 0.8 * p.x + 0.3 * n));
        float covered = landCover(depth, 0.004 * uLandSoft * (1.0 - near));
        if (covered <= 0.0) continue;

        vec3 trees = landColor(landCoolTone(), near, p.x);
        trees = landMist(trees, p, ground + 2.2 * size - p.y, scale * mix(0.12, 0.55, near), side);
        trees = forestStrands(trees, p, ground + 1.2 * size - p.y, side, 19.0 * n);
        // The low sun shines past the tops.
        float rim = exp(-max(ground + 2.0 * size - p.y, 0.0) * mix(70.0, 26.0, uLandSoft)) * exp(-2.6 * distance(p, vec2(0.0, uLandSun)))
            * smoothstep(0.1, 0.5, uProgress) * mix(0.6, 0.3, uLandSoft) * (1.0 - 0.6 * landDaylight());
        front += open * covered * mix(trees, landSunColor(), rim * (1.0 - near));
        open *= 1.0 - covered;
        if (open < 0.0005) return front;
    }
    return front + open * color;
}
"""

    override fun painter(light: LandscapeLight): LandscapePainter = Painter(light)

    /** The functions of the shader without motion, under the same names. */
    private class Painter(private val light: LandscapeLight) : LandscapePainter {
        private val soft = light.soft
        private val scale = min(light.horizon / 0.644f, 0.5f + 0.5f * light.horizon / 0.644f)
        private val rows = Array(ROWS) { Row(it, light.horizon, scale, light.width) }

        // The ground of the farthest row, a little beside the middle, where it is the lowest.
        override val foot = light.horizon * 0.98f - 0.045f * scale - 0.002f
        override val top = rows.maxOf { it.top }

        private val color = FloatArray(3)
        private val front = FloatArray(3)
        private val air = FloatArray(3)
        private val blend = FloatArray(3)

        override fun paint(x: Float, y: Float, onto: LandscapeLayer) {
            front.fill(0f)
            var open = 1f
            for (number in ROWS - 1 downTo 0) {
                val row = rows[number]
                val rough = row.groundAt(x / light.width)
                if (y > rough + 0.05f * scale + 3.4f * row.size) continue
                val ground = rough + scale * 0.08f * (LandscapeLight.noise1(x * 3f / scale + 5f * number, 220f + number) - 0.5f)
                var depth = ground - y
                if (depth < 0.01f) depth = trees(x, y, ground, row)
                val covered = light.cover(depth, 0.004f * soft * (1f - row.near))
                if (covered <= 0f) continue

                light.landColor(light.coolTone, row.near, x, color)
                light.mist(color, x, y, ground + 2.2f * row.size - y, scale * mix(0.12f, 0.55f, row.near), row.side)
                val rim = rimLight * exp(-max(ground + 2f * row.size - y, 0f) * mix(70f, 26f, soft)) *
                    exp(-2.6f * hypot(x, y - light.sunHeight)) * (1f - row.near)
                for (channel in 0..2) front[channel] += open * covered * mix(color[channel], light.sunColor[channel], rim)
                open *= 1f - covered
                if (open < 0.0005f) break
            }
            val opacity = 1f - open
            if (opacity <= 0f) return
            for (channel in 0..2) front[channel] /= opacity
            onto.cover(front, opacity)
        }

        private val rimLight = smoothstep(0.1f, 0.5f, light.progress) * mix(0.6f, 0.3f, soft) * (1f - 0.6f * light.daylight)

        private fun trees(x: Float, y: Float, ground: Float, row: Row): Float {
            val size = row.size
            val column = x / size
            val cell = floor(column)
            var best = ground - y
            for (offset in -1..1) {
                val id = cell + offset
                val chance = row.chances[id.toInt() + row.firstTree]
                val fall = ground + size * (1.7f + 1.7f * fraction(7f * chance + 0.37f)) - y
                if (fall <= best) continue
                val wide = fall * 0.19f * (0.62f + 0.55f * fraction(fall / size * 3.4f)) + 0.004f * size
                best = max(best, min((wide - abs(column - id - 0.2f - 0.6f * chance) * size) * 1.6f, fall))
            }
            return best
        }

        override fun extremes(from: Float, to: Float, found: (FloatArray) -> Unit) {
            val firefly = fireflyLight(light.sunColor, light.progress)
            for (side in 0 until EXTREME_SIDES) {
                val x = 0.5f * light.width * side / (EXTREME_SIDES - 1)
                light.air(x, air)
                for (row in rows) {
                    if (from > row.top) continue
                    // From the bare trees to the thickest mist in front of them, which is thinner without haze.
                    light.landColor(light.coolTone, row.near, x, color)
                    foundUpTo(color, air, MOST_MIST, found)
                    if (side == 0) foundUpTo(color, light.sunColor, rimLight * (1f - row.near), found)
                }
                // The brightest one is in front of the mist.
                if (firefly > 0f && from < light.horizon * 1.25f) {
                    for (channel in 0..2) blend[channel] = mix(air[channel], FIREFLY_COLOR[channel], firefly)
                    found(blend)
                }
            }
        }

        /** Two hues can give a darker blend than each of them, so the middle of the way counts as well as its ends. */
        private fun foundUpTo(color: FloatArray, other: FloatArray, share: Float, found: (FloatArray) -> Unit) {
            for (step in 0..2) {
                for (channel in 0..2) blend[channel] = mix(color[channel], other[channel], share * step / 2)
                found(blend)
            }
        }
    }

    /** One row of trees, from [number] 0 for the farthest. */
    private class Row(number: Int, horizon: Float, private val scale: Float, width: Float) {
        val near = number / (ROWS - 1f)

        /** To which side its ground rises a little more, and its mist flows. */
        val side = if (number % 2 == 0) -1f else 1f
        val size = scale * mix(0.034f, 0.17f, near * near)
        private val middle = horizon * mix(0.98f, -0.12f, near)

        /** The number of cells with a tree from the middle to beside the edge of the screen, and the hash of each tree. */
        val firstTree = (width / 2 / size).toInt() + 3
        val chances: FloatArray by lazy(LazyThreadSafetyMode.NONE) {
            FloatArray(2 * firstTree + 1) { hash((it - firstTree).toFloat(), 230f + number) }
        }

        /** The highest tree at the edge of the screen could reach this. */
        val top = groundAt(0.5f * side) + 0.05f * scale + 3.4f * size

        /** The height of the ground without its bumps, [aside] being the place from -0.5 to 0.5 across the screen. */
        fun groundAt(aside: Float) = middle + scale * aside * (aside * mix(0.5f, 1.7f, near) + side * 0.10f)
    }

    private val FIREFLY_COLOR = floatArrayOf(0.86f, 0.95f, 0.42f)

    private const val ROWS = 5
    private const val MOST_MIST = 0.9f
    private const val EXTREME_SIDES = 3

    private fun fraction(value: Float) = value - floor(value)
}
