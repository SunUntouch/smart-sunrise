package de.sununtouch.smartsunrise.domain.landscape

import de.sununtouch.smartsunrise.domain.ShaderMath.hash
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

/**
 * A lake between two wooded hills, with a swan and reeds in front, smart-sunrise#126.
 *
 * The water is almost calm: it shows the hills, the sky and the sun once more upside down, bent by a gentle swell and by
 * ripples where a breath of wind touches it. There single waves also catch the light of the sun. With motion the waves run
 * slowly towards the viewer, mist flows along the hills, the swan glides past, now and then a fish leaves rings, and gusts
 * bend the reeds.
 */
internal object LakeLandscape : LandscapeScenery {

    // The colors by day. They stand before the shader, which reads them.
    private val HILL = LandTone(0.49f, 0.70f, 0.41f)
    private val WATER = LandTone(0.34f, 0.58f, 0.62f)
    private val REED = LandTone(0.60f, 0.58f, 0.32f)
    private val SWAN = LandTone(0.62f, 0.60f, 0.62f)

    override val glsl = """
// Where the water ends at the foot of the hills.
float lakeShore() { return 0.70 * uLandHorizon; }

// Above this there is only the sky.
float lakeTop() { return 1.45 * uLandHorizon + 0.03; }

// Long strands of mist that flow along the hills, only with motion.
vec3 lakeStrands(vec3 color, vec2 p, float depth, float flow, bool isMirror) {
    if (uLandMotion <= 0.0 || depth <= 0.0) return color;
    float wide = noise(vec2(p.x * 3.0 + p.y * 5.0 + flow * uLandDrift + 20.0 * flow, p.y * 16.0 - p.x * 1.5 + 20.0 * flow));
    float fine = isMirror ? 0.5 : noise(vec2(p.x * 7.0 + 2.0 * flow * uLandDrift, p.y * 34.0 + 2.0 * wide + 20.0 * flow));
    float amount = smoothstep(0.42, 0.80, 0.65 * wide + 0.35 * fine) * smoothstep(0.0, 0.06, depth);
    return mix(color, landAir(p.x), amount * min(1.5 * uLandMotion, 1.0) * (0.25 + 0.40 * uLandHaze));
}

// Two wooded hills, the left one farther away, with a gap for the sun. `blur` softens their edges.
vec3 lakeHills(vec2 p, vec3 color, float blur) {
    float shore = lakeShore();
    if (p.y > lakeTop()) return color;
    float soft = 0.004 * uLandSoft + blur;
    float grounds[2];
    float depths[2];
    int first = 0;
    for (int i = 0; i < 2; i++) {
        float n = float(i);
        float slope = smoothstep(-0.25, 0.55, (2.0 * n - 1.0) * p.x + 0.05 + 0.05 * n);
        float ground = shore + uLandHorizon * (0.06 + mix(0.52, 0.42, n) * slope) * (0.75 + 0.5 * landNoise1(p.x * 4.0 + 9.137 + 9.0 * n, 241.0 + n));
        float spruce = p.x * 42.0;
        float tree = (1.0 - 2.0 * abs(fract(spruce) - 0.5)) * (0.5 + hash(vec2(floor(spruce), 250.0)));
        grounds[i] = ground - p.y;
        depths[i] = grounds[i] + (0.010 + 0.010 * n) * tree * (1.0 - min(60.0 * blur, 1.0));
        // What the near one hides needs no color.
        if (depths[i] >= landPixel) first = i;
    }
    // The bright line where the low sun shines past an edge.
    float shine = exp(-2.6 * distance(p, vec2(0.0, uLandSun))) * smoothstep(0.1, 0.5, uProgress) * mix(0.55, 0.3, uLandSoft) * (1.0 - 0.6 * landDaylight());
    for (int i = first; i < 2; i++) {
        float cover = landCover(depths[i], soft);
        if (cover <= 0.0) continue;
        float side = 2.0 * float(i) - 1.0;
        vec3 c = landMist(landColor($HILL, 0.45 + 0.30 * float(i), p.x), p, grounds[i], 0.16, side);
        c = lakeStrands(c, p, grounds[i], side, blur > 0.0);
        c = mix(c, landSunColor(), shine * exp(-max(grounds[i], 0.0) * mix(70.0, 26.0, uLandSoft)));
        color = mix(color, c, cover);
    }
    return color;
}

// Slope of the rings where a fish came up. Two at a time, each spreads for 16 seconds and is gone before the next one.
float lakeRings(vec2 p, float shore) {
    float sum = 0.0;
    if (uLandMotion <= 0.0) return sum;
    for (int i = 0; i < 2; i++) {
        float n = float(i), t = uLandDrift * 110.0 / 289.0 + 0.5 * n;
        float k = mod(floor(t), 110.0), age = fract(t);
        vec2 at = vec2((hash(vec2(k, 270.0 + n)) - 0.5) * 0.8 * uLandSize[0], shore * mix(0.45, 0.88, hash(vec2(k, 272.0 + n))));
        float d = length((p - at) * vec2(1.0, 3.0)) - 0.32 * age;
        sum += sin(d * 170.0) * exp(-d * d * 1100.0) * (1.0 - age) * (1.0 - age) * smoothstep(0.0, 0.05, age);
    }
    return sum * uLandMotion;
}

// The swan glides along the far shore in three minutes.
vec2 lakeSwanPlace(float shore) {
    return vec2(mix(-0.5, 0.5, landBeat(10.0)) * (uLandSize[0] + 0.5) + 0.13, 0.83 * shore);
}

// Depth inside a swan that swims to the right. `q` counts in halves of its body, from the water line.
float lakeSwan(vec2 q) {
    if (abs(q.x) > 1.3 || q.y > 1.9) return -1.0;
    float body = (1.0 - length(vec2(q.x, q.y - 0.18 - 0.16 * (1.0 - smoothstep(-1.0, 0.2, q.x))) / vec2(1.0, 0.42))) * 0.4;
    float neck = min(0.115 - abs(q.x - 0.80 - 0.17 * sin((q.y - 0.35) * 4.2)), min(q.y - 0.1, 1.50 - q.y));
    float head = (1.0 - length((q - vec2(0.80, 1.52)) / vec2(0.30, 0.15))) * 0.15;
    return min(max(body, max(neck, head)), q.y);
}

// Bright in front of the dark mirror of the hills, dark on the shining water of the hazy style.
vec3 lakePlumage(float x) {
    return mix(mix(landAir(x) * 0.9, landSunColor(), 0.7 * landDaylight()), landColor($SWAN, 1.0, x), uLandSoft);
}

vec3 lakeWater(vec2 p, float shore) {
    float down = max(shore - p.y, 0.0);
    float t = min(down / shore, 1.0);

    // A gentle swell, and ripples where a breath of wind touches the water. Both get closer and flatter towards the shore.
    float row = 12.0 * log(t + 0.06);
    float column = p.x / (t + 0.25);
    vec3 swell = landNoiseSlope(vec2(column * 1.6 + 0.3 * row + 40.0, row * 0.9 + 80.0 - uLandDrift));
    vec3 ripple = landNoiseSlope(vec2(column * 5.0 - 0.5 * row + 90.0 + 2.0 * swell.x, row * 2.8 + 160.0 - 2.0 * uLandDrift));
    float wind = 0.25 + 0.75 * smoothstep(0.35, 0.8, noise(vec2(p.x * 1.4 + uLandDrift, 0.45 * row + 20.0)));
    vec2 seen = smoothstep(0.7, 2.2, (t + 0.06) * shore / (12.0 * landPixel) / vec2(0.9, 2.8));
    vec2 slope = 0.4 * seen.x * swell.yz + 0.6 * wind * seen.y * ripple.yz;
    float ring = lakeRings(p, shore);
    slope.y += 2.6 * ring;

    // The same picture upside down, bent by the waves. Towards the viewer it gets softer.
    vec2 q = vec2(p.x + 0.04 * t * slope.x, shore + abs(down + (0.008 + 0.075 * t) * slope.y));
    vec3 mirror = lakeHills(q, landSkyAndSun(q), 0.002 + 0.012 * t * wind);
    vec2 s = vec2(p.x + 0.05 * slope.x * t, p.y + 0.03 * slope.y) - lakeSwanPlace(shore);
    mirror = mix(mirror, lakePlumage(p.x), 0.6 * landCover(lakeSwan(vec2(s.x, -s.y) / 0.036) * 0.036, 0.004));

    // The more a wave leans to the eye, the more of the dark water shows (Fresnel).
    vec3 deep = landColor($WATER, 0.7, p.x);
    vec3 water = mix(mirror, deep, clamp(0.08 + 0.30 * t + 0.12 * slope.y, 0.0, 1.0) * mix(1.0, 0.6, uLandSoft));

    // Where the wind touches the water below the sun, single waves lean just so that they mirror it.
    float height = uLandSun - shore;
    float risen = smoothstep(0.2, 1.4, height / uSunDisc[2] - 0.6);
    float aside = (p.x - 0.05 * slope.x) / (discRadius() * mix(0.45, 1.3, t));
    float glint = smoothstep(0.15, 0.75, slope.y - 0.35 * aside * aside);
    water = mix(water, landSunColor(), glint * risen * uSunLight * mix(0.7, 0.5, uLandSoft));

    // Two lines behind the swan, and the crests of the rings.
    s = p - lakeSwanPlace(shore);
    float line = (abs(s.y) * 3.2 + 0.24 * s.x) * 75.0 / (1.0 - 3.0 * min(s.x, 0.0));
    float wake = exp(-line * line) * (1.0 - smoothstep(-0.05, 0.0, s.x)) * exp(s.x * 5.0);
    // Gone before the swan starts anew on the other side.
    wake *= 1.0 - smoothstep(0.94, 1.0, landBeat(10.0));
    return mix(water, landAir(p.x), max(0.55 * wake, 0.35 * ring));
}

// Depth inside the reeds that stand in front on both sides. Gusts bend those alike that stand close together.
float lakeReeds(vec2 p) {
    float best = -1.0;
    float bent = p.y / uLandHorizon;
    // The middle stays free, and the gusts bend no reed further than this.
    if (bent > 1.2 * smoothstep(0.16, 0.5, abs(p.x + 0.03) + 0.17 + 0.2 * uLandMotion)) return best;
    if (uLandMotion > 0.0) {
        float gust = landNoise1(p.x * 1.7 - 2.0 * uLandDrift, 263.0) - 0.5 + 0.4 * (landNoise1(p.x * 5.0 - 5.0 * uLandDrift, 265.0) - 0.5);
        p.x -= 0.16 * uLandMotion * bent * bent * gust;
    }
    float cell = floor(p.x * 34.0);
    for (int i = -3; i <= 3; i++) {
        float id = cell + float(i);
        float tall = smoothstep(0.16, 0.5, abs((id + 0.5) / 34.0 + 0.03)) * uLandHorizon * (0.45 + 0.75 * hash(vec2(id, 261.0)));
        if (tall < p.y || tall < 0.15 * uLandHorizon) continue;
        float lean = (hash(vec2(id, 262.0)) - 0.5) * 0.15 * min(3.0 * tall, 1.0);
        float y = p.y / tall;
        float x = abs(p.x - (id + hash(vec2(id, 260.0))) / 34.0 - lean * y * y);
        if (x > 0.02) continue;
        float stalk = 0.0032 * (1.2 - y);
        float head = 0.0075 * smoothstep(0.74, 0.77, y) * (1.0 - smoothstep(0.94, 0.98, y)) * step(0.55, hash(vec2(id, 264.0)));
        best = max(best, min(max(stalk, head) - x, tall - p.y));
    }
    return best;
}

vec3 land(vec2 p, vec3 color) {
    float shore = lakeShore();
    if (p.y > lakeTop()) return color;
    float isWater = landCover(shore - p.y, 0.0);
    if (isWater < 1.0) color = lakeHills(p, color, 0.0);
    if (isWater > 0.0) color = mix(color, lakeWater(p, shore), isWater);
    float seam = exp(-abs(p.y - shore) * mix(220.0, 45.0, uLandSoft));
    color = mix(color, landAir(p.x), seam * mix(0.35, 0.65, uLandSoft) * (0.4 + uLandHaze));

    float swan = landCover(lakeSwan((p - lakeSwanPlace(shore)) / 0.036) * 0.036, 0.0);
    if (swan > 0.0) color = mix(color, lakePlumage(p.x), 0.95 * swan);
    float reeds = landCover(lakeReeds(p), 0.0);
    if (reeds > 0.0) color = mix(color, landColor($REED, 1.0, p.x), reeds * mix(1.0, 0.7, uLandSoft));
    return color;
}
"""

    override fun painter(light: LandscapeLight): LandscapePainter = Painter(light)

    /** The functions of the shader without motion, under the same names: no rings, no strands of mist, no gusts. */
    private class Painter(private val light: LandscapeLight) : LandscapePainter {
        private val hillTone = light.tone(HILL)
        private val waterTone = light.tone(WATER)
        private val reedTone = light.tone(REED)
        private val swanTone = light.tone(SWAN)

        /** Everything that lies on the picture, with how near it is. */
        private val parts = listOf(hillTone to 0.45f, hillTone to 0.75f, waterTone to 0.7f, reedTone to 1f, swanTone to 1f)

        private val horizon = light.horizon
        private val soft = light.soft
        private val shore = 0.70f * horizon

        override val foot = shore
        override val top = 1.45f * horizon + 0.03f

        private val hill = FloatArray(3)
        private val mirror = FloatArray(3)
        private val deep = FloatArray(3)
        private val air = FloatArray(3)
        private val swanColor = FloatArray(3)
        private val reedColor = FloatArray(3)
        private val blend = FloatArray(3)
        private val swell = FloatArray(3)
        private val ripple = FloatArray(3)
        private val grounds = FloatArray(2)
        private val depths = FloatArray(2)
        private val waterLayer = LandscapeLayer()

        // What the light on the edges and the glints have in common for the whole picture.
        private val shine = smoothstep(0.1f, 0.5f, light.progress) * mix(0.55f, 0.3f, soft) * (1f - 0.6f * light.daylight)
        private val shineFade = mix(70f, 26f, soft)
        private val glintLight = smoothstep(0.2f, 1.4f, (light.sunHeight - shore) / light.sunRadius - 0.6f) *
            light.sunLight * mix(0.7f, 0.5f, soft)
        private val seamFade = mix(220f, 45f, soft)
        private val seamLight = mix(0.35f, 0.65f, soft) * (0.4f + light.haze)

        private val swanX = mix(-0.5f, 0.5f, 10f * LandscapeLight.STILL_DRIFT / 289f % 1f) * (light.width + 0.5f) + 0.13f
        private val swanY = 0.83f * shore

        override fun paint(x: Float, y: Float, onto: LandscapeLayer) {
            if (y > top) return
            val isWater = light.cover(shore - y, 0f)
            if (isWater < 1f) hills(x, y, 0f, onto)
            if (isWater > 0f) {
                water(x, y)
                onto.cover(waterLayer.color, isWater)
            }
            val seam = exp(-abs(y - shore) * seamFade) * seamLight
            if (seam > 1e-3f) {
                light.air(x, air)
                onto.cover(air, seam)
            }

            val swan = light.cover(swan((x - swanX) / SWAN_SIZE, (y - swanY) / SWAN_SIZE) * SWAN_SIZE, 0f)
            if (swan > 0f) {
                plumage(x)
                onto.cover(swanColor, 0.95f * swan)
            }
            val reeds = light.cover(reeds(x, y), 0f)
            if (reeds > 0f) {
                light.landColor(reedTone, 1f, x, reedColor)
                onto.cover(reedColor, reeds * mix(1f, 0.7f, soft))
            }
        }

        private fun hills(x: Float, y: Float, blur: Float, onto: LandscapeLayer) {
            if (y > top) return
            val softness = 0.004f * soft + blur
            var first = 0
            val spruce = x * 42f
            val cell = floor(spruce)
            val tree = (1f - 2f * abs(spruce - cell - 0.5f)) * (0.5f + hash(cell, 250f)) * (1f - min(60f * blur, 1f))
            for (i in 0..1) {
                val slope = smoothstep(-0.25f, 0.55f, (2f * i - 1f) * x + 0.05f + 0.05f * i)
                val ground = shore + horizon * (0.06f + mix(0.52f, 0.42f, i.toFloat()) * slope) *
                    (0.75f + 0.5f * LandscapeLight.noise1(x * 4f + 9.137f + 9f * i, 241f + i))
                grounds[i] = ground - y
                depths[i] = grounds[i] + (0.010f + 0.010f * i) * tree
                if (depths[i] >= light.pixel) first = i
            }
            val shineHere = shine * exp(-2.6f * hypot(x, y - light.sunHeight))
            for (i in first..1) {
                val cover = light.cover(depths[i], softness)
                if (cover <= 0f) continue
                light.landColor(hillTone, 0.45f + 0.30f * i, x, hill)
                light.mist(hill, x, y, grounds[i], 0.16f, 2f * i - 1f)
                val edge = shineHere * exp(-max(grounds[i], 0f) * shineFade)
                for (channel in 0..2) hill[channel] = mix(hill[channel], light.sunColor[channel], edge)
                onto.cover(hill, cover)
            }
        }

        /** Depth inside the swan, see `lakeSwan`. */
        private fun swan(x: Float, y: Float): Float {
            if (abs(x) > 1.3f || y > 1.9f || y < -0.2f) return -1f
            val body = (1f - hypot(x, (y - 0.18f - 0.16f * (1f - smoothstep(-1f, 0.2f, x))) / 0.42f)) * 0.4f
            val neck = min(0.115f - abs(x - 0.80f - 0.17f * sin((y - 0.35f) * 4.2f)), min(y - 0.1f, 1.50f - y))
            val head = (1f - hypot((x - 0.80f) / 0.30f, (y - 1.52f) / 0.15f)) * 0.15f
            return min(max(body, max(neck, head)), y)
        }

        /** Its color into [swanColor]. */
        private fun plumage(x: Float) {
            light.air(x, air)
            light.landColor(swanTone, 1f, x, swanColor)
            for (channel in 0..2) {
                val bright = mix(air[channel] * 0.9f, light.sunColor[channel], 0.7f * light.daylight)
                swanColor[channel] = mix(bright, swanColor[channel], soft)
            }
        }

        /** The color of the water into [waterLayer]. */
        private fun water(x: Float, y: Float) {
            val down = max(shore - y, 0f)
            val t = min(down / shore, 1f)

            val drift = LandscapeLight.STILL_DRIFT
            val row = 12f * ln(t + 0.06f)
            val column = x / (t + 0.25f)
            LandscapeLight.noiseSlope(column * 1.6f + 0.3f * row + 40f, row * 0.9f + 80f - drift, swell)
            LandscapeLight.noiseSlope(column * 5f - 0.5f * row + 90f + 2f * swell[0], row * 2.8f + 160f - 2f * drift, ripple)
            val wind = 0.25f + 0.75f * smoothstep(0.35f, 0.8f, noise(x * 1.4f + drift, 0.45f * row + 20f))
            val size = (t + 0.06f) * shore / (12f * light.pixel)
            val seenSwell = 0.4f * smoothstep(0.7f, 2.2f, size / 0.9f)
            val seenRipple = 0.6f * wind * smoothstep(0.7f, 2.2f, size / 2.8f)
            val slopeX = seenSwell * swell[1] + seenRipple * ripple[1]
            val slopeY = seenSwell * swell[2] + seenRipple * ripple[2]

            val mirrorX = x + 0.04f * t * slopeX
            val mirrorY = shore + abs(down + (0.008f + 0.075f * t) * slopeY)
            light.skyAndSun(mirrorX, mirrorY, mirror)
            waterLayer.start(mirror)
            hills(mirrorX, mirrorY, 0.002f + 0.012f * t * wind, waterLayer)

            val swanAside = (x + 0.05f * slopeX * t - swanX) / SWAN_SIZE
            val swanBelow = (swanY - y - 0.03f * slopeY) / SWAN_SIZE
            val swan = light.cover(swan(swanAside, swanBelow) * SWAN_SIZE, 0.004f)
            if (swan > 0f) {
                plumage(x)
                waterLayer.cover(swanColor, 0.6f * swan)
            }

            light.landColor(waterTone, 0.7f, x, deep)
            waterLayer.cover(deep, (0.08f + 0.30f * t + 0.12f * slopeY).coerceIn(0f, 1f) * mix(1f, 0.6f, soft))

            val aside = (x - 0.05f * slopeX) / (light.sunRadius * mix(0.45f, 1.3f, t))
            waterLayer.cover(light.sunColor, smoothstep(0.15f, 0.75f, slopeY - 0.35f * aside * aside) * glintLight)

            val behind = x - swanX
            if (behind >= 0f) return
            val line = (abs(y - swanY) * 3.2f + 0.24f * behind) * 75f / (1f - 3f * behind)
            val wake = exp(-line * line) * (1f - smoothstep(-0.05f, 0f, behind)) * exp(behind * 5f)
            light.air(x, air)
            waterLayer.cover(air, 0.55f * wake)
        }

        /** Depth inside the reeds, see `lakeReeds`. */
        private fun reeds(x: Float, y: Float): Float {
            var best = -1f
            if (y / horizon > 1.2f * smoothstep(0.16f, 0.5f, abs(x + 0.03f) + 0.17f)) return best
            val cell = floor(x * 34f)
            for (i in -3..3) {
                val id = cell + i
                val tall = smoothstep(0.16f, 0.5f, abs((id + 0.5f) / 34f + 0.03f)) * horizon * (0.45f + 0.75f * hash(id, 261f))
                if (tall < y || tall < 0.15f * horizon) continue
                val lean = (hash(id, 262f) - 0.5f) * 0.15f * min(3f * tall, 1f)
                val along = y / tall
                val aside = abs(x - (id + hash(id, 260f)) / 34f - lean * along * along)
                if (aside > 0.02f) continue
                val stalk = 0.0032f * (1.2f - along)
                val head = if (hash(id, 264f) < 0.55f) 0f else
                    0.0075f * smoothstep(0.74f, 0.77f, along) * (1f - smoothstep(0.94f, 0.98f, along))
                best = max(best, min(max(stalk, head) - aside, tall - y))
            }
            return best
        }

        override fun extremes(from: Float, to: Float, found: (FloatArray) -> Unit) {
            // Everything lies between the hills or reeds without mist on one side, and the air, the sky and the sun on the
            // other. The sun only shows in its mirror picture, in glints, and at the edges close to it.
            val sunward = shine * exp(-2.6f * abs(light.sunHeight.coerceIn(from, max(to, from)) - light.sunHeight))
            val isWater = from < shore
            val lowest = shore + max(shore - to, 0f)
            val highest = 2f * shore - from
            for (side in 0 until EXTREME_SIDES) {
                // A little over the edge, as a wave there mirrors what is beside the screen.
                val x = 0.65f * light.width * side / (EXTREME_SIDES - 1)
                val lights = buildList {
                    light.air(x, air)
                    add(air.copyOf())
                    add(FloatArray(3) { mix(air[it], light.sunColor[it], sunward) })
                    if (isWater) {
                        // A wave shifts the mirror picture by up to WAVE.
                        for (y in floatArrayOf(lowest - WAVE, light.sunHeight.coerceIn(lowest - WAVE, highest + WAVE), highest + WAVE)) {
                            light.skyAndSun(x, max(y, shore), mirror)
                            add(mirror.copyOf())
                            if (glintLight > 0f) add(FloatArray(3) { mix(mirror[it], light.sunColor[it], glintLight) })
                        }
                    }
                }
                for ((tone, near) in parts) {
                    light.landColor(tone, near, x, hill)
                    for (other in lights) light.blends(hill, other, 1f, blend, found)
                }
                lights.forEach(found)
                plumage(x)
                found(swanColor)
            }
        }
    }

    private const val SWAN_SIZE = 0.036f

    /** How far the waves move the mirror picture up or down at most, with the rings. */
    private const val WAVE = 0.2f
    private const val EXTREME_SIDES = 3
}
