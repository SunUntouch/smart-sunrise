package de.sununtouch.smartsunrise.domain.landscape

import de.sununtouch.smartsunrise.domain.ShaderMath.mix
import de.sununtouch.smartsunrise.domain.ShaderMath.smoothstep
import de.sununtouch.smartsunrise.domain.landscape.LandscapeLight.Companion.noise1
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.withSign

/**
 * Low mountains, smart-sunrise#126: six wooded ridges behind each other, falling to one side and to the other in turn, so
 * that a valley opens under the sun. The low sun lights their edges, and mist gathers at their feet. With motion strands of
 * mist flow through the valleys, and two buzzards circle on stretched wings.
 *
 * The ridges are drawn from the nearest one back, which leaves out all that is covered: most pixels show a single one.
 */
internal object LowMountainsLandscape : LandscapeScenery {

    override val glsl = """
// Depth inside a bird that flies towards us or away. `q` counts in half wingspans, `lift` bends the wings.
float lowMountainsBird(vec2 q, float lift) {
    float a = abs(q.x);
    return min(0.05 + 0.13 * (1.0 - smoothstep(0.0, 0.3, a)) + 0.05 * (1.0 - a) - abs(q.y - lift * a * (1.7 - 1.2 * a)), 1.0 - a);
}

// Depth inside one of two buzzards. They need 24 seconds for a round.
float lowMountainsBuzzards(vec2 p) {
    float best = -1.0;
    vec2 center = vec2(0.24, 1.2 * uLandHorizon + 0.33);
    if (abs(p.x - center.x + 0.05) > 0.25 || abs(p.y - center.y - 0.05) > 0.15) return best;
    for (int i = 0; i < 2; i++) {
        float n = float(i), turn = 6.2831853 * (landBeat(75.0) + 0.42 * n);
        vec2 q = p - center - vec2(-0.10 * n + 0.13 * cos(turn), 0.10 * n + 0.045 * sin(turn));
        float size = 0.034 - 0.008 * n;
        // They lean into the curve, and from the side the wings look shorter.
        q.y -= 0.22 * cos(turn) * q.x;
        best = max(best, lowMountainsBird(q / vec2(size * (0.45 + 0.55 * abs(cos(turn))), size), 0.28) * size);
    }
    return best;
}

// Long strands of mist that flow through a valley, only with motion.
vec3 lowMountainsStrands(vec3 color, vec2 p, float depth, float flow, float seed) {
    if (uLandMotion <= 0.0 || depth <= 0.0) return color;
    float wide = noise(vec2(p.x * 3.0 + flow * uLandDrift + seed, p.y * 11.0 + seed));
    float fine = noise(vec2(p.x * 7.0 + 2.0 * flow * uLandDrift, p.y * 28.0 + 2.0 * wide + seed));
    float amount = smoothstep(0.42, 0.80, 0.65 * wide + 0.35 * fine) * smoothstep(0.0, 0.10, depth);
    return mix(color, landAir(p.x), amount * min(1.5 * uLandMotion, 1.0) * (0.30 + 0.45 * uLandHaze));
}

vec3 land(vec2 p, vec3 color) {
    if (uLandMotion > 0.0) {
        float birds = lowMountainsBuzzards(p);
        if (birds > -0.01) color = mix(color, landColor(landCoolTone(), 0.8, p.x), landCover(birds, 0.0) * 0.9 * min(4.0 * uLandMotion, 1.0));
    }

    vec3 tone = mix(landCoolTone(), landWarmTone(), 0.12);
    // The low sun shines past the edges, by day also farther away from it.
    float glow = exp(-mix(2.6, 1.5, landDaylight()) * distance(p, vec2(0.0, uLandSun))) * smoothstep(0.1, 0.5, uProgress) * mix(0.95, 0.75, uLandSoft) * (1.0 - 0.1 * landDaylight());

    // On a screen that is wider than high the slopes level out, so that they leave the sky to the sun.
    float aside = abs(p.x) - 0.5;
    if (aside > 0.0) aside = 0.25 * (1.0 - exp(-4.0 * aside));
    aside = (aside + 0.5) * sign(p.x);

    // Hills and slopes are lower in a low landscape.
    float relief = min(sqrt(uLandHorizon / 0.62), 1.0);

    // From the nearest ridge to the farthest one, as long as anything shows behind.
    vec3 shown = vec3(0.0);
    float open = 1.0;
    for (int i = 5; i >= 0 && open > 0.001; i--) {
        float n = float(i), near = n / 5.0;
        // Every other one falls to the other side.
        float side = mod(n, 2.0) * 2.0 - 1.0;
        float wood = relief * near * near * mix(1.0, 0.35, uLandSoft);
        float blur = 0.010 * uLandSoft * (1.0 - near);
        float ground = uLandHorizon * mix(1.20, 0.34, near) + relief * (side * aside * mix(0.10, 0.36, near) + aside * aside * 0.30);
        if (p.y > ground + 0.0925 * relief + 0.032 * wood + blur + landPixel) continue;
        float x = p.x + 3.0 * n;
        ground += relief * ((landNoise1(x * 3.1, 20.0 + n) - 0.5) * 0.15 + (landNoise1(x * 8.0, 40.0 + n) - 0.5) * 0.035);
        float depth = ground - p.y;
        // The tops of the woods, only on the near ridges and only where they can show.
        float edge = depth;
        if (edge < landPixel) edge += wood * (0.040 * abs(fract(x * 38.0) - 0.5) * landNoise1(x * 38.0, 60.0) + 0.012 * landNoise1(x * 90.0, 70.0));
        float cover = landCover(edge, blur);
        if (cover <= 0.0) continue;
        vec3 ridge = landMist(landColor(tone, near, p.x), p, depth, mix(0.10, 0.34, near), side);
        ridge = lowMountainsStrands(ridge, p, depth, side, 17.0 * n);
        ridge = mix(ridge, landSunColor(), glow * (1.0 - 0.6 * near) * exp(-max(depth, 0.0) * mix(70.0, 26.0, uLandSoft)));
        shown += ridge * cover * open;
        open *= 1.0 - cover;
    }
    return shown + color * open;
}
"""

    override fun painter(light: LandscapeLight): LandscapePainter = Painter(light)

    /** `land` without motion, under the same names. */
    private class Painter(private val light: LandscapeLight) : LandscapePainter {
        private val soft = light.soft
        private val relief = min(sqrt(light.horizon / 0.62f), 1f)

        private val tone = FloatArray(3) { mix(light.coolTone[it], light.warmTone[it], 0.12f) }
        private val glowFall = mix(2.6f, 1.5f, light.daylight)
        private val glowLight = smoothstep(0.1f, 0.5f, light.progress) * mix(0.95f, 0.75f, soft) * (1f - 0.1f * light.daylight)

        private val ridge = FloatArray(3)
        private val shown = FloatArray(3)
        private val air = FloatArray(3)
        private val blend = FloatArray(3)

        // The farthest ridge is the highest one in the middle, and the ones that rise to a side are highest at its edge.
        override val foot = max(lowest(0), 0f)
        override val top = (0..NEAREST).maxOf(::highest)

        private fun near(ridge: Int) = ridge / NEAREST.toFloat()
        private fun side(ridge: Int) = if (ridge % 2 == 0) -1f else 1f
        private fun wood(near: Float) = relief * near * near * mix(1f, 0.35f, soft)
        private fun blur(near: Float) = 0.010f * soft * (1f - near)

        /** How far a place counts from the middle: on a screen that is wider than high the slopes level out. */
        private fun aside(x: Float): Float {
            val over = abs(x) - 0.5f
            return if (over > 0f) (0.5f + 0.25f * (1f - exp(-4f * over))).withSign(x) else x
        }

        /** The ground of a ridge without its hills. */
        private fun base(ridge: Int, aside: Float): Float =
            light.horizon * mix(1.20f, 0.34f, near(ridge)) +
                relief * (side(ridge) * aside * mix(0.10f, 0.36f, near(ridge)) + aside * aside * 0.30f)

        /** What the edge of a ridge never falls below, and what it never rises above. */
        private fun lowest(ridge: Int) =
            base(ridge, -side(ridge) * mix(0.10f, 0.36f, near(ridge)) / 0.60f) - HILLS * relief - blur(near(ridge)) - light.pixel
        private fun highest(ridge: Int) =
            base(ridge, side(ridge) * aside(light.width / 2)) + HILLS * relief + TREES * wood(near(ridge)) + blur(near(ridge)) + light.pixel

        override fun paint(x: Float, y: Float, onto: LandscapeLayer) {
            val glow = glowLight * exp(-glowFall * hypot(x, y - light.sunHeight))
            val aside = aside(x)
            shown.fill(0f)
            var open = 1f
            for (i in NEAREST downTo 0) {
                if (open <= 0.001f) break
                val near = near(i)
                val wood = wood(near)
                val blur = blur(near)
                val base = base(i, aside)
                if (y > base + HILLS * relief + TREES * wood + blur + light.pixel) continue
                val hillX = x + 3f * i
                val hills = (noise1(hillX * 3.1f, 20f + i) - 0.5f) * 0.15f + (noise1(hillX * 8f, 40f + i) - 0.5f) * 0.035f
                val depth = base + relief * hills - y
                val edge = if (depth < light.pixel) depth + wood * trees(hillX) else depth
                val cover = light.cover(edge, blur)
                if (cover <= 0f) continue
                light.landColor(tone, near, x, ridge)
                light.mist(ridge, x, y, depth, mix(0.10f, 0.34f, near), side(i))
                val rim = glow * (1f - 0.6f * near) * exp(-max(depth, 0f) * mix(70f, 26f, soft))
                for (channel in 0..2) shown[channel] += mix(ridge[channel], light.sunColor[channel], rim) * cover * open
                open *= 1f - cover
            }
            if (open >= 1f) return
            for (channel in 0..2) shown[channel] /= 1f - open
            onto.cover(shown, 1f - open)
        }

        private fun trees(x: Float): Float {
            val tree = x * 38f
            return 0.040f * abs(tree - floor(tree) - 0.5f) * noise1(tree, 60f) + 0.012f * noise1(x * 90f, 70f)
        }

        override fun extremes(from: Float, to: Float, found: (FloatArray) -> Unit) {
            // The sun next to what shows here lights the edges the most.
            val rim = glowLight * exp(-glowFall * max(max(from - light.sunHeight, light.sunHeight - to), 0f))
            for (i in 0..NEAREST) {
                // Not above its own edge, and not where the next one covers it.
                if (highest(i) < from || i < NEAREST && lowest(i + 1) > to) continue
                for (step in 0 until EXTREME_SIDES) {
                    val x = light.width / 2 * step / (EXTREME_SIDES - 1)
                    light.landColor(tone, near(i), x, ridge)
                    light.air(x, air)
                    for (mist in 0..2) {
                        for (channel in 0..2) blend[channel] = mix(ridge[channel], air[channel], MOST_MIST * mist / 2)
                        found(blend)
                    }
                    for (channel in 0..2) blend[channel] = mix(ridge[channel], light.sunColor[channel], rim * (1f - 0.6f * near(i)))
                    found(blend)
                }
            }
            // The buzzards circle a little above the land, so they may cross what reaches over its edge.
            if (to >= top) {
                light.landColor(light.coolTone, 0.8f, light.width / 4, ridge)
                found(ridge)
            }
        }
    }

    /** The number of the nearest ridge, counted from 0 for the farthest one. */
    private const val NEAREST = 5

    /** How far the hills of a ridge reach above and below its base, and the tops of its woods above them, with full relief. */
    private const val HILLS = 0.0925f
    private const val TREES = 0.032f

    /** The mist never covers more than this, with the strands in front of it. */
    private const val MOST_MIST = 0.98f
    private const val EXTREME_SIDES = 3
}
