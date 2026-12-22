package de.sununtouch.smartsunrise.domain.landscape

import de.sununtouch.smartsunrise.domain.ShaderMath.mix
import de.sununtouch.smartsunrise.domain.ShaderMath.smoothstep
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The sea with two headlands and a small sailing boat, smart-sunrise#126.
 *
 * Every wave mirrors the sky at a height of its own, following from how far it leans, and those that lean just right mirror
 * the sun: narrow and dense at the horizon, wider and in single glints towards the viewer. A glint is never brighter than
 * the sun, and it grows and shrinks with its wave, so that nothing flashes. With motion the swell rolls towards the viewer,
 * the boat rocks and drifts, and now and then a few gulls cross the picture.
 */
internal object SeaLandscape : LandscapeScenery {

    // The colors by day. They stand before the shader, which reads them.
    private val WATER = LandTone(0.26f, 0.58f, 0.66f)
    private val COAST = LandTone(0.50f, 0.64f, 0.42f)
    private val BOAT = LandTone(0.62f, 0.38f, 0.28f)
    private val GULL = LandTone(0.42f, 0.36f, 0.34f)

    override val glsl = """
// Depth inside a bird that flies towards us or away. `q` counts in half wingspans, `lift` bends the wings.
float seaBird(vec2 q, float lift) {
    float a = abs(q.x);
    return min(0.05 + 0.13 * (1.0 - smoothstep(0.0, 0.3, a)) + 0.05 * (1.0 - a) - abs(q.y - lift * a * (1.7 - 1.2 * a)), 1.0 - a);
}

// Depth inside one of four gulls. Every 43 seconds they need 20 seconds from one side to the other.
float seaGulls(vec2 p, float low) {
    float t = uLandDrift * 42.0 / 289.0, k = floor(t);
    float way = fract(t) * 2.2 - 0.6;
    float to = hash(vec2(k, 400.0)) < 0.5 ? -1.0 : 1.0;
    vec2 at = vec2(to * (way - 0.5) * (uLandSize[0] + 0.5), low + 0.30 * hash(vec2(k, 401.0)) + 0.03 * sin(way * 9.0));
    float best = -1.0;
    if (abs(p.x - at.x) > 0.25 || abs(p.y - at.y) > 0.14) return best;
    for (int i = 0; i < 4; i++) {
        float n = float(i);
        float size = 0.030 * (0.75 + 0.5 * hash(vec2(n, 403.0)));
        vec2 q = p - at - vec2(-to * (0.075 * n - 0.11), (hash(vec2(n, 402.0)) - 0.5) * 0.15);
        // A few strokes, then they glide again.
        float stroke = landSwing(1290.0, 0.29 * n) * smoothstep(0.45, 0.7, landNoise1(2.0 * uLandDrift + 7.0 * n, 404.0));
        best = max(best, seaBird(q / size, 0.42 + 0.38 * stroke) * size);
    }
    return best;
}

vec3 seaWater(vec2 p) {
    float down = max(uLandHorizon - p.y, 0.0);
    float t = min(down / uLandHorizon, 1.0);

    // Three sizes of waves. Their crests get closer and narrower towards the horizon and roll towards the viewer.
    float row = 13.0 * log(t + 0.035);
    float column = p.x / (t + 0.10);
    vec3 swell = landNoiseSlope(vec2(column * 1.3 + 0.35 * row + 40.0, row * 0.8 + 80.0 - uLandDrift));
    vec3 ripple = landNoiseSlope(vec2(column * 5.0 - 0.7 * row + 90.0 + 2.0 * swell.x, row * 2.1 + 160.0 - 2.0 * uLandDrift));
    vec3 fine = landNoiseSlope(vec2(column * 11.0 + 0.9 * row + 20.0, row * 4.6 + 30.0 + 3.0 * ripple.x - 3.0 * uLandDrift));
    // Waves smaller than a pixel would flicker, so they fade out towards the horizon, the small ones first.
    vec3 seen = smoothstep(0.7, 2.2, (t + 0.035) * uLandHorizon / (13.0 * landPixel) / vec3(0.8, 2.1, 4.6));
    vec2 slope = 0.5 * seen.x * swell.yz + 0.6 * seen.y * ripple.yz + 0.4 * seen.z * fine.yz;
    float roll = sin(6.2831853 * (1.5 / (t + 0.16) + 1.4 * swell.x + 0.9 * p.x + landBeat(226.0))) * smoothstep(0.03, 0.28, t) * uLandMotion;
    slope.y += 0.22 * roll;

    // Each wave mirrors the sky at another height. The more it leans to the eye, the more of the dark water shows (Fresnel).
    vec3 mirror = landSky(vec2(p.x - slope.x * (0.03 + down), uLandHorizon + abs(down + 0.12 * slope.y)));
    vec3 deep = landColor($WATER, 0.35 + 0.65 * t, p.x);
    float grazing = clamp(0.05 + 0.5 * down + 0.11 * slope.y, 0.0, 1.0);
    vec3 water = mix(deep, mirror, mix(mix(0.2, 0.4, uLandSoft), 1.0, pow(1.0 - grazing, 5.0)));

    // The path of light: the waves that lean just so that they mirror the sun. At the horizon most of them do, in a narrow
    // band; towards the viewer the band gets wider, and only the steepest ones are left as single glints.
    float height = uLandSun - uLandHorizon;
    float risen = smoothstep(-1.1, 0.0, height / uSunDisc[2]);
    float aside = (p.x - 0.12 * slope.x * (0.1 + down)) / (discRadius() * mix(0.36, 1.6, t));
    float lean = mix(-0.65, 0.50, pow(t, 0.6)) - 0.35 * max(height, 0.0) * t + 0.30 * aside * aside + 0.3 * (1.0 - risen);
    float edge = mix(0.12, 0.40, uLandSoft) + 0.25 * exp(-t * 14.0);
    float glint = smoothstep(lean - edge, lean + edge, slope.y);
    water = mix(water, landSunColor(), glint * risen * uSunLight * exp(-1.1 * max(height - 0.3, 0.0)) * mix(0.95, 0.75, uLandSoft));

    return mix(water, landAir(p.x), exp(-t * mix(60.0, 9.0, uLandSoft)) * mix(0.3, 0.8, uLandSoft) * (0.4 + uLandHaze));
}

vec3 land(vec2 p, vec3 color) {
    float above = p.y - uLandHorizon;
    if (above > -0.02 && above < 0.2) {
        // Two headlands behind each other on the right.
        for (int i = 0; i < 2; i++) {
            float n = float(i);
            float x = p.x - 0.10 - 0.13 * n;
            float top = (0.10 + 0.05 * n) * smoothstep(0.0, 0.30, x) * (0.75 + 0.5 * landNoise1(p.x * 9.0, 11.0 + n)) - 0.002;
            vec3 c = landMist(landColor($COAST, 0.25 + 0.3 * n, p.x), p, top - above, 0.12, 1.0);
            color = mix(color, c, landCover(top - above, 0.004 * uLandSoft) * step(0.0, x));
        }
    }
    float isWater = landCover(-above, 0.012 * uLandSoft);
    if (isWater > 0.0) color = mix(color, seaWater(p), isWater);

    if (uLandMotion > 0.0) {
        float birds = seaGulls(p, uLandHorizon + 0.30);
        if (birds > -0.01) color = mix(color, landColor($GULL, 0.85, p.x), landCover(birds, 0.0) * 0.9 * min(4.0 * uLandMotion, 1.0));
    }

    // A small sailing boat. It rocks and heaves with the swell and drifts a little to and fro.
    vec2 b = p - vec2(-0.27 + 0.12 * uLandMotion * landSwing(10.0, -0.384), uLandHorizon - 0.055 + 0.008 * uLandMotion * landSwing(226.0, 0.2));
    b /= 0.105;
    if (abs(b.x) > 0.9 || abs(b.y - 0.5) > 0.8) return color;
    b.x += (0.16 * landSwing(226.0, 0.0) + 0.05 * landSwing(341.0, 0.3)) * uLandMotion * b.y;
    float mast = max(abs(b.x) - 0.012, max(-b.y, b.y - 1.0));
    float mainsail = max(max(0.035 - b.x, 0.16 - b.y), b.x * 1.9 + b.y - 0.98);
    float jib = max(max(b.x + 0.035, 0.16 - b.y), -b.x * 2.6 + b.y - 0.88);
    float hull = max(max(b.y - 0.10, -b.y - 0.06), abs(b.x) - 0.40 - b.y * 0.9);
    float boat = min(min(mast, hull), min(mainsail, jib)) * 0.105;
    vec3 boatColor = landColor($BOAT, 0.92, p.x);
    return mix(color, boatColor, landCover(-boat, 0.003 * uLandSoft) * mix(1.0, 0.75, uLandSoft));
}
"""

    override fun painter(light: LandscapeLight): LandscapePainter = Painter(light)

    /** `seaWater` and `land` without motion, under the same names. */
    private class Painter(private val light: LandscapeLight) : LandscapePainter {
        private val waterTone = light.tone(WATER)
        private val coastTone = light.tone(COAST)
        private val boatTone = light.tone(BOAT)

        /** Everything around the water, with how near it is. */
        private val parts = listOf(coastTone to 0.25f, coastTone to 0.55f, light.tone(GULL) to 0.85f, boatTone to 0.92f)

        private val horizon = light.horizon
        private val soft = light.soft

        override val foot = horizon
        override val top = horizon + HEADLAND_TOP

        private val landTone = FloatArray(3)
        private val deep = FloatArray(3)
        private val mirror = FloatArray(3)
        private val water = FloatArray(3)
        private val air = FloatArray(3)
        private val blend = FloatArray(3)
        private val swell = FloatArray(3)
        private val ripple = FloatArray(3)
        private val fine = FloatArray(3)

        // What the path of light has in common for all of the water.
        private val height = light.sunHeight - horizon
        private val risen = smoothstep(-1.1f, 0f, height / light.sunRadius)
        private val glintLight = risen * light.sunLight * exp(-1.1f * max(height - 0.3f, 0f)) * mix(0.95f, 0.75f, soft)

        override fun paint(x: Float, y: Float, onto: LandscapeLayer) {
            val above = y - horizon
            if (above > -0.02f && above < HEADLAND_TOP) {
                for (n in 0..1) {
                    val start = x - 0.10f - 0.13f * n
                    if (start < 0f) continue
                    val top = (0.10f + 0.05f * n) * smoothstep(0f, 0.30f, start) *
                        (0.75f + 0.5f * LandscapeLight.noise1(x * 9f, 11f + n)) - 0.002f
                    val cover = light.cover(top - above, 0.004f * soft)
                    if (cover <= 0f) continue
                    light.landColor(coastTone, 0.25f + 0.3f * n, x, landTone)
                    light.mist(landTone, x, y, top - above, 0.12f, 1f)
                    onto.cover(landTone, cover)
                }
            }
            val isWater = light.cover(-above, 0.012f * soft)
            if (isWater > 0f) {
                water(x, y)
                onto.cover(water, isWater)
            }
            boat(x, y, onto)
        }

        private fun boat(x: Float, y: Float, onto: LandscapeLayer) {
            val bx = (x + 0.27f) / BOAT_SIZE
            val by = (y - horizon + 0.055f) / BOAT_SIZE
            if (abs(bx) > 0.9f || abs(by - 0.5f) > 0.8f) return
            val mast = max(abs(bx) - 0.012f, max(-by, by - 1f))
            val mainsail = max(max(0.035f - bx, 0.16f - by), bx * 1.9f + by - 0.98f)
            val jib = max(max(bx + 0.035f, 0.16f - by), -bx * 2.6f + by - 0.88f)
            val hull = max(max(by - 0.10f, -by - 0.06f), abs(bx) - 0.40f - by * 0.9f)
            val cover = light.cover(-min(min(mast, hull), min(mainsail, jib)) * BOAT_SIZE, 0.003f * soft)
            if (cover <= 0f) return
            light.landColor(boatTone, 0.92f, x, landTone)
            onto.cover(landTone, cover * mix(1f, 0.75f, soft))
        }

        /** The color of the water into [water]. */
        private fun water(x: Float, y: Float) {
            val down = max(horizon - y, 0f)
            val t = min(down / horizon, 1f)

            val drift = LandscapeLight.STILL_DRIFT
            val row = 13f * ln(t + 0.035f)
            val column = x / (t + 0.10f)
            LandscapeLight.noiseSlope(column * 1.3f + 0.35f * row + 40f, row * 0.8f + 80f - drift, swell)
            LandscapeLight.noiseSlope(column * 5f - 0.7f * row + 90f + 2f * swell[0], row * 2.1f + 160f - 2f * drift, ripple)
            LandscapeLight.noiseSlope(column * 11f + 0.9f * row + 20f, row * 4.6f + 30f + 3f * ripple[0] - 3f * drift, fine)
            val size = (t + 0.035f) * horizon / (13f * light.pixel)
            val seenSwell = 0.5f * smoothstep(0.7f, 2.2f, size / 0.8f)
            val seenRipple = 0.6f * smoothstep(0.7f, 2.2f, size / 2.1f)
            val seenFine = 0.4f * smoothstep(0.7f, 2.2f, size / 4.6f)
            val slopeX = seenSwell * swell[1] + seenRipple * ripple[1] + seenFine * fine[1]
            val slopeY = seenSwell * swell[2] + seenRipple * ripple[2] + seenFine * fine[2]

            mirrored(x, t, down, slopeX, slopeY)

            val aside = (x - 0.12f * slopeX * (0.1f + down)) / (light.sunRadius * mix(0.36f, 1.6f, t))
            val lean = mix(-0.65f, 0.50f, t.pow(0.6f)) - 0.35f * max(height, 0f) * t + 0.30f * aside * aside +
                0.3f * (1f - risen)
            val edge = mix(0.12f, 0.40f, soft) + 0.25f * exp(-t * 14f)
            val glint = smoothstep(lean - edge, lean + edge, slopeY)
            for (channel in 0..2) water[channel] = mix(water[channel], light.sunColor[channel], glint * glintLight)
            seam(x, t)
        }

        /** The sky as a wave with this slope mirrors it, on the dark water, into [water]. */
        private fun mirrored(x: Float, t: Float, down: Float, slopeX: Float, slopeY: Float) {
            light.sky(x - slopeX * (0.03f + down), horizon + abs(down + 0.12f * slopeY), mirror)
            light.landColor(waterTone, 0.35f + 0.65f * t, x, deep)
            val grazing = (0.05f + 0.5f * down + 0.11f * slopeY).coerceIn(0f, 1f)
            val share = mix(mix(0.2f, 0.4f, soft), 1f, (1f - grazing).pow(5))
            for (channel in 0..2) water[channel] = mix(deep[channel], mirror[channel], share)
        }

        /** The haze over the water at the horizon. */
        private fun seam(x: Float, t: Float) {
            light.air(x, air)
            val share = exp(-t * mix(60f, 9f, soft)) * mix(0.3f, 0.8f, soft) * (0.4f + light.haze)
            for (channel in 0..2) water[channel] = mix(water[channel], air[channel], share)
        }

        override fun extremes(from: Float, to: Float, found: (FloatArray) -> Unit) {
            // A little over the edge, as a wave there mirrors what is beside the screen.
            val sides = FloatArray(EXTREME_SIDES) { 0.65f * light.width * it / (EXTREME_SIDES - 1) }
            if (to > horizon - BOAT_SIZE) {
                for (x in sides) {
                    light.air(x, air)
                    for ((tone, near) in parts) {
                        light.landColor(tone, near, x, landTone)
                        light.blends(landTone, air, 1f, blend, found)
                    }
                }
            }
            if (from >= horizon) return
            for (step in 0..EXTREME_STEPS) {
                val down = horizon - (from + (min(to, horizon) - from) * step / EXTREME_STEPS)
                val t = min(down / horizon, 1f)
                for (x in sides) {
                    // The waves that lean the most to either side, and the sun in both of them.
                    for (slope in floatArrayOf(-STEEPEST, 0f, STEEPEST)) {
                        mirrored(x, t, down, 0f, slope)
                        seam(x, t)
                        light.blends(water, light.sunColor, glintLight, blend, found)
                    }
                }
            }
        }
    }

    private const val BOAT_SIZE = 0.105f

    /** What the headlands never reach above the horizon. */
    private const val HEADLAND_TOP = 0.2f

    /** No wave leans further than this, with the roll of the swell. */
    private const val STEEPEST = 1.5f
    private const val EXTREME_STEPS = 4
    private const val EXTREME_SIDES = 3
}
