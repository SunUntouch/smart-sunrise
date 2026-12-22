package de.sununtouch.smartsunrise.domain.landscape

import de.sununtouch.smartsunrise.domain.ShaderMath.hash
import de.sununtouch.smartsunrise.domain.ShaderMath.mix
import de.sununtouch.smartsunrise.domain.ShaderMath.noise
import de.sununtouch.smartsunrise.domain.ShaderMath.smoothstep
import de.sununtouch.smartsunrise.domain.landscape.LandscapeLight.Companion.noise1
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * High mountains, smart-sunrise#126: two ranges of broken rock with snow, behind dark foothills with spruces. The first
 * light reaches the tops in the color of the dawn and comes down into the valleys with the sunrise. With motion clouds
 * drift between the ranges, and the wind blows snow off the left summit.
 *
 * The rock takes a lot of noise, so the layers are drawn from the nearest one back, which leaves out all that is covered,
 * and a mountain that can neither be the edge of its range nor lie in front is left out by its plain outline.
 *
 * Places here (`q`) count in units that grow with the height of the landscape, where the highest summit is 1.04 high.
 */
internal object HighMountainsLandscape : LandscapeScenery {

    // The colors by day. They stand before the shader, which reads them.
    private val FOOTHILL = LandTone(0.40f, 0.62f, 0.40f)
    private val ROCK = LandTone(0.58f, 0.57f, 0.62f)
    private val SNOW = LandTone(0.72f, 0.76f, 0.88f)

    override val glsl = """
// Noise from -0.5 to 0.5 with straight lines between its points, for broken edges.
float highMountainsCrags(float x, float seed) {
    float i = floor(x);
    return mix(hash(vec2(i, seed)), hash(vec2(i + 1.0, seed)), x - i) - 0.5;
}

// The mountain of a range that lies in front at a place.
struct HighMountainsRock {
    float edge;    // the height of the whole range against the sky
    float owner;   // decides which mountain lies in front
    vec2 summit;
    float seed;
};

void highMountainsAdd(vec2 q, vec2 summit, float slope, float seed, inout HighMountainsRock best) {
    // On a screen that is wider than high every mountain has others beside it, with rock of their own.
    float turn = floor((q.x - summit.x) / 1.6 + 0.5);
    summit.x += 1.6 * turn;
    seed += 7.0 * turn;
    float away = abs(q.x - summit.x);
    float height = summit.y - away * slope;
    // The noise below adds 0.11 to the height and 0.20 to the owner at most.
    if (height + 0.29 < q.y || (height + 0.11 < best.edge && height + 0.20 < best.owner)) return;
    height += (highMountainsCrags(q.x * 13.0, seed) * 0.17 + highMountainsCrags(q.x * 41.0, seed + 1.0) * 0.05) * smoothstep(0.0, 0.10, away);
    // Not simply the higher one: that would part two mountains by a vertical line.
    float owner = height + highMountainsCrags(q.y * 10.0, seed + 4.0) * 0.16 + highMountainsCrags(q.y * 29.0, seed + 5.0) * 0.02;
    best.edge = max(best.edge, height);
    if (owner > best.owner) {
        best.owner = owner;
        best.summit = summit;
        best.seed = seed;
    }
}

// The two ranges, 0 is the one behind. The highest mountains come first, as they leave out the most of the others.
HighMountainsRock highMountainsRange(vec2 q, float n) {
    HighMountainsRock best = HighMountainsRock(-1.0, -1.0, vec2(0.0), 0.0);
    if (n < 0.5) {
        highMountainsAdd(q, vec2(-0.34, 0.94), 1.05, 101.0, best);
        highMountainsAdd(q, vec2(0.27, 0.86), 1.00, 121.0, best);
        highMountainsAdd(q, vec2(-0.02, 0.68), 0.90, 111.0, best);
    } else {
        highMountainsAdd(q, vec2(0.44, 1.04), 1.45, 151.0, best);
        highMountainsAdd(q, vec2(-0.47, 0.84), 1.25, 131.0, best);
        highMountainsAdd(q, vec2(-0.17, 0.50), 0.95, 141.0, best);
    }
    return best;
}

// How much of the first light the rock takes on, from 0 to 1.
float highMountainsLit(vec2 q, float n, HighMountainsRock rock) {
    // The light comes down from the tops into the valleys.
    float line = mix(0.98, -0.25, smoothstep(0.05, 0.88, uProgress));
    float reached = smoothstep(line - 0.02, line + 0.22, q.y) * smoothstep(0.05, 0.45, uProgress);
    if (reached <= 0.0) return 0.0;

    // The ridge line comes down from the summit in a zigzag, with smaller spurs. The side towards the sun is lit.
    float across = (q.x - rock.summit.x) * (rock.summit.x < 0.0 ? 1.0 : -1.0);
    float fall = max(rock.summit.y - q.y, 0.0);
    float facing = across - highMountainsCrags(fall * 7.0, rock.seed + 2.0) * 0.30 * min(fall * 6.0, 1.0)
        - highMountainsCrags(fall * 26.0, rock.seed + 3.0) * 0.07 * min(fall * 9.0, 1.0);
    float side = 0.24;
    if (facing > -0.004) {
        // A second ridge parts the lit side into a brighter and a duller face.
        float spur = across - 0.52 * fall - highMountainsCrags(fall * 8.0, 170.0 + n) * 0.17 - highMountainsCrags(fall * 23.0, 172.0 + n) * 0.05;
        float face = mix(0.95, 0.66, smoothstep(-0.003, 0.004 + 0.03 * uLandSoft, spur));
        side = mix(side, face, smoothstep(-0.004, 0.006 + 0.03 * uLandSoft, facing));
    }

    // Streaks of bare rock run down both sides of the ridge, through the snow and below it.
    float streak = noise(vec2((across + (facing > 0.0 ? -0.55 : 0.55) * fall) * 30.0 + 40.0, fall * 7.0) + 30.0 * n);
    float snowLine = 0.40 + 0.10 * n + (streak - 0.5) * 0.30;
    float snow = smoothstep(snowLine - 0.01, snowLine + 0.02, q.y) * (1.0 - smoothstep(0.68, 0.73, streak));
    return reached * mix(0.30, 1.0, snow) * side * mix(1.0, 0.8, uLandSoft);
}

// How much of a pixel the clouds in front of a range cover, only with motion.
float highMountainsClouds(vec2 q, float n) {
    float level = q.y - 0.60 + 0.20 * n;
    float room = 0.10 - 7.0 * level * level;
    if (uLandMotion <= 0.0 || room < -0.62) return 0.0;
    float to = 1.0 - 2.0 * n;
    float wide = noise(vec2(q.x * 4.4 + to * uLandDrift + 60.0 * n, q.y * 9.0));
    if (0.68 * wide + room < 0.06) return 0.0;
    float fine = noise(vec2(q.x * 11.0 + 3.0 * to * uLandDrift, q.y * 23.0 + 2.0 * wide));
    return smoothstep(0.38, 0.62, 0.68 * wide + 0.32 * fine + room) * min(1.6 * uLandMotion, 1.0) * smoothstep(0.0, 0.75, uProgress) * (0.60 + 0.30 * uLandHaze);
}

// The same for the snow that the wind blows off the left summit.
float highMountainsPlume(vec2 q) {
    vec2 at = q - vec2(-0.34, 0.94);
    float along = at.x / 0.34;
    if (uLandMotion <= 0.0 || along < -0.03 || along > 1.0 || abs(at.y) > 0.11) return 0.0;
    float middle = 0.030 * along + 0.018 * (landNoise1(at.x * 9.0 - 4.0 * uLandDrift, 180.0) - 0.5) * smoothstep(0.0, 0.3, along);
    float body = 1.0 - smoothstep(0.0, 1.0, abs(at.y - middle) / (0.008 + 0.060 * max(along, 0.0)));
    if (body <= 0.0) return 0.0;
    float puffs = 0.35 + 0.9 * noise(vec2(at.x * 16.0 - 7.0 * uLandDrift, at.y * 34.0 + 50.0));
    // Stronger and weaker gusts.
    float gust = 0.65 + 0.45 * landNoise1(uLandDrift, 181.0);
    float plume = body * puffs * smoothstep(-0.03, 0.09, along) * (1.0 - smoothstep(0.1, 1.0, along)) * gust;
    return clamp(plume * 1.4, 0.0, 0.8) * smoothstep(0.05, 0.40, uProgress) * min(2.0 * uLandMotion, 1.0);
}

// Lays a color behind all that is shown already; `open` is what still shows of the picture behind.
void highMountainsBehind(vec3 color, float cover, inout vec3 shown, inout float open) {
    shown += color * cover * open;
    open *= 1.0 - cover;
}

vec3 land(vec2 p, vec3 color) {
    float unit = uLandHorizon / 0.62;
    if (p.y > 1.04 * unit + 0.004 * uLandSoft + landPixel) return color;
    vec2 q = p / vec2(min(sqrt(unit), 1.0), unit);
    vec3 shown = vec3(0.0);
    float open = 1.0;

    // Dark foothills with spruces hold the picture at the bottom.
    for (int i = 1; i >= 0 && open > 0.001; i--) {
        float n = float(i);
        float ground = 0.322 - 0.161 * n + (n * 2.0 - 1.0) * 0.11 * sin(2.0 * q.x);
        if (p.y > (ground + 0.115) * unit + landPixel) continue;
        ground += (landNoise1(q.x * 4.0 + 7.0 * n, 80.0 + n) - 0.5) * 0.12;
        float depth = (ground - q.y) * unit;
        float edge = depth;
        if (edge < landPixel) {
            float spruce = q.x * (30.0 - 8.0 * n) + 5.0 * n;
            edge += unit * (1.0 - 2.0 * abs(fract(spruce) - 0.5)) * (0.02 + 0.035 * hash(vec2(floor(spruce), 90.0))) * mix(1.0, 0.7, uLandSoft);
        }
        float cover = landCover(edge, 0.0);
        if (cover > 0.0) highMountainsBehind(landMist(landColor($FOOTHILL, 0.80 + 0.20 * n, p.x), p, depth, 0.30 * unit, -1.0), cover, shown, open);
    }
    if (open <= 0.001) return shown + color * open;

    // Early on the tops glow in the first color, never brighter than the sun; later they take on its color.
    vec3 sun = landSunColor(), air = landAir(p.x);
    vec3 alpine = mix(uStartColor * min(max(max(sun.r, sun.g), sun.b), 0.75), sun, smoothstep(0.25, 0.8, uProgress));
    alpine = mix(alpine, air, 0.20 * uLandHaze + 0.15 * uLandSoft);
    alpine = mix(alpine, $SNOW, 0.16 * landDaylight());
    vec3 cloud = mix(air, sun, 0.32 * smoothstep(0.2, 1.0, uProgress));

    for (int i = 1; i >= 0 && open > 0.001; i--) {
        float n = float(i);
        highMountainsBehind(cloud, highMountainsClouds(q, n), shown, open);
        if (i == 0) highMountainsBehind(mix(air, alpine, 0.6), highMountainsPlume(q), shown, open);
        HighMountainsRock rock = highMountainsRange(q, n);
        float depth = (rock.edge - q.y) * unit;
        float cover = landCover(depth, 0.004 * uLandSoft);
        if (cover <= 0.0) continue;
        vec3 face = mix(landColor($ROCK, 0.18 + 0.44 * n, p.x), alpine, highMountainsLit(q, n, rock));
        highMountainsBehind(landMist(face, p, depth, 0.75 * unit, 1.0), cover, shown, open);
    }
    return shown + color * open;
}
"""

    override fun painter(light: LandscapeLight): LandscapePainter = Painter(light)

    /**
     * One mountain at the place [x], in units.
     *
     * @property slope How much it falls per unit to both sides, before the noise breaks its edge.
     */
    private class Mountain(val x: Float, val summit: Float, val slope: Float, val seed: Float)

    /** The mountains of the range behind and of the one in front, the highest ones first. */
    private val RANGES = listOf(
        listOf(Mountain(-0.34f, 0.94f, 1.05f, 101f), Mountain(0.27f, 0.86f, 1.00f, 121f), Mountain(-0.02f, 0.68f, 0.90f, 111f)),
        listOf(Mountain(0.44f, 1.04f, 1.45f, 151f), Mountain(-0.47f, 0.84f, 1.25f, 131f), Mountain(-0.17f, 0.50f, 0.95f, 141f)),
    )

    /** `land` without motion, under the same names. */
    private class Painter(private val light: LandscapeLight) : LandscapePainter {
        private val foothillTone = light.tone(FOOTHILL)
        private val rockTone = light.tone(ROCK)
        private val snowTone = light.tone(SNOW)
        private val soft = light.soft
        private val unit = light.horizon / 0.62f
        private val unitAcross = min(sqrt(unit), 1f)

        override val foot = max(FOOTHILLS_FOOT * unit - light.pixel, 0f)
        override val top = SUMMIT * unit + 0.004f * soft + light.pixel

        /** The height down to which the light has come, and how strong it is there. */
        private val lightLine = mix(0.98f, -0.25f, smoothstep(0.05f, 0.88f, light.progress))
        private val lightStrength = smoothstep(0.05f, 0.45f, light.progress) * mix(1f, 0.8f, soft)

        /** The light on the tops before the air and the day change it. */
        private val dawn = smoothstep(0.25f, 0.8f, light.progress).let { late ->
            val brightest = min(light.sunColor.max(), 0.75f)
            FloatArray(3) { mix(light.startColor[it] * brightest, light.sunColor[it], late) }
        }

        private val layer = FloatArray(3)
        private val shown = FloatArray(3)
        private var open = 1f
        private val air = FloatArray(3)
        private val alpine = FloatArray(3)
        private val blend = FloatArray(3)

        // The mountain that lies in front at the last place, as `HighMountainsRock`.
        private var edge = 0f
        private var owner = 0f
        private var summitX = 0f
        private var summitY = 0f
        private var seed = 0f

        override fun paint(x: Float, y: Float, onto: LandscapeLayer) {
            if (y > top) return
            val qx = x / unitAcross
            val qy = y / unit
            shown.fill(0f)
            open = 1f
            for (n in 1 downTo 0) if (open > 0.001f) foothill(n, x, y, qx, qy)
            if (open > 0.001f) {
                alpineAt(x)
                for (n in 1 downTo 0) if (open > 0.001f) range(n, x, y, qx, qy)
            }
            if (open >= 1f) return
            for (channel in 0..2) shown[channel] /= 1f - open
            onto.cover(shown, 1f - open)
        }

        /** Lays [layer] behind all that is shown already, as `highMountainsBehind`. */
        private fun behind(cover: Float) {
            for (channel in 0..2) shown[channel] += layer[channel] * cover * open
            open *= 1f - cover
        }

        private fun foothill(n: Int, x: Float, y: Float, qx: Float, qy: Float) {
            var ground = 0.322f - 0.161f * n + (n * 2f - 1f) * 0.11f * sin(2f * qx)
            if (y > (ground + 0.115f) * unit + light.pixel) return
            ground += (noise1(qx * 4f + 7f * n, 80f + n) - 0.5f) * 0.12f
            val depth = (ground - qy) * unit
            var edge = depth
            if (edge < light.pixel) {
                val spruce = qx * (30f - 8f * n) + 5f * n
                val tree = floor(spruce)
                edge += unit * (1f - 2f * abs(spruce - tree - 0.5f)) * (0.02f + 0.035f * hash(tree, 90f)) * mix(1f, 0.7f, soft)
            }
            val cover = light.cover(edge, 0f)
            if (cover <= 0f) return
            light.landColor(foothillTone, 0.80f + 0.20f * n, x, layer)
            light.mist(layer, x, y, depth, 0.30f * unit, -1f)
            behind(cover)
        }

        private fun range(n: Int, x: Float, y: Float, qx: Float, qy: Float) {
            edge = -1f
            owner = -1f
            for (mountain in RANGES[n]) add(mountain, qx, qy)
            val depth = (edge - qy) * unit
            val cover = light.cover(depth, 0.004f * soft)
            if (cover <= 0f) return
            light.landColor(rockTone, 0.18f + 0.44f * n, x, layer)
            val lit = litAt(n, qx, qy)
            for (channel in 0..2) layer[channel] = mix(layer[channel], alpine[channel], lit)
            light.mist(layer, x, y, depth, 0.75f * unit, 1f)
            behind(cover)
        }

        /** As `highMountainsAdd`. */
        private fun add(mountain: Mountain, qx: Float, qy: Float) {
            val turn = floor((qx - mountain.x) / 1.6f + 0.5f)
            val at = mountain.x + 1.6f * turn
            val seed = mountain.seed + 7f * turn
            val away = abs(qx - at)
            var height = mountain.summit - away * mountain.slope
            if (height + 0.29f < qy || height + 0.11f < edge && height + 0.20f < owner) return
            height += (crags(qx * 13f, seed) * 0.17f + crags(qx * 41f, seed + 1f) * 0.05f) * smoothstep(0f, 0.10f, away)
            val owns = height + crags(qy * 10f, seed + 4f) * 0.16f + crags(qy * 29f, seed + 5f) * 0.02f
            edge = max(edge, height)
            if (owns <= owner) return
            owner = owns
            summitX = at
            summitY = mountain.summit
            this.seed = seed
        }

        /** As `highMountainsLit`. */
        private fun litAt(n: Int, qx: Float, qy: Float): Float {
            val reached = smoothstep(lightLine - 0.02f, lightLine + 0.22f, qy) * lightStrength
            if (reached <= 0f) return 0f

            val across = (qx - summitX) * if (summitX < 0f) 1f else -1f
            val fall = max(summitY - qy, 0f)
            val facing = across - crags(fall * 7f, seed + 2f) * 0.30f * min(fall * 6f, 1f) -
                crags(fall * 26f, seed + 3f) * 0.07f * min(fall * 9f, 1f)
            var side = 0.24f
            if (facing > -0.004f) {
                val spur = across - 0.52f * fall - crags(fall * 8f, 170f + n) * 0.17f - crags(fall * 23f, 172f + n) * 0.05f
                val face = mix(BRIGHTEST, 0.66f, smoothstep(-0.003f, 0.004f + 0.03f * soft, spur))
                side = mix(side, face, smoothstep(-0.004f, 0.006f + 0.03f * soft, facing))
            }

            val lean = if (facing > 0f) -0.55f else 0.55f
            val streak = noise((across + lean * fall) * 30f + 40f + 30f * n, fall * 7f + 30f * n)
            val snowLine = 0.40f + 0.10f * n + (streak - 0.5f) * 0.30f
            val snow = smoothstep(snowLine - 0.01f, snowLine + 0.02f, qy) * (1f - smoothstep(0.68f, 0.73f, streak))
            return reached * mix(0.30f, 1f, snow) * side
        }

        /** The color of the light on the rock into [alpine], and of the air into [air]. */
        private fun alpineAt(x: Float) {
            light.air(x, air)
            for (channel in 0..2) {
                val hazy = mix(dawn[channel], air[channel], 0.20f * light.haze + 0.15f * soft)
                alpine[channel] = mix(hazy, snowTone[channel], 0.16f * light.daylight)
            }
        }

        override fun extremes(from: Float, to: Float, found: (FloatArray) -> Unit) {
            val lit = smoothstep(lightLine - 0.02f, lightLine + 0.22f, to / unit) * lightStrength * BRIGHTEST
            for (step in 0 until EXTREME_SIDES) {
                val x = light.width / 2 * step / (EXTREME_SIDES - 1)
                alpineAt(x)
                if (from < FOOTHILLS_TOP * unit + light.pixel) {
                    for (near in floatArrayOf(0.80f, 1f)) foundInMist(foothillTone, near, 0f, x, found)
                }
                if (to < foot) continue
                for (near in floatArrayOf(0.18f, 0.62f)) {
                    for (share in 0..2) foundInMist(rockTone, near, lit * share / 2, x, found)
                }
                // The clouds, and the snow in the wind.
                val sunny = 0.32f * smoothstep(0.2f, 1f, light.progress)
                for (channel in 0..2) blend[channel] = mix(air[channel], light.sunColor[channel], sunny)
                found(blend)
                for (channel in 0..2) blend[channel] = mix(air[channel], alpine[channel], 0.6f)
                found(blend)
            }
        }

        /** Land with this much light on it: from without mist to all of the mist there can be. */
        private fun foundInMist(tone: FloatArray, near: Float, lit: Float, x: Float, found: (FloatArray) -> Unit) {
            light.landColor(tone, near, x, layer)
            for (channel in 0..2) layer[channel] = mix(layer[channel], alpine[channel], lit)
            light.blends(layer, air, MOST_MIST, blend, found)
        }
    }

    /** As `highMountainsCrags`. */
    private fun crags(x: Float, seed: Float): Float {
        val cell = floor(x)
        return mix(hash(cell, seed), hash(cell + 1f, seed), x - cell) - 0.5f
    }

    /** The highest summit, in units. */
    private const val SUMMIT = 1.04f

    /** What the foothills cover over the whole width, and what they never rise above, in units. */
    private const val FOOTHILLS_FOOT = 0.18f
    private const val FOOTHILLS_TOP = 0.55f

    /** How much of the light the brightest side of the rock takes on. */
    private const val BRIGHTEST = 0.95f

    /** The mist never covers more than this. */
    private const val MOST_MIST = 0.9f
    private const val EXTREME_SIDES = 3
}
