package de.sununtouch.smartsunrise.ui.lightplay

import de.sununtouch.smartsunrise.domain.LightPlayStyle

/**
 * One style of the light play as a self-contained piece of GLSL ES 3.00: the building block that the built-in styles
 * are made of, and that a style of the user's own could later be (smart-sunrise#104).
 *
 * ## The contract
 *
 * A snippet defines exactly these three functions, and nothing outside of them runs per pixel:
 *
 * - `float decay()`: how much of the old light is kept per 1/30 s, e.g. 0.965. Below 1, else the light piles up.
 * - `vec2 warp(vec2 uv, float amount)`: where the pixel at `uv` (0 to 1 on both axes, y up) takes the old picture from
 *   after `amount` thirtieths of a second. `uv` itself means no motion; sampling nearer the sun moves light outwards.
 * - `vec3 light(vec2 uv, vec2 p)`: the light added per 1/30 s at `uv`; `p` is the same position relative to the sun
 *   center with the width corrected (circles stay round). Small values, about 0.02 to 0.1: the feedback adds them up.
 *
 * It may read only these uniforms and helpers of [LightPlayShaders.HEADER]:
 *
 * - `uTime` (seconds, wrapping every hour), `uProgress` (sunrise from 0 to 1), `uAspect` (width / height),
 *   `uStep` (length of this step in 1/30 s), `uFeedback` (1 in a feedback step, 0 for a still picture),
 *   `uBeat` and `uLevel` (the pulse of the sound, 0 without; up to 2.2 at the strongest pulse, so cap them where they
 *   move geometry), `uStartColor` and `uEndColor` (the colors of the alarm).
 * - `sunCenter()`, `fromSun(uv)`, `sunColor(progress)`, `hash(p)`, `noise(p)` (smooth value noise from 0 to 1).
 *
 * Helper functions and constants of a snippet must start with its [name], as several snippets share one program in
 * [LightPlayStyle.JOURNEY] and in the still of [LightPlayStyle.LAYERED]. Each style compiles into a program of its
 * own; a program that fails to compile or link makes the screen fall back to the plasma, so a broken snippet never
 * leaves the alarm dark.
 *
 * @property name A GLSL identifier, the prefix of the snippet's functions where it shares a program with others.
 * @property source The GLSL source of the three functions and their helpers.
 */
internal class LightPlaySnippet(val name: String, val source: String)

/**
 * The GLSL ES 3.00 sources of the light play (smart-sunrise#104). One full-screen triangle per pass, made from
 * gl_VertexID, so no vertex buffer is needed.
 *
 * The look follows the MilkDrop idea in a sunrise style of its own: each picture starts from the one before, moved by
 * the warp of the style and dimmed by its decay; on top comes its new light. The warp smears the new light into flowing
 * shapes. The sun disc is added only on the way to the screen, as in the feedback it would pile up to white.
 *
 * A scene program is [HEADER] + the [LightPlaySnippet] of a style + a common main (feedback, decay step, light). The
 * single styles are one snippet each. [LightPlayStyle.JOURNEY] is a generated wrapper that blends the decay, warp and
 * light of the three snippets by weight over the progress, in one feedback picture. [LightPlayStyle.LAYERED] runs the
 * three single programs, each into a feedback pair of its own, and [PRESENT] adds them up; only its still uses a
 * wrapper that adds the three lights.
 *
 * `LightPlayScene` and `journeyWeights` in the domain compute a single frame of the same formulas on the processor,
 * for still pictures: change both together.
 */
internal object LightPlayShaders {

    const val VERTEX = """#version 300 es
out vec2 vUv;
void main() {
    vec2 pos = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    vUv = pos;
    gl_Position = vec4(pos * 2.0 - 1.0, 0.0, 1.0);
}
"""

    /** The uniforms and helpers every program starts with, also that of an [EffectShader]; a [LightPlaySnippet] may use no others. */
    const val HEADER = """#version 300 es
precision highp float;
uniform float uProgress;
uniform float uAspect;
uniform float uBeat;
uniform float uLevel;
uniform float uTime;
uniform vec3 uStartColor;
uniform vec3 uEndColor;
// Length of this step in units of 1/30 s, so that speeds stay the same at every frame rate.
uniform float uStep;
// 1 in a feedback step, 0 for a still picture.
uniform float uFeedback;

vec2 sunCenter() {
    return vec2(0.5, mix(0.06, 0.42, uProgress));
}

// Position relative to the sun, with the width corrected so that circles stay round.
vec2 fromSun(vec2 uv) {
    vec2 p = uv - sunCenter();
    p.x *= uAspect;
    return p;
}

// From a dim first color over the first and a blend of both to the second color of the alarm.
vec3 sunColor(float p) {
    vec3 a = uStartColor * 0.55;
    vec3 b = uStartColor;
    vec3 c = mix(uStartColor, uEndColor, 0.5);
    vec3 d = uEndColor;
    return p < 0.33 ? mix(a, b, p / 0.33) : (p < 0.66 ? mix(b, c, (p - 0.33) / 0.33) : mix(c, d, (p - 0.66) / 0.34));
}

vec3 sky(vec2 uv, float p) {
    vec3 night = vec3(0.015, 0.015, 0.05);
    vec3 top = mix(night, vec3(0.10, 0.13, 0.36), smoothstep(0.0, 0.8, p));
    vec3 low = mix(night, uStartColor * 0.85, smoothstep(0.1, 1.0, p));
    return mix(low, top, smoothstep(0.0, 0.9, uv.y)) * (0.2 + 0.8 * p);
}

// The permutation polynomial of Stefan Gustavson's webgl-noise (https://github.com/stegu/webgl-noise, MIT licence):
// every intermediate value is a whole number below 2^24, so it is exact in any float and both cells beside a lattice
// line get the same value for their shared corner. The usual fract(sin(x) * 43758.5) amplified rounding differences
// into visible seams on an Adreno GPU, and a uint hash gave no clouds at all there.
float permute(float x) {
    return mod((x * 34.0 + 1.0) * x, 289.0);
}

float hash(vec2 p) {
    vec2 i = mod(p, 289.0);
    return permute(permute(i.x) + i.y) / 289.0;
}

// Smooth value noise from 0 to 1.
float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

// Noise of one step of a color channel, which hides the banding of dark gradients.
float grain() {
    float n = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    return (n - 0.5) / 255.0;
}

// The sun disc is added here, sharp, and not fed back. Soft tone mapping keeps the added light from clipping.
vec3 finish(vec3 light, vec2 uv) {
    float disc = smoothstep(0.075 + 0.015 * min(uBeat, 1.0), 0.06, length(fromSun(uv)));
    vec3 c = 1.0 - exp(-1.4 * (sky(uv, uProgress) + light + 1.6 * disc * sunColor(uProgress)));
    return c + grain();
}
"""

    /** Rays stream away from the sun and curl into flames. */
    val RAYS = LightPlaySnippet(
        "rays",
        """
float decay() {
    return 0.965;
}

// Sampling nearer the sun than this pixel moves the old picture outwards, turned and wobbled.
vec2 warp(vec2 uv, float amount) {
    vec2 p = fromSun(uv);
    float zoom = pow(0.982 - 0.012 * min(uBeat, 1.5), amount);
    float turn = 0.004 * sin(uTime * 0.11) * amount;
    float s = sin(turn);
    float c = cos(turn);
    vec2 q = mat2(c, s, -s, c) * (p * zoom);
    q += amount * 0.003 * (1.0 + min(uLevel, 1.5)) * vec2(sin(q.y * 11.0 + uTime * 0.7), sin(q.x * 9.0 - uTime * 0.53));
    q.x /= uAspect;
    return q + sunCenter();
}

vec3 light(vec2 uv, vec2 p) {
    float r = length(p);
    float a = atan(p.y, p.x);
    float ray = pow(0.5 + 0.5 * sin(a * 9.0 + uTime * 0.35 + 2.0 * sin(r * 14.0 - uTime * 0.9)), 12.0);
    ray *= smoothstep(0.06, 0.09, r) * smoothstep(0.55, 0.1, r);
    float wave = fract(uTime * 0.08);
    float ring = smoothstep(0.012, 0.0, abs(r - wave * 0.7)) * (1.0 - wave);
    // A faint halo of the sun, which the zoom turns into a soft corona. Only here: the sideways drift of the other
    // styles would drag it into a comet tail.
    float halo = smoothstep(0.11, 0.05, r) * 0.025;
    return sunColor(uProgress) * (ray * (0.03 + 0.04 * uLevel + 0.03 * uBeat) + ring * 0.05 * uFeedback + halo);
}
""",
    )

    /** Curtains of light sway and rise in the upper sky, from night colors into the sunrise. */
    val AURORA = LightPlaySnippet(
        "aurora",
        """
float decay() {
    return 0.975;
}

// The light rises and sways, a little faster on a beat.
vec2 warp(vec2 uv, float amount) {
    vec2 d = vec2(0.0012 * sin(uv.y * 7.0 + uTime * 0.4), -0.0015 - 0.0015 * min(uBeat, 1.5));
    return uv + d * amount;
}

vec3 light(vec2 uv, vec2 p) {
    // A band whose height wanders along x; fine vertical streaks make it a curtain.
    float h = 0.62 + 0.14 * (noise(vec2(uv.x * 2.5 + uTime * 0.07, uTime * 0.05)) - 0.5);
    float band = exp(-pow((uv.y - h) * 20.0, 2.0));
    float streaks = 0.2 + 0.8 * noise(vec2(uv.x * uAspect * 18.0, uTime * 0.25));
    // Night colors (green into violet) give way to the sun colors as the morning comes.
    vec3 night = mix(vec3(0.10, 0.85, 0.45), vec3(0.65, 0.25, 0.85), smoothstep(h - 0.05, h + 0.12, uv.y));
    vec3 color = mix(night, sunColor(uProgress), smoothstep(0.3, 0.9, uProgress));
    return color * band * streaks * (0.04 + 0.05 * uLevel + 0.04 * uBeat);
}
""",
    )

    /** Soft clouds drift sideways and glow where the sun lights them. */
    val CLOUDS = LightPlaySnippet(
        "clouds",
        """
// Speed of the drift in screen widths per 1/30 s; the clouds are drawn moving at the same speed.
const float clouds_DRIFT = 0.0012;

float decay() {
    return 0.97;
}

// Exactly the drift the clouds are drawn with, so old and new copies stay on top of each other; any extra swirl here
// would tear their edges apart. The swirl lives in the cloud shape instead.
vec2 warp(vec2 uv, float amount) {
    return uv + vec2(-clouds_DRIFT, 0.0) * amount;
}

vec3 light(vec2 uv, vec2 p) {
    // Drawn where the drift has carried them, so they keep their shape instead of smearing; wider than high, like
    // real fair-weather clouds.
    vec2 q = vec2((uv.x - uTime * 30.0 * clouds_DRIFT) * uAspect * 2.2, uv.y * 4.0);
    // A slow swirl of the shape itself (domain warp), moving with the clouds.
    q += 0.2 * vec2(noise(q * 0.7 + uTime * 0.03), noise(q * 0.7 + 4.0 - uTime * 0.03));
    // Four octaves, each turned, so the grid of the value noise does not show; the fine ones weak, else the edges fray.
    float n = 0.0;
    float amp = 0.5;
    mat2 turn = mat2(0.8, 0.6, -0.6, 0.8);
    for (int i = 0; i < 4; i++) {
        n += amp * noise(q);
        q = turn * q * 2.1 + 3.7;
        amp *= 0.45;
    }
    // 0.5 + 0.225 + 0.10125 + 0.0455625: the sum of the amplitudes, so n runs from 0 to 1.
    float cloud = smoothstep(0.42, 0.74, n / 0.8718125);
    // Lit from the sun: brighter near it, and only once the sun is up a little.
    float lit = (0.25 + 0.75 / (1.0 + 6.0 * length(p))) * (0.3 + 0.7 * uProgress);
    return sunColor(uProgress) * cloud * lit * (0.075 + 0.05 * uLevel + 0.03 * uBeat);
}
""",
    )

    /** Each layer of the layered style adds this share of its light. */
    private const val LAYER_SHARE = "0.7"

    /** The shares of rays, aurora and clouds in the journey: aurora at night, clouds at dawn, rays once the sun is up. */
    private const val JOURNEY_WEIGHTS = """
vec3 journeyWeights() {
    float aurora = 1.0 - smoothstep(0.15, 0.35, uProgress);
    float rays = smoothstep(0.5, 0.7, uProgress);
    return vec3(rays, aurora, max(1.0 - aurora - rays, 0.0));
}
"""

    /**
     * One step of the light, from a style's three functions: the old picture warped and dimmed plus new light
     * (uFeedback 1, uFinal 0), or a single finished frame without feedback for a still (uFeedback 0, uFinal 1).
     */
    private const val SCENE_MAIN = """
uniform sampler2D uPrev;
uniform float uFinal;
in vec2 vUv;
out vec4 outColor;

void main() {
    vec2 p = fromSun(vUv);
    vec3 color = vec3(0.0);
    if (uFeedback > 0.5) {
        // The subtracted step lets dark trails reach black; with 8 bits per channel a pure factor would get stuck.
        color = max(texture(uPrev, warp(vUv, uStep)).rgb * pow(decay(), uStep) - uStep * 1.5 / 255.0, 0.0);
    }
    // Light per 1/30 s, so a longer step adds more; without feedback a frame stands alone, so its light is raised to
    // look about the same.
    color += light(vUv, p) * mix(12.0, uStep, uFeedback);

    outColor = vec4(uFinal > 0.5 ? finish(color, vUv) : color, 1.0);
}
"""

    /** Shows the newest step of the light, or of each of the three layers, with the sky and the sun disc. */
    const val PRESENT = HEADER + """
uniform sampler2D uTex0;
uniform sampler2D uTex1;
uniform sampler2D uTex2;
uniform int uLayers;
in vec2 vUv;
out vec4 outColor;

void main() {
    vec3 color = texture(uTex0, vUv).rgb;
    if (uLayers > 1) color = (color + texture(uTex1, vUv).rgb + texture(uTex2, vUv).rgb) * """ + LAYER_SHARE + """;
    outColor = vec4(finish(color, vUv), 1.0);
}
"""

    /** Built once, as [layers] is asked every frame. */
    private val LAYERS = LightPlayStyle.entries.associateWith { style ->
        if (style == LightPlayStyle.LAYERED) listOf(LightPlayStyle.RAYS, LightPlayStyle.AURORA, LightPlayStyle.CLOUDS)
        else listOf(style)
    }

    /** The single styles whose programs draw the feedback layers of [style]: three for the layered one. */
    fun layers(style: LightPlayStyle): List<LightPlayStyle> = LAYERS.getValue(style)

    /** The fragment shader of the scene program of [style]. */
    fun scene(style: LightPlayStyle): String = when (style) {
        LightPlayStyle.RAYS -> single(RAYS)
        LightPlayStyle.AURORA -> single(AURORA)
        LightPlayStyle.CLOUDS -> single(CLOUDS)
        LightPlayStyle.JOURNEY -> blend(
            listOf(RAYS to "journeyWeights().x", AURORA to "journeyWeights().y", CLOUDS to "journeyWeights().z"),
            helpers = JOURNEY_WEIGHTS,
        )
        // Drawn only as a still: moving, each layer runs its own program. The weights add up to more than 1, which is
        // right for the light and meaningless for the warp and decay that a still does not use.
        LightPlayStyle.LAYERED -> blend(listOf(RAYS, AURORA, CLOUDS).map { it to LAYER_SHARE })
    }

    /** The scene program of one snippet. */
    fun single(snippet: LightPlaySnippet): String = HEADER + snippet.source + SCENE_MAIN

    /**
     * The scene program of several snippets mixed by weight: each snippet's functions are renamed to `name_decay`,
     * `name_warp` and `name_light` by the preprocessor, and a generated `decay`, `warp` and `light` add them up with
     * their weights.
     *
     * @param parts Each snippet with its weight as a GLSL float expression; the weights of decay and warp should add
     * up to 1.
     * @param helpers GLSL the weight expressions need, placed before the generated functions.
     */
    fun blend(parts: List<Pair<LightPlaySnippet, String>>, helpers: String = ""): String = buildString {
        append(HEADER)
        for ((snippet, _) in parts) {
            val name = snippet.name
            append("\n#define decay ${name}_decay\n#define warp ${name}_warp\n#define light ${name}_light\n")
            append(snippet.source)
            append("\n#undef decay\n#undef warp\n#undef light\n")
        }
        append(helpers)
        append("\nfloat decay() {\n    return ")
        append(parts.joinToString(" + ") { (snippet, weight) -> "($weight) * ${snippet.name}_decay()" })
        append(";\n}\n\nvec2 warp(vec2 uv, float amount) {\n    return ")
        append(parts.joinToString(" + ") { (snippet, weight) -> "($weight) * ${snippet.name}_warp(uv, amount)" })
        append(";\n}\n\nvec3 light(vec2 uv, vec2 p) {\n    vec3 sum = vec3(0.0);\n    float w;\n")
        // Only what has a share is computed, so the journey costs about one style.
        for ((snippet, weight) in parts) {
            append("    w = $weight;\n    if (w > 0.0) sum += w * ${snippet.name}_light(uv, p);\n")
        }
        append("    return sum;\n}\n")
        append(SCENE_MAIN)
    }
}
