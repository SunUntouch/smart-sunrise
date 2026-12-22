package de.sununtouch.smartsunrise.ui.lightplay

import de.sununtouch.smartsunrise.domain.ExtendedSunFrame
import de.sununtouch.smartsunrise.domain.ExtendedSunScene
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.landscape.LANDSCAPE_GLSL
import de.sununtouch.smartsunrise.domain.landscape.LandscapeLight
import de.sununtouch.smartsunrise.domain.landscape.LandscapeScene
import de.sununtouch.smartsunrise.domain.landscape.LandscapeScenery

/**
 * The extended sun: the sun of `SunScene` with rays, shimmering air and a softer glow. The processor works out place, size
 * and colors, so the course of the simple sun holds here as well, also on a phone that lies flat or stands on its side.
 * `ExtendedSunScene` computes the same picture for stills: change both together.
 *
 * The picture is built from the back to the front, one function per layer: `skyAt`, `withRays`, `withSun`. The land in front
 * of the sun comes last; it can ask `skyAt` for the sky at any place, while the
 * sun itself is at 0 with the radius `discRadius`. Lengths are in short sides of the screen, places as `seenFromSun`.
 *
 * Each landscape makes a program of its own from the same layers and its [LandscapeScenery.glsl]. Without one, nothing of
 * it is in the program.
 */
internal object ExtendedSunShader : EffectShader {

    /** The uniforms and one function for each layer of the picture. */
    private const val LAYERS = """
// The center of the sun, from the middle of the screen, and the radius of its disc.
uniform float uSunDisc[3];
// The direction away from the edge that the sun belongs to: straight up unless the phone has been turned.
uniform float uSunUp[2];
// Where the sky reaches its last color, and its colors at 0, 0.3, 0.65 and 1 of that distance.
uniform float uSunGlowRadius;
uniform float uSunSky[12];
uniform float uSunColor[3];
// How much of its own light the sun gives already.
uniform float uSunLight;
// The settings, from 0 to 1.
uniform float uSunRays;
uniform float uSunShimmer;
uniform float uSunGlow;
// What the glow does to the distances in the sky, to give back the light it adds: 1 leaves them as they are.
uniform float uSunGather;
// How strong the light of the glow is right at the disc, from 0 to 1.
uniform float uSunHalo;
// How much of each color is missing between the rays.
uniform float uSunShade[3];
// Three angles for the rays and two for the shimmer, wrapped to one turn on the processor.
uniform float uSunPhases[5];

vec2 placeOf(vec2 uv) {
    return (uv - 0.5) * (uAspect < 1.0 ? vec2(1.0, 1.0 / uAspect) : vec2(uAspect, 1.0));
}

// A place as seen from the sun, with the direction away from its edge as y.
vec2 seenFromSun(vec2 place) {
    vec2 d = place - vec2(uSunDisc[0], uSunDisc[1]);
    return vec2(d.x * uSunUp[1] - d.y * uSunUp[0], d.x * uSunUp[0] + d.y * uSunUp[1]);
}

float pulse() {
    return min(0.16 * uLevel + 0.2 * uBeat, 0.6);
}

// The radius of the disc, which swells a little with the pulse.
float discRadius() {
    return uSunDisc[2] * (1.0 + 0.15 * pulse() * uSunLight);
}

vec3 skyStop(int index) {
    return vec3(uSunSky[3 * index], uSunSky[3 * index + 1], uSunSky[3 * index + 2]);
}

// The sky at `p`, seen from the sun. The glow gathers its light at the sun, in exchange for its own.
vec3 skyAt(vec2 p) {
    float fraction = min(length(p) * uSunGather / uSunGlowRadius, 1.0);
    vec3 color = mix(skyStop(0), skyStop(1), clamp(fraction / 0.3, 0.0, 1.0));
    color = mix(color, skyStop(2), clamp((fraction - 0.3) / 0.35, 0.0, 1.0));
    return mix(color, skyStop(3), clamp((fraction - 0.65) / 0.35, 0.0, 1.0));
}

// Hot air bends the light beside the disc: waves that rise and move the place, never the brightness.
vec2 shimmered(vec2 p) {
    float reach = uSunShimmer * 0.035 * uSunDisc[2] * exp(-6.0 * max(length(p) - uSunDisc[2], 0.0));
    float x = sin(p.y * 44.0 - uSunPhases[3]) + 0.6 * sin(p.y * 71.0 + p.x * 23.0 - uSunPhases[4]);
    float y = sin(p.x * 37.0 + p.y * 29.0 - uSunPhases[4]);
    return p + reach * vec2(x, 0.6 * y);
}

// Beams all around the sun, made of whole waves per turn, so that no seam shows. A beam takes on a little of the brightest
// sky, and between the beams it gets darker, which also shows on a sky that is bright all over.
vec3 withRays(vec3 color, vec2 p) {
    if (uSunRays <= 0.0) return color;
    // The angle from straight up. It is undefined in the very center, where the disc covers it.
    float angle = atan(p.x, p.y + 1e-6);
    float wide = sin(angle * 7.0 + uSunPhases[0]);
    float waves = 0.5 * wide + 0.3 * sin(angle * 13.0 - uSunPhases[1]) + 0.2 * sin(angle * 23.0 + uSunPhases[2]);
    float ray = smoothstep(-0.8, 0.8, waves);
    float strength = uSunRays * (1.0 - smoothstep(0.0, 1.0 + 0.4 * wide, max(length(p) - uSunDisc[2], 0.0)));
    color = mix(color, skyStop(0), 0.35 * strength * (1.0 + pulse()) * ray);
    return color * (1.0 - 0.32 * strength * (1.0 - ray) * vec3(uSunShade[0], uSunShade[1], uSunShade[2]));
}

// The glow and the disc, both in the color of the sun, which is the brightest one of the picture.
vec3 withSun(vec3 color, vec2 p) {
    vec3 sun = vec3(uSunColor[0], uSunColor[1], uSunColor[2]);
    float radius = discRadius();
    float fromCenter = length(p);
    float strength = mix(uSunHalo, 1.0, pulse());
    float halo = strength * uSunLight * exp(-max(fromCenter - radius, 0.0) / (0.04 + 0.07 * uSunGlow + 0.3 * pulse()));
    float disc = clamp((radius - fromCenter) / max((0.15 + 0.45 * uSunGlow) * radius, 1e-4), 0.0, 1.0);
    return mix(mix(color, sun, halo), sun, disc);
}

"""

    private const val PICTURE = """vec3 effect(vec2 uv) {
    vec2 p = seenFromSun(placeOf(uv));
    return withSun(withRays(skyAt(p), p), shimmered(p));
}
"""

    /** The same with the land in front. A phone lying flat has no horizon, so the land fades away there. */
    private const val PICTURE_WITH_LAND = """
vec3 effect(vec2 uv) {
    vec2 place = placeOf(uv);
    landPixel = 0.75 * abs(dFdy(place.y));
    vec2 p = seenFromSun(place);
    vec3 color = withSun(withRays(skyAt(p), p), shimmered(p));
    if (uLandShow <= 0.0) return color;
    return mix(color, land(vec2(p.x, p.y + uLandSun), color), uLandShow);
}
"""

    override val source = LAYERS + PICTURE

    /** The program with [land] in front of the sun. */
    private fun sourceWith(land: LandscapeScene) = LAYERS + LANDSCAPE_GLSL + land.glsl + PICTURE_WITH_LAND

    override fun scene(light: ScreenLight, seed: Int): EffectScene = Scene(light)

    private class Scene(light: ScreenLight) : EffectScene {
        private val sun = ExtendedSunScene(light)
        private val phases = FloatArray(ExtendedSunScene.PHASE_COUNT)
        private val land = sun.land

        override val ownSource = land?.let(::sourceWith)

        /** Where the land is in its motion at the last picture, how far that is from the plain course of the time, and when. */
        private var drift = LandscapeLight.STILL_DRIFT.toDouble()
        private var driftOffset = 0.0
        private var driftMillis = 0L
        private val landSize = FloatArray(2)

        /** The sun of the last picture, kept while nothing moves it: the sunrise goes on far less often than pictures. */
        private var shown: ExtendedSunFrame? = null
        private var progress = 0f
        private var aspect = 0f
        private var flatness = 0f
        private var quarterTurns = 0f

        override fun write(frame: EffectFrame, uniforms: UniformWriter) {
            val current = sunAt(frame)
            sun.phasesAt(frame.timeMillis, phases)
            uniforms.floats("uSunDisc", current.sun)
            uniforms.floats("uSunUp", current.up)
            uniforms.float("uSunGlowRadius", current.glowRadius)
            uniforms.floats("uSunSky", current.sky)
            uniforms.floats("uSunColor", current.sunColor)
            uniforms.float("uSunLight", current.light)
            uniforms.float("uSunRays", sun.rays)
            uniforms.float("uSunShimmer", sun.shimmer)
            uniforms.float("uSunGlow", sun.glow)
            uniforms.float("uSunGather", current.gather)
            uniforms.float("uSunHalo", sun.haloStrength)
            uniforms.floats("uSunShade", sun.shade)
            uniforms.floats("uSunPhases", phases)
            if (land != null) writeLand(land, current, frame, uniforms)
        }

        private fun writeLand(land: LandscapeScene, sun: ExtendedSunFrame, frame: EffectFrame, uniforms: UniformWriter) {
            // Animations are switched off: the still picture of the simple sun.
            val motion = if (frame.timeMillis == 0L) 0f else land.motion
            driftMillis = frame.timeMillis
            drift = if (motion == 0f) LandscapeLight.STILL_DRIFT.toDouble() else driftAt(land, frame.timeMillis, driftOffset)
            landSize[0] = sun.width
            landSize[1] = sun.height
            uniforms.floats("uLandSize", landSize)
            uniforms.float("uLandSun", sun.sunHeight)
            uniforms.float("uLandHorizon", land.heightShare * sun.height)
            uniforms.float("uLandShow", 1f - frame.flatness)
            uniforms.float("uLandHaze", land.haze)
            uniforms.float("uLandSoft", land.soft)
            uniforms.float("uLandMotion", motion)
            uniforms.float("uLandDrift", drift.toFloat())
        }

        private fun driftAt(land: LandscapeScene, millis: Long, offset: Double): Double =
            (millis / 1000.0 * land.driftPerSecond + offset).mod(LandscapeScene.DRIFT_LOOP)

        /** The pace follows from the setting, so a changed one would jump to another place: go on from the last picture. */
        override fun continueFrom(previous: EffectScene) {
            if (land == null || previous !is Scene || previous.driftMillis == 0L) return
            driftOffset = previous.drift - driftAt(land, previous.driftMillis, 0.0)
        }

        private fun sunAt(frame: EffectFrame): ExtendedSunFrame {
            shown?.let {
                if (progress == frame.progress && aspect == frame.aspect && flatness == frame.flatness &&
                    quarterTurns == frame.quarterTurns
                ) {
                    return it
                }
            }
            progress = frame.progress
            aspect = frame.aspect
            flatness = frame.flatness
            quarterTurns = frame.quarterTurns
            return sun.frameAt(progress, aspect, flatness, quarterTurns).also { shown = it }
        }
    }
}
