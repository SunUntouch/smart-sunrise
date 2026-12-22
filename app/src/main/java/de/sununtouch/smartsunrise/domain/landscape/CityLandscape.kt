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
 * A city in four rows of houses, with a street open towards the sun, smart-sunrise#126.
 *
 * Some windows shine until the day has come, and the masts carry a light. These small lights may be brighter than the dark
 * sky, but never more than [LIGHT_SHARE] of the sun. With motion the windows go on and off one by one, the lights on the
 * masts swell and fade slowly, and smoke rises from a chimney.
 */
internal object CityLandscape : LandscapeScenery {

    /**
     * What a window or the light of a mast reaches at most, as a share of the brightest color channel of the sun at the same
     * moment (decision of 2026-12-22: visible in the dark, but damped). They grow with the sunrise from black.
     */
    const val LIGHT_SHARE = 0.55f

    override val glsl = """
// The light of a window or a mast is never brighter than this share of the brightest color of the sun.
const float cityLightShare = ${LIGHT_SHARE};

// Above this there is only the sky, also for the smoke.
float cityTop() { return 1.52 * uLandHorizon + 0.09; }

// The rows are drawn from the front to the back, so that hidden ones cost nothing: this lays `c` behind what is in `sum`.
void cityLay(inout vec3 sum, inout float left, vec3 c, float amount) {
    sum += left * amount * c;
    left *= 1.0 - amount;
}

// Small lights in this hue: black at the start, visible in the dark, and always clearly darker than the sun.
vec3 cityLight(vec3 hue) {
    float sun = max(uSunColor[0], max(uSunColor[1], uSunColor[2]));
    return hue / max(max(hue.r, max(hue.g, hue.b)), 1.0 / 255.0) * cityLightShare * sun * smoothstep(0.0, 0.4, uProgress);
}

// Height of house `id` in row `n`. Lower in the middle, so that the sun gets a street.
float cityHouse(float id, float n, float near, float size) {
    float gap = smoothstep(0.0, 0.42, abs((id + 0.5 - 0.37 * n - 20.0) * size));
    return uLandHorizon * (mix(0.92, 0.24, near) + (0.10 + 0.55 * hash(vec2(id, 300.0 + 7.0 * n))) * mix(0.35, 1.0, gap));
}

// Some of the windows shine. Every window looks at its own clock every 150 seconds and goes on or off within 5 seconds.
float cityLamps(float column, float row) {
    float own = hash(vec2(column, row)), t = uLandDrift * 12.0 / 289.0 + hash(vec2(column + 57.0, row));
    float now = mod(floor(t), 12.0), before = mod(now + 11.0, 12.0);
    return mix(step(0.84, fract(own + 0.618 * before)), step(0.84, fract(own + 0.618 * now)), smoothstep(0.0, 0.034, fract(t)));
}

// Smoke that rises from a chimney at the bottom of `q`, leans to the side and gets thinner up to `reach`.
float citySmoke(vec2 q, float reach) {
    if (uLandMotion <= 0.0 || q.y <= 0.0 || q.y >= reach || abs(q.x - 0.3 * q.y) > 0.35) return 0.0;
    float middle = 0.35 * q.y + 0.9 * q.y * q.y + 0.40 * q.y * (landNoise1(q.y * 9.0 - 3.0 * uLandDrift, 310.0) - 0.5);
    float wide = 0.009 + 0.24 * q.y;
    float body = 1.0 - smoothstep(0.1, 1.0, abs(q.x - middle) / wide);
    if (body <= 0.0) return 0.0;
    float puffs = 0.1 + 0.6 * exp(-14.0 * q.y) + 1.5 * noise(vec2((q.x - middle) * 14.0 + 70.0, q.y * 20.0 - 5.0 * uLandDrift));
    float smoke = body * puffs * (1.0 - smoothstep(0.0, reach, q.y)) * smoothstep(0.0, 0.01, q.y);
    return clamp(smoke, 0.0, 1.0) * 0.8 * min(1.6 * uLandMotion, 1.0);
}

vec3 land(vec2 p, vec3 color) {
    if (p.y > cityTop()) return color;
    vec3 sum = vec3(0.0);
    float left = 1.0;
    vec3 lamp = cityLight(mix(uStartColor, uEndColor, 0.35));
    float evening = 1.0 - smoothstep(0.5, 0.85, uProgress);
    float shine = exp(-2.6 * distance(p, vec2(0.0, uLandSun))) * smoothstep(0.1, 0.5, uProgress) * mix(0.45, 0.25, uLandSoft) * (1.0 - 0.6 * landDaylight());

    for (int i = 3; i >= 0 && left > 0.004; i--) {
        float n = float(i), near = 0.08 + 0.92 * n / 3.0;
        float size = mix(0.052, 0.135, near);
        float shift = p.x / size + 0.37 * n + 20.0;
        float id = floor(shift), x = fract(shift) - 0.5;
        float top = cityHouse(id, n, near, size);
        // A gable, a step, a mast or a flat roof.
        float kind = hash(vec2(id, 301.0 + 7.0 * n));
        bool hasMast = kind >= 0.55 && kind < 0.75;
        float roof = kind < 0.30 ? 0.35 * size * (0.5 - abs(x))
            : (kind < 0.55 ? 0.22 * size * step(abs(x), 0.26) : (hasMast ? 0.9 * size * step(abs(x - 0.1), 0.022) : 0.0));

        // One chimney in the third row smokes.
        if (i == 2) {
            float chimney = cityHouse(17.0, n, near, size) + 0.028;
            vec2 q = p - vec2((17.75 - 0.37 * n - 20.0) * size, chimney);
            cityLay(sum, left, mix(landColor(landCoolTone(), 0.3, p.x), landAir(p.x), 0.25), citySmoke(q, min(0.5, cityTop() - chimney)));
            cityLay(sum, left, landColor(landCoolTone(), near, p.x), landCover(min(0.010 - abs(q.x), min(-q.y, q.y + 0.05)), 0.0));
        }

        // A light on every mast except the farthest swells and fades in 6 seconds.
        if (i > 0 && hasMast) {
            vec2 d = vec2((x - 0.1) * size, p.y - top - 0.9 * size);
            float glow = exp(-dot(d, d) / 0.000022) + 0.25 * evening * exp(-dot(d, d) / 0.0003);
            float swell = 0.8 + 0.2 * min(3.0 * uLandMotion, 1.0) * landSwing(289.0, kind * 9.0);
            cityLay(sum, left, cityLight(mix(uStartColor, vec3(1.0), 0.12)), min(glow, 1.0) * swell * (1.0 - 0.85 * landDaylight()));
        }

        float depth = top + roof - p.y;
        float cover = landCover(depth, 0.004 * uLandSoft * (1.0 - near));
        if (cover <= 0.0) continue;
        vec3 c = landColor(landCoolTone(), near, p.x);
        vec2 grid = vec2((x + 0.5) * 5.0, (top - p.y) / size * 4.2);
        vec2 pane = abs(fract(grid) - 0.5);
        float glass = (1.0 - smoothstep(0.22, 0.30, pane.x)) * (1.0 - smoothstep(0.24, 0.32, pane.y)) * step(0.4, grid.y) * evening;
        if (glass > 0.0) c = mix(c, lamp, glass * cityLamps(floor(grid.x) + 5.0 * id, floor(grid.y)) * near * mix(0.9, 0.6, uLandSoft));
        c = landMist(c, p, depth, mix(0.25, 0.6, near), 1.0);
        c = mix(c, landSunColor(), shine * (1.0 - near) * exp(-max(depth, 0.0) * mix(70.0, 26.0, uLandSoft)));
        cityLay(sum, left, c, cover);
    }
    return sum + left * color;
}
"""

    override fun painter(light: LandscapeLight): LandscapePainter = Painter(light)

    /** The color of a small light of the hue [red], [green], [blue] at [progress], as `cityLight` in the shader. */
    internal fun lightColor(red: Float, green: Float, blue: Float, sunColor: FloatArray, progress: Float): FloatArray {
        val strength = LIGHT_SHARE * sunColor.max() * smoothstep(0f, 0.4f, progress) / max(maxOf(red, green, blue), 1f / 255f)
        return floatArrayOf(red * strength, green * strength, blue * strength)
    }

    /** `land` without motion, under the same names: no smoke, and the lights stand still. It draws from the back to the front. */
    private class Painter(private val light: LandscapeLight) : LandscapePainter {
        private val horizon = light.horizon
        private val soft = light.soft

        override val foot = lowest(0)
        override val top = 1.52f * horizon + 0.09f

        private val wall = FloatArray(3)
        private val air = FloatArray(3)
        private val blend = FloatArray(3)

        // The four rows at one column of the picture.
        private val ids = FloatArray(ROWS)
        private val places = FloatArray(ROWS)
        private val tops = FloatArray(ROWS)
        private val kinds = FloatArray(ROWS)
        private val depths = FloatArray(ROWS)

        private val lamp = lightOf { mix(light.startColor[it], light.endColor[it], 0.35f) }
        private val mastLight = lightOf { mix(light.startColor[it], 1f, 0.12f) }
        private val mastStrength = 0.8f * (1f - 0.85f * light.daylight)
        private val evening = 1f - smoothstep(0.5f, 0.85f, light.progress)
        private val lampStrength = evening * mix(0.9f, 0.6f, soft)
        private val shine = smoothstep(0.1f, 0.5f, light.progress) * mix(0.45f, 0.25f, soft) * (1f - 0.6f * light.daylight)
        private val shineFade = mix(70f, 26f, soft)

        private val chimneyX = (17.75f - 0.37f * CHIMNEY_ROW - 20f) * size(CHIMNEY_ROW)
        private val chimneyTop = house(17f, CHIMNEY_ROW) + 0.028f

        private fun lightOf(hue: (Int) -> Float) = lightColor(hue(0), hue(1), hue(2), light.sunColor, light.progress)

        private fun near(row: Int) = 0.08f + 0.92f * row / 3f

        private fun size(row: Int) = mix(0.052f, 0.135f, near(row))

        /** The height of house [id] without its roof, see `cityHouse`. */
        private fun house(id: Float, row: Int): Float {
            val gap = smoothstep(0f, 0.42f, abs((id + 0.5f - 0.37f * row - 20f) * size(row)))
            return horizon * (mix(0.92f, 0.24f, near(row)) + (0.10f + 0.55f * hash(id, 300f + 7f * row)) * mix(0.35f, 1f, gap))
        }

        /** What every house of the row reaches at least, and the highest one with its mast at most. */
        private fun lowest(row: Int) = horizon * (mix(0.92f, 0.24f, near(row)) + 0.035f)
        private fun highest(row: Int) = horizon * (mix(0.92f, 0.24f, near(row)) + 0.65f) + 0.9f * size(row) + 0.03f

        override fun paint(x: Float, y: Float, onto: LandscapeLayer) {
            if (y > top) return
            // The nearest row that covers the pixel hides everything behind it.
            var first = 0
            for (row in ROWS - 1 downTo 0) {
                look(row, x, y)
                if (depths[row] >= light.pixel) {
                    first = row
                    break
                }
            }
            for (row in first until ROWS) {
                val near = near(row)
                val cover = light.cover(depths[row], 0.004f * soft * (1f - near))
                if (cover > 0f) {
                    wall(row, x, y)
                    onto.cover(wall, cover)
                }
                if (row > 0 && hasMast(row)) {
                    val dx = (places[row] - 0.1f) * size(row)
                    val dy = y - tops[row] - 0.9f * size(row)
                    val distance = dx * dx + dy * dy
                    if (distance < 0.003f) {
                        val glow = exp(-distance / 0.000022f) + 0.25f * evening * exp(-distance / 0.0003f)
                        onto.cover(mastLight, min(glow, 1f) * mastStrength)
                    }
                }
                if (row == CHIMNEY_ROW) {
                    val below = chimneyTop - y
                    val chimney = light.cover(min(0.010f - abs(x - chimneyX), min(below, 0.05f - below)), 0f)
                    if (chimney > 0f) {
                        light.landColor(light.coolTone, near, x, wall)
                        onto.cover(wall, chimney)
                    }
                }
            }
        }

        /** Finds the house of the [row] at the place, and how deep below its roof that is. */
        private fun look(row: Int, x: Float, y: Float) {
            val size = size(row)
            val shift = x / size + 0.37f * row + 20f
            val id = floor(shift)
            val place = shift - id - 0.5f
            val kind = hash(id, 301f + 7f * row)
            ids[row] = id
            places[row] = place
            kinds[row] = kind
            tops[row] = house(id, row)
            val roof = when {
                kind < 0.30f -> 0.35f * size * (0.5f - abs(place))
                kind < 0.55f -> if (abs(place) <= 0.26f) 0.22f * size else 0f
                kind < 0.75f -> if (abs(place - 0.1f) <= 0.022f) 0.9f * size else 0f
                else -> 0f
            }
            depths[row] = tops[row] + roof - y
        }

        private fun hasMast(row: Int) = kinds[row] >= 0.55f && kinds[row] < 0.75f

        /** The house of the [row] with its windows into [wall]. */
        private fun wall(row: Int, x: Float, y: Float) {
            val near = near(row)
            light.landColor(light.coolTone, near, x, wall)
            val column = (places[row] + 0.5f) * 5f
            val floor = (tops[row] - y) / size(row) * 4.2f
            if (evening > 0f && floor >= 0.4f) {
                val glass = (1f - smoothstep(0.22f, 0.30f, abs(column - floor(column) - 0.5f))) *
                    (1f - smoothstep(0.24f, 0.32f, abs(floor - floor(floor) - 0.5f)))
                if (glass > 0f) {
                    val shining = glass * lamps(floor(column) + 5f * ids[row], floor(floor)) * near * lampStrength
                    for (channel in 0..2) wall[channel] = mix(wall[channel], lamp[channel], shining)
                }
            }
            light.mist(wall, x, y, depths[row], mix(0.25f, 0.6f, near), 1f)
            val edge = shine * exp(-2.6f * hypot(x, y - light.sunHeight)) * (1f - near) * exp(-max(depths[row], 0f) * shineFade)
            for (channel in 0..2) wall[channel] = mix(wall[channel], light.sunColor[channel], edge)
        }

        /** Whether the window shines, see `cityLamps`. */
        private fun lamps(column: Float, row: Float): Float {
            val own = hash(column, row)
            val time = LandscapeLight.STILL_DRIFT * 12f / 289f + hash(column + 57f, row)
            val now = floor(time) % 12f
            val before = (now + 11f) % 12f
            fun shines(turn: Float) = if ((own + 0.618f * turn) % 1f >= 0.84f) 1f else 0f
            return mix(shines(before), shines(now), smoothstep(0f, 0.034f, time - floor(time)))
        }

        override fun extremes(from: Float, to: Float, found: (FloatArray) -> Unit) {
            val sunward = shine * exp(-2.6f * abs(light.sunHeight.coerceIn(from, max(from, to)) - light.sunHeight))
            for (side in 0 until EXTREME_SIDES) {
                val x = 0.5f * light.width * side / (EXTREME_SIDES - 1)
                light.air(x, air)
                if (to > lowest(CHIMNEY_ROW)) {
                    // The smoke of the moving city.
                    light.landColor(light.coolTone, 0.3f, x, wall)
                    foundBetween(wall, air, 1f, found)
                }
                for (row in 0 until ROWS) {
                    // Hidden by the row in front, or below the rectangle.
                    val isHidden = row < ROWS - 1 && to < lowest(row + 1)
                    if (isHidden || from > highest(row)) continue
                    val near = near(row)
                    light.landColor(light.coolTone, near, x, wall)
                    found(wall)
                    if (soft > 0f) foundBetween(wall, air, 0.9f, found)
                    if (sunward > 0f) foundBetween(wall, light.sunColor, sunward * (1f - near), found)
                    if (lampStrength > 0f) foundBetween(wall, lamp, near * lampStrength, found)
                    if (row > 0) foundBetween(wall, mastLight, 1f, found)
                }
            }
        }

        /** Two hues can give a darker blend than each of them, so the middle of the way counts as well as its end. */
        private fun foundBetween(color: FloatArray, other: FloatArray, share: Float, found: (FloatArray) -> Unit) {
            for (step in 1..2) {
                for (channel in 0..2) blend[channel] = mix(color[channel], other[channel], share * step / 2)
                found(blend)
            }
        }
    }

    private const val ROWS = 4
    private const val CHIMNEY_ROW = 2
    private const val EXTREME_SIDES = 3
}
