package de.sununtouch.smartsunrise.ui.lightplay

/**
 * The GLSL ES 3.00 sources of the light play (smart-sunrise#104). One full-screen triangle per pass, made from
 * gl_VertexID, so no vertex buffer is needed.
 *
 * The look follows the MilkDrop idea in a sunrise style of its own: each picture starts from the one before, moved by a
 * warp (towards the sun, upwards or sideways, depending on the style) and dimmed a little; on top comes new light. The
 * warp smears the new light into flowing shapes. The sun disc is added only on the way to the screen, as in the
 * feedback it would pile up to white.
 *
 * `LightPlayScene` in the domain computes a single frame of the same formulas on the processor, for still pictures:
 * change both together.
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

    /** Shared by both fragment shaders: sun, sky, warp and the last step to the screen. */
    private const val COMMON = """#version 300 es
precision highp float;
uniform float uProgress;
uniform float uAspect;
uniform float uBeat;
uniform float uLevel;
uniform float uTime;
uniform int uPreset;
uniform vec3 uStartColor;
uniform vec3 uEndColor;
// Length of this step in units of 1/30 s, so that speeds stay the same at every frame rate.
uniform float uStep;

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

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

// Smooth value noise from 0 to 1.
float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

// How much of the old light is kept per 1/30 s.
float decay() {
    return uPreset == 1 ? 0.975 : (uPreset == 2 ? 0.985 : 0.965);
}

// Speed of the cloud drift in screen widths per 1/30 s; the clouds are drawn moving at the same speed.
const float CLOUD_DRIFT = 0.0012;

// Where this pixel takes the old picture from after `amount` thirtieths of a second of the warp.
vec2 warpSource(vec2 uv, float amount) {
    if (uPreset == 1) {
        // Aurora: the light rises and sways, a little faster on a beat.
        vec2 d = vec2(0.0012 * sin(uv.y * 7.0 + uTime * 0.4), -0.0015 - 0.0015 * uBeat);
        return uv + d * amount;
    }
    if (uPreset == 2) {
        // Clouds: drift sideways in slow swirls.
        vec2 d = vec2(-CLOUD_DRIFT, 0.0) + 0.0006 * vec2(sin(uv.y * 5.0 + uTime * 0.3), cos(uv.x * 4.0 - uTime * 0.25));
        return uv + d * amount;
    }
    // Rays: sampling nearer the sun than this pixel moves the old picture outwards, turned and wobbled.
    vec2 p = fromSun(uv);
    float zoom = pow(0.982 - 0.012 * uBeat, amount);
    float turn = 0.004 * sin(uTime * 0.11) * amount;
    float s = sin(turn);
    float c = cos(turn);
    vec2 q = mat2(c, s, -s, c) * (p * zoom);
    q += amount * 0.003 * (1.0 + uLevel) * vec2(sin(q.y * 11.0 + uTime * 0.7), sin(q.x * 9.0 - uTime * 0.53));
    q.x /= uAspect;
    return q + sunCenter();
}

// The sun disc is added here, sharp, and not fed back. Soft tone mapping keeps the added light from clipping, and noise
// of one step hides the banding of dark gradients.
vec3 finish(vec3 light, vec2 uv) {
    float disc = smoothstep(0.075 + 0.015 * uBeat, 0.06, length(fromSun(uv)));
    vec3 c = 1.0 - exp(-1.4 * (sky(uv, uProgress) + light + 1.6 * disc * sunColor(uProgress)));
    float n = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    return c + (n - 0.5) / 255.0;
}
"""

    /**
     * One step of the light: the old picture warped and dimmed plus new light (uFeedback 1, uFinal 0), or a single
     * finished frame without feedback for a still (uFeedback 0, uFinal 1).
     */
    const val SCENE = COMMON + """
uniform sampler2D uPrev;
uniform float uFeedback;
uniform float uFinal;
in vec2 vUv;
out vec4 outColor;

vec3 rays(vec2 p) {
    float r = length(p);
    float a = atan(p.y, p.x);
    float ray = pow(0.5 + 0.5 * sin(a * 9.0 + uTime * 0.35 + 2.0 * sin(r * 14.0 - uTime * 0.9)), 12.0);
    ray *= smoothstep(0.06, 0.09, r) * smoothstep(0.55, 0.1, r);
    float wave = fract(uTime * 0.08);
    float ring = smoothstep(0.012, 0.0, abs(r - wave * 0.7)) * (1.0 - wave);
    return sunColor(uProgress) * (ray * (0.03 + 0.04 * uLevel + 0.03 * uBeat) + ring * 0.05 * uFeedback);
}

vec3 aurora(vec2 uv) {
    // A band whose height wanders along x; fine vertical streaks make it a curtain.
    float h = 0.62 + 0.14 * (noise(vec2(uv.x * 2.5 + uTime * 0.07, uTime * 0.05)) - 0.5);
    float band = exp(-pow((uv.y - h) * 20.0, 2.0));
    float streaks = 0.2 + 0.8 * noise(vec2(uv.x * uAspect * 18.0, uTime * 0.25));
    // Night colors (green into violet) give way to the sun colors as the morning comes.
    vec3 night = mix(vec3(0.10, 0.85, 0.45), vec3(0.65, 0.25, 0.85), smoothstep(h - 0.05, h + 0.12, uv.y));
    vec3 color = mix(night, sunColor(uProgress), smoothstep(0.3, 0.9, uProgress));
    return color * band * streaks * (0.04 + 0.05 * uLevel + 0.04 * uBeat);
}

vec3 clouds(vec2 uv, vec2 p) {
    // Drawn where the drift has carried them, so they keep their shape instead of smearing.
    vec2 q = vec2((uv.x - uTime * 30.0 * CLOUD_DRIFT) * uAspect, uv.y) * 3.5;
    float n = 0.65 * noise(q) + 0.35 * noise(q * 2.3 + 7.0);
    float cloud = smoothstep(0.42, 0.72, n);
    // Lit from the sun: brighter near it, and only once the sun is up a little.
    float lit = (0.25 + 0.75 / (1.0 + 6.0 * length(p))) * (0.3 + 0.7 * uProgress);
    return sunColor(uProgress) * cloud * lit * (0.03 + 0.03 * uLevel + 0.02 * uBeat);
}

void main() {
    vec2 p = fromSun(vUv);
    vec3 light = vec3(0.0);
    if (uFeedback > 0.5) {
        // The subtracted step lets dark trails reach black; with 8 bits per channel a pure factor would get stuck.
        light = max(texture(uPrev, warpSource(vUv, uStep)).rgb * pow(decay(), uStep) - uStep * 1.5 / 255.0, 0.0);
    }

    vec3 added = uPreset == 1 ? aurora(vUv) : (uPreset == 2 ? clouds(vUv, p) : rays(p));
    // Rays only: a faint halo of the sun, which the zoom turns into a soft corona. The sideways drift of the other
    // styles would drag it into a comet tail.
    if (uPreset == 0) added += sunColor(uProgress) * smoothstep(0.11, 0.05, length(p)) * 0.025;
    // Light per 1/30 s, so a longer step adds more; without feedback a frame stands alone, so its light is raised to
    // look about the same.
    light += added * mix(12.0, uStep, uFeedback);

    outColor = vec4(uFinal > 0.5 ? finish(light, vUv) : light, 1.0);
}
"""

    /** Shows the newest step of the light with the sky and the sun disc. */
    const val PRESENT = COMMON + """
uniform sampler2D uTex;
in vec2 vUv;
out vec4 outColor;

void main() {
    outColor = vec4(finish(texture(uTex, vUv).rgb, vUv), 1.0);
}
"""
}
