package de.sununtouch.smartsunrise.domain.landscape

/**
 * What the shaders of all landscapes share: the uniforms, the noise, and the light on the land. It follows the source of
 * the extended sun, whose `skyAt` and `withSun` it uses, and only gets into a program that draws a landscape.
 *
 * [LandscapeLight] has the same helpers on the processor: change both together.
 */
internal const val LANDSCAPE_GLSL = """
// All lengths are in short sides of the screen. A place on the land counts from the middle of the edge that points down,
// with y away from that edge.

// Width and height of the screen as the land sees it, and how high the center of the sun stands.
uniform float uLandSize[2];
uniform float uLandSun;
// The height of the landscape, for water that of the horizon.
uniform float uLandHorizon;
// From 0 for a phone lying flat, which has no horizon, to 1.
uniform float uLandShow;
// The settings: the haze from 0 to 1, the style (0 silhouette, 1 haze), the motion from 0 (still) to 1.
uniform float uLandHaze;
uniform float uLandSoft;
uniform float uLandMotion;
// The slow motion, from 0 to 289, where the noise repeats. It stands still while uLandMotion is 0.
uniform float uLandDrift;

// The size of one pixel, for smooth edges.
float landPixel;

// Not with fract: once compiled, it can disagree with floor on a whole number, which shows as a wrong column of pixels.
float landNoise1(float x, float seed) {
    float i = floor(x), f = x - i;
    return mix(hash(vec2(i, seed)), hash(vec2(i + 1.0, seed)), f * f * (3.0 - 2.0 * f));
}

// The noise of the shaders with its slope: the value from 0 to 1, then how fast it grows along x and y.
vec3 landNoiseSlope(vec2 p) {
    vec2 i = floor(p), f = p - i;
    vec2 u = f * f * (3.0 - 2.0 * f), du = 6.0 * f * (1.0 - f);
    float a = hash(i), b = hash(i + vec2(1.0, 0.0)), c = hash(i + vec2(0.0, 1.0)), d = hash(i + vec2(1.0, 1.0));
    float twist = a - b - c + d;
    return vec3(a + (b - a) * u.x + (c - a) * u.y + twist * u.x * u.y,
        du * (vec2(b - a, c - a) + twist * u.yx));
}

// Motion that returns to its start with the drift: `turns` is a whole number of turns per 289, which last 1806 / turns
// seconds at medium motion.
float landBeat(float turns) { return fract(uLandDrift * turns / 289.0); }
float landSwing(float turns, float shift) { return sin(6.2831853 * (landBeat(turns) + shift)); }

vec3 landSunColor() { return vec3(uSunColor[0], uSunColor[1], uSunColor[2]); }
vec3 landSky(vec2 p) { return skyAt(vec2(p.x, p.y - uLandSun)); }
vec3 landSkyAndSun(vec2 p) { return withSun(landSky(p), vec2(p.x, p.y - uLandSun)); }

// The light in the air at the horizon: what far things fade into.
vec3 landAir(float x) { return landSky(vec2(x * 0.7, uLandHorizon + 0.06)); }

// The color `own` in the light of the end color, see LandTone. In a colorful light little of it is left, or a green wood
// would be black in a red one.
vec3 landTone(vec3 own) {
    float colorful = max(max(uEndColor.r, uEndColor.g), uEndColor.b) - min(min(uEndColor.r, uEndColor.g), uEndColor.b);
    return mix(own, vec3(0.75), smoothstep(0.2, 0.9, colorful)) * uEndColor;
}

// How far the day has come for the land. Near the wake-up time it lifts the dark shapes, so that little light is lost.
float landDaylight() { return smoothstep(0.35, 1.0, uProgress); }

// The color of a layer of land: `near` 0 is the farthest, 1 the nearest one.
vec3 landColor(vec3 tone, float near, float x) {
    vec3 air = landAir(x);
    vec3 night = air * mix(0.16, 0.30, uLandSoft);
    vec3 day = tone * mix(mix(0.92, 0.58, near), mix(1.0, 0.86, near), uLandSoft);
    float veil = (1.0 - near) * mix(0.62, 0.9, uLandSoft) * (0.35 + 1.1 * uLandHaze);
    return mix(mix(night, day, landDaylight()), air, clamp(veil, 0.0, 0.94));
}

// Mist that gathers at the foot of a layer. `depth` is the distance below its edge, `flow` a whole number: its drift.
vec3 landMist(vec3 color, vec2 p, float depth, float reach, float flow) {
    if (uLandSoft <= 0.0) return color;
    float drift = 1.0 + 0.6 * (noise(vec2(p.x * 3.0 + flow * uLandDrift, p.y * 7.0)) - 0.5);
    float amount = smoothstep(0.0, reach, depth) * uLandSoft * (0.25 + 1.1 * uLandHaze) * drift;
    return mix(color, landAir(p.x), clamp(amount, 0.0, 0.9));
}

// How much of a pixel lies inside of a shape, `depth` deep below its edge.
float landCover(float depth, float blur) { return smoothstep(-landPixel - blur, landPixel, depth); }
"""
