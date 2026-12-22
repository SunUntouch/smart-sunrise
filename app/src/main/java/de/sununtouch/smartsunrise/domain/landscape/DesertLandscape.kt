package de.sununtouch.smartsunrise.domain.landscape

import de.sununtouch.smartsunrise.domain.ShaderMath.mix
import de.sununtouch.smartsunrise.domain.ShaderMath.noise
import de.sununtouch.smartsunrise.domain.ShaderMath.smoothstep
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A desert of four broad, round dunes with a small caravan far away, smart-sunrise#126.
 *
 * Each dune has a crest that winds down to the viewer and parts the side that looks at the sun from the shaded one. With
 * motion the caravan walks, sand blows over the edges of the dunes, and towards the day the hot air above them trembles.
 *
 * Both versions go from the nearest dune to the farthest one and stop where nothing behind can show, so that most places
 * cost no more than one dune.
 */
internal object DesertLandscape : LandscapeScenery {

    // The colors by day. They stand before the shader, which reads them.
    private val SAND = LandTone(1.00f, 0.80f, 0.54f)
    private val SHADE = LandTone(0.72f, 0.55f, 0.42f)
    private val CARAVAN = LandTone(0.45f, 0.32f, 0.26f)

    override val glsl = """
// The dunes from the farthest to the nearest one. x and y are the place of the top, with y in heights of the landscape, z and
// w how wide the left and the right side run out.
const vec4 DESERT_DUNES[4] = vec4[4](
    vec4( 0.24, 1.10, 0.66, 0.50),
    vec4(-0.34, 0.98, 0.46, 0.62),
    vec4( 0.36, 0.77, 0.74, 0.50),
    vec4(-0.22, 0.49, 0.54, 0.84)
);
// Where the crests run: above 0 towards the sun, so that much of the dune lies in the shade.
const float DESERT_CRESTS[4] = float[4](0.80, 0.55, 1.05, 0.75);

// On a wide screen the dunes are wider as well.
float desertWidth() { return 1.0 + 0.7 * (uLandSize[0] - 1.0); }

// The edge of a dune against the sky without its bumps: round on top, one side long and gentle, the other one shorter.
float desertEdge(vec4 dune, float x) {
    float side = (x - dune.x) / (x < dune.x ? dune.z : dune.w);
    return uLandHorizon * (dune.y - 0.50 * (1.0 - exp(-side * side)));
}

// What the bumps add to it, never more than 0.015 up or down.
float desertBumps(float x, float number) { return (landNoise1(x * 2.2 + 9.0, 200.0 + number) - 0.5) * 0.030; }

// The sand in the light of the sun.
vec3 desertBright(float near, float x) {
    vec3 sand = $SAND;
    return mix(landColor(sand, near * 0.5, x), mix(sand, landSunColor(), 0.45), 0.75);
}

// The color of a dune, `depth` below its edge.
vec3 desertSand(vec4 dune, float number, float near, vec2 p, float x, float depth) {
    // The crest leaves the edge of the dune flat and winds down to the viewer in a long S.
    float toSun = dune.x < 0.0 ? 1.0 : -1.0;
    float fall = max(dune.y * uLandHorizon - p.y, 0.0);
    float crest = DESERT_CRESTS[int(number)] * (0.62 * sqrt(fall) - 0.55 * fall + 0.60 * fall * sin(fall * 11.0));
    float facing = toSun * (x - dune.x) - crest;
    float lit = smoothstep(-0.004 - 0.05 * uLandSoft, 0.006 + 0.03 * uLandSoft, facing);

    // The shaded side gets a little light back from the sand, away from the crest.
    vec3 shade = landColor($SHADE, near, p.x);
    shade *= 0.90 + mix(0.08, 0.22, near) * smoothstep(0.0, 0.45, -facing);
    // A round slope: brightest at the crest, turning away from the light further out.
    float strength = lit * smoothstep(0.12, 0.6, uProgress) * mix(1.0, 0.75, uLandSoft) * mix(1.0, 0.50, smoothstep(0.0, 0.55, facing));
    vec3 color = mix(shade, desertBright(near, p.x), strength);

    // Ripples of the wind on the near dunes, closer together towards the top. They end where they get too fine for the pixels.
    float ripples = smoothstep(0.03, 0.16, depth) * (1.0 - smoothstep(0.6, 1.6, 61.0 * landPixel / (fall + 0.10)));
    if (number > 0.0 && ripples > 0.0) {
        float wave = sin(46.0 * log(fall + 0.10) + 9.0 * facing + 5.0 * noise(vec2(x * 5.0, p.y * 9.0) + 7.0 * number));
        color *= 1.0 + 0.055 * ripples * wave * mix(0.35, 1.0, lit) * mix(1.0, 0.45, uLandSoft);
    }

    color = landMist(color, p, depth, 0.45, 1.0);
    // The low sun shines past the edge.
    float rim = exp(-max(depth, 0.0) * mix(70.0, 26.0, uLandSoft)) * exp(-2.6 * distance(p, vec2(0.0, uLandSun)))
        * smoothstep(0.1, 0.5, uProgress) * mix(0.8, 0.4, uLandSoft) * (1.0 - 0.6 * landDaylight());
    return mix(color, landSunColor(), rim * (1.0 - near));
}

// Depth inside the caravan on the farthest dune: a guide and three camels. They need two minutes from one side to the other.
float desertCaravan(vec2 p, float wide) {
    const float SIZE = 0.0135, GAP = 0.052;
    float lead = (0.5 - fract(landBeat(15.0) + 0.42)) * (uLandSize[0] + 0.5);
    if (abs(p.x - lead - 1.5 * GAP) > 2.1 * GAP) return -1.0;
    float i = clamp(floor((p.x - lead) / GAP + 0.5), 0.0, 3.0);
    float x = lead + i * GAP;
    vec2 q = vec2(x - p.x, p.y - desertEdge(DESERT_DUNES[0], x / wide) - desertBumps(x / wide, 0.0)) / SIZE;
    if (abs(q.x) > 2.0 || q.y > 3.0 || q.y < -1.0) return -1.0;
    float stride = 0.24 * landSwing(1204.0, 0.23 * i) * min(4.0 * uLandMotion, 1.0) * clamp(1.0 - q.y / 1.2, 0.0, 1.0);
    if (i < 0.5) {
        float body = min(0.40 - 0.12 * q.y - abs(q.x), min(q.y - 0.6, 1.7 - q.y));
        float legs = min(0.13 - abs(abs(q.x) - abs(stride)), 0.9 - q.y);
        return max(max(body, legs), 0.25 - distance(q, vec2(0.03, 1.85))) * SIZE;
    }
    float belly = (1.0 - length((q - vec2(0.0, 1.45)) / vec2(0.85, 0.40))) * 0.4;
    float hump = 0.36 - distance(q, vec2(-0.05, 1.82));
    float bend = clamp((q.y - 1.3) / 0.9, 0.0, 1.0);
    float neck = min(0.12 - abs(q.x - 0.72 - 0.45 * bend * bend), min(q.y - 1.25, 2.3 - q.y));
    float head = (1.0 - length((q - vec2(1.32, 2.26)) / vec2(0.34, 0.16))) * 0.16;
    float legs = min(0.10 - min(abs(q.x - 0.52 - stride), abs(q.x + 0.52 - stride)), 1.4 - q.y);
    return max(max(max(belly, hump), max(neck, head)), min(legs, q.y + 0.2)) * SIZE;
}

// How much sand blows over the edge of a dune, `above` over it: thin veils that come and go with the gusts.
float desertVeil(float x, float above, float number) {
    float gust = smoothstep(0.30, 0.65, landNoise1(x * 1.6 - 2.0 * uLandDrift + 13.0 * number, 210.0 + number));
    if (gust <= 0.0) return 0.0;
    float veil = noise(vec2(x * 13.0 - 7.0 * uLandDrift + 31.0 * number, above * 60.0 + 11.0 * number));
    return 0.9 * (exp(-27.0 * above) - 0.04) * smoothstep(0.20, 0.80, veil) * gust * min(1.6 * uLandMotion, 1.0);
}

// The hot air above the sand moves the light of the sun to and fro, more and more towards the day.
vec3 desertAir(vec2 p, vec3 color) {
    vec2 seen = vec2(p.x, p.y - uLandSun);
    float amount = 0.048 * uLandMotion * exp(-5.0 * max(p.y - uLandHorizon, 0.0)) * smoothstep(0.35, 0.9, uProgress)
        * (1.0 - smoothstep(0.0, 0.3, length(seen) - uSunDisc[2]));
    if (amount < 0.0005) return color;
    seen.x += amount * (noise(vec2(p.x * 5.0, p.y * 34.0 - 3.0 * uLandDrift)) - 0.5);
    return withSun(withRays(skyAt(seen), seen), shimmered(seen));
}

vec3 land(vec2 p, vec3 color) {
    if (p.y > uLandHorizon * DESERT_DUNES[0].y + 0.135) return desertAir(p, color);
    float wide = desertWidth();
    float x = p.x / wide;
    // From the front to the back: the colors so far, and how much of what comes behind them still shows.
    vec3 front = vec3(0.0);
    float open = 1.0;
    for (int i = 3; i >= 0; i--) {
        vec4 dune = DESERT_DUNES[i];
        float number = float(i), near = 0.12 + 0.88 * number / 3.0;
        float above = p.y - desertEdge(dune, x);
        if (above > (uLandMotion > 0.0 || i == 0 ? 0.135 : 0.025)) continue;
        above -= desertBumps(x, number);

        if (i == 0 && above > -0.02 && above < 0.06) {
            float walkers = landCover(desertCaravan(p, wide), 0.0) * 0.92;
            if (walkers > 0.0) front += open * walkers * landColor($CARAVAN, 0.75, p.x);
            open *= 1.0 - walkers;
        }
        if (uLandMotion > 0.0 && above > 0.0 && above < 0.119) {
            float veil = desertVeil(x, above, number);
            if (veil > 0.0) front += open * veil * mix(landAir(p.x), mix(desertBright(near, p.x), landSunColor(), 0.35), smoothstep(0.3, 0.8, uProgress));
            open *= 1.0 - veil;
        }
        float covered = landCover(-above, 0.006 * uLandSoft * (1.0 - near));
        if (covered > 0.0) front += open * covered * desertSand(dune, number, near, p, x, -above);
        open *= 1.0 - covered;
        if (open < 0.0005) return front;
    }
    return front + open * desertAir(p, color);
}
"""

    override fun painter(light: LandscapeLight): LandscapePainter = Painter(light)

    /** The functions of the shader without motion, under the same names. */
    private class Painter(private val light: LandscapeLight) : LandscapePainter {
        private val caravanTone = light.tone(CARAVAN)
        private val horizon = light.horizon
        private val soft = light.soft
        private val wide = 1f + 0.7f * (light.width - 1f)
        private val dawn = smoothstep(0.12f, 0.6f, light.progress) * mix(1f, 0.75f, soft)

        /** The caravan stands where the walk is at the drift of a still picture. */
        private val lead = (0.5f - fraction(LandscapeLight.STILL_DRIFT * 15f / 289f + 0.42f)) * (light.width + 0.5f)

        override val foot = (0..FOOT_STEPS).minOf { step ->
            val x = light.width / wide * (step.toFloat() / FOOT_STEPS - 0.5f)
            DUNES.maxOf { edge(it, x) }
        } - BUMPS - 0.01f

        // The edge of the farthest dune, the caravan on it and the sand that blows over it.
        override val top = horizon * DUNES[0].top + BUMPS + 0.12f

        private val sandTone = light.tone(SAND)
        private val shadeTone = light.tone(SHADE)
        private val glare = FloatArray(3) { mix(sandTone[it], light.sunColor[it], 0.45f) }
        private val sand = FloatArray(3)
        private val bright = FloatArray(3)
        private val front = FloatArray(3)
        private val air = FloatArray(3)
        private val blend = FloatArray(3)
        private var open = 1f

        override fun paint(x: Float, y: Float, onto: LandscapeLayer) {
            front.fill(0f)
            open = 1f
            val column = x / wide
            for (number in 3 downTo 0) {
                val dune = DUNES[number]
                val rough = y - edge(dune, column)
                if (rough > (if (number == 0) 0.135f else 0.025f)) continue
                val above = rough - bumps(column, number)
                if (number == 0 && above > -0.02f && above < 0.06f) {
                    val walkers = light.cover(caravan(x, y), 0f) * 0.92f
                    if (walkers > 0f) {
                        light.landColor(caravanTone, 0.75f, x, sand)
                        behind(sand, walkers)
                    }
                }
                val covered = light.cover(-above, 0.006f * soft * (1f - dune.near))
                if (covered > 0f) {
                    sand(dune, number, x, y, column, -above)
                    behind(sand, covered)
                }
                if (open < 0.0005f) break
            }
            val opacity = 1f - open
            if (opacity <= 0f) return
            for (channel in 0..2) front[channel] /= opacity
            onto.cover(front, opacity)
        }

        /** Adds what shows of [color] behind the front. */
        private fun behind(color: FloatArray, amount: Float) {
            for (channel in 0..2) front[channel] += open * amount * color[channel]
            open *= 1f - amount
        }

        private fun edge(dune: Dune, x: Float): Float {
            val side = (x - dune.x) / (if (x < dune.x) dune.left else dune.right)
            return horizon * (dune.top - 0.50f * (1f - exp(-side * side)))
        }

        private fun bumps(x: Float, number: Int) = (LandscapeLight.noise1(x * 2.2f + 9f, 200f + number) - 0.5f) * 2f * BUMPS

        /** The sand in the light of the sun, into [bright]. */
        private fun bright(near: Float, x: Float) {
            light.landColor(sandTone, near * 0.5f, x, bright)
            for (channel in 0..2) bright[channel] = mix(bright[channel], glare[channel], 0.75f)
        }

        /** The color of [dune] into [sand], [column] being [x] as the dunes see it. */
        private fun sand(dune: Dune, number: Int, x: Float, y: Float, column: Float, depth: Float) {
            val toSun = if (dune.x < 0f) 1f else -1f
            val fall = max(dune.top * horizon - y, 0f)
            val crest = dune.crest * (0.62f * sqrt(fall) - 0.55f * fall + 0.60f * fall * sin(fall * 11f))
            val facing = toSun * (column - dune.x) - crest
            val lit = smoothstep(-0.004f - 0.05f * soft, 0.006f + 0.03f * soft, facing)

            light.landColor(shadeTone, dune.near, x, sand)
            val returned = 0.90f + mix(0.08f, 0.22f, dune.near) * smoothstep(0f, 0.45f, -facing)
            val strength = lit * dawn * mix(1f, 0.50f, smoothstep(0f, 0.55f, facing))
            if (strength > 0f) bright(dune.near, x)
            for (channel in 0..2) sand[channel] = mix(sand[channel] * returned, bright[channel], strength)

            val ripples = smoothstep(0.03f, 0.16f, depth) * (1f - smoothstep(0.6f, 1.6f, 61f * light.pixel / (fall + 0.10f)))
            if (number > 0 && ripples > 0f) {
                val wave = sin(46f * ln(fall + 0.10f) + 9f * facing + 5f * noise(column * 5f + 7f * number, y * 9f + 7f * number))
                val factor = 1f + 0.055f * ripples * wave * mix(0.35f, 1f, lit) * mix(1f, 0.45f, soft)
                for (channel in 0..2) sand[channel] *= factor
            }

            light.mist(sand, x, y, depth, 0.45f, 1f)
            rim(x, y, depth, dune.near)
        }

        /** The light of the low sun past the edge, over [sand]. */
        private fun rim(x: Float, y: Float, depth: Float, near: Float) {
            val amount = exp(-max(depth, 0f) * mix(70f, 26f, soft)) * exp(-2.6f * hypot(x, y - light.sunHeight)) *
                smoothstep(0.1f, 0.5f, light.progress) * mix(0.8f, 0.4f, soft) * (1f - 0.6f * light.daylight) * (1f - near)
            for (channel in 0..2) sand[channel] = mix(sand[channel], light.sunColor[channel], amount)
        }

        /** As `desertCaravan` for a caravan that stands. */
        private fun caravan(x: Float, y: Float): Float {
            val number = floor((x - lead) / WALKER_GAP + 0.5f).coerceIn(0f, 3f)
            val at = lead + number * WALKER_GAP
            val qx = (at - x) / WALKER_SIZE
            if (abs(qx) > 2f) return -1f
            val qy = (y - edge(DUNES[0], at / wide) - bumps(at / wide, 0)) / WALKER_SIZE
            if (qy > 3f || qy < -1f) return -1f
            if (number == 0f) {
                val body = min(0.40f - 0.12f * qy - abs(qx), min(qy - 0.6f, 1.7f - qy))
                val legs = min(0.13f - abs(qx), 0.9f - qy)
                return max(max(body, legs), 0.25f - hypot(qx - 0.03f, qy - 1.85f)) * WALKER_SIZE
            }
            val belly = (1f - hypot(qx / 0.85f, (qy - 1.45f) / 0.40f)) * 0.4f
            val hump = 0.36f - hypot(qx + 0.05f, qy - 1.82f)
            val bend = ((qy - 1.3f) / 0.9f).coerceIn(0f, 1f)
            val neck = min(0.12f - abs(qx - 0.72f - 0.45f * bend * bend), min(qy - 1.25f, 2.3f - qy))
            val head = (1f - hypot((qx - 1.32f) / 0.34f, (qy - 2.26f) / 0.16f)) * 0.16f
            val legs = min(0.10f - min(abs(qx - 0.52f), abs(qx + 0.52f)), 1.4f - qy)
            return max(max(max(belly, hump), max(neck, head)), min(legs, qy + 0.2f)) * WALKER_SIZE
        }

        override fun extremes(from: Float, to: Float, found: (FloatArray) -> Unit) {
            val mist = (soft * (0.25f + 1.1f * light.haze) * 1.3f).coerceIn(0f, 0.9f)
            // The strongest ripples, darker and brighter.
            val ripple = 0.055f * mix(1f, 0.45f, soft)
            for (side in 0 until EXTREME_SIDES) {
                val x = 0.5f * light.width * side / (EXTREME_SIDES - 1)
                light.air(x, air)
                for (dune in DUNES) {
                    if (from > dune.top * horizon + BUMPS + 0.12f) continue
                    light.landColor(shadeTone, dune.near, x, sand)
                    bright(dune.near, x)
                    foundUpTo(sand, 0.90f * (1f - 0.35f * ripple), air, mist, found)
                    // Away from the crest, the shaded side is a little brighter.
                    foundUpTo(sand, (0.90f + mix(0.08f, 0.22f, dune.near)) * (1f + 0.35f * ripple), air, mist, found)
                    for (channel in 0..2) bright[channel] = mix(sand[channel], bright[channel], dawn)
                    foundUpTo(bright, 1f + ripple, air, mist, found)
                }
                if (to > horizon * (DUNES[0].top - 0.5f)) {
                    light.landColor(caravanTone, 0.75f, x, sand)
                    found(sand)
                }
            }
        }

        /** The blends of [color], brighter by [factor], with [other]. */
        private fun foundUpTo(color: FloatArray, factor: Float, other: FloatArray, share: Float, found: (FloatArray) -> Unit) {
            light.blends(FloatArray(3) { color[it] * factor }, other, share, blend, found)
        }
    }

    /**
     * One dune, as in `DESERT_DUNES` and `DESERT_CRESTS`: its top at [x] and at [top] heights of the landscape, the widths of
     * its sides, and its place from the farthest dune to the nearest one at 1.
     */
    private class Dune(val x: Float, val top: Float, val left: Float, val right: Float, val crest: Float, val near: Float)

    private val DUNES = arrayOf(
        Dune(0.24f, 1.10f, 0.66f, 0.50f, crest = 0.80f, near = 0.12f),
        Dune(-0.34f, 0.98f, 0.46f, 0.62f, crest = 0.55f, near = 0.12f + 0.88f / 3f),
        Dune(0.36f, 0.77f, 0.74f, 0.50f, crest = 1.05f, near = 0.12f + 1.76f / 3f),
        Dune(-0.22f, 0.49f, 0.54f, 0.84f, crest = 0.75f, near = 1f),
    )

    /** The bumps move the edge of a dune by no more than this. */
    private const val BUMPS = 0.015f
    private const val WALKER_SIZE = 0.0135f
    private const val WALKER_GAP = 0.052f
    private const val FOOT_STEPS = 32
    private const val EXTREME_SIDES = 3

    private fun fraction(value: Float) = value - floor(value)
}
