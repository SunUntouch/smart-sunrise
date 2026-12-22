package de.sununtouch.smartsunrise.ui.lightplay

import de.sununtouch.smartsunrise.domain.GradientClouds
import de.sununtouch.smartsunrise.domain.ScreenLight

/**
 * The extended gradient: the colors of `SunriseTimeline` with soft clouds that drift across them. A cloud is a part of the
 * sky where the sunrise has not come as far yet. Without clouds and pulse it shows the same as the simple gradient.
 *
 * The steps between two dark shades are hidden by the `grain` that every effect gets, one shade wide, which is all it
 * takes. Cost per pixel: three calls of `noise` and two sines. `GradientScene` computes the same for stills: change both
 * together.
 */
internal object GradientShader : EffectShader {

    override val source = """
// How much of the sunrise the thickest cloud is behind.
uniform float uGradientDepth;
// 1 when the first half of the sunrise leads to the first color and the second half to the second one, 0 for one color.
uniform float uGradientFade;
// Where each layer of the clouds has drifted to, x and y, wrapped on the processor where the noise repeats.
uniform float uGradientOffsets[6];

vec3 gradient_color(float progress) {
    float first = min(progress * (1.0 + uGradientFade), 1.0);
    float second = uGradientFade * max(progress * 2.0 - 1.0, 0.0);
    return uStartColor * first + (uEndColor - uStartColor) * second;
}

// How thick the clouds are, from 0 to 1.
float gradient_cloud(vec2 uv) {
    vec2 p = uv * (uAspect < 1.0 ? vec2(1.0, 1.0 / uAspect) : vec2(uAspect, 1.0));
    // Bent, so that the grid of the noise does not show, and wider than high.
    vec2 q = (p + 0.1 * sin(p.yx * vec2(3.1, 2.3))) * vec2(1.5, 2.7);
    float sum = 0.0;
    float share = 0.57;
    for (int i = 0; i < 3; i++) {
        sum += share * noise(q + vec2(uGradientOffsets[2 * i], uGradientOffsets[2 * i + 1]));
        q = mat2(0.8, 0.6, -0.6, 0.8) * q * 2.1;
        share *= 0.5;
    }
    return smoothstep(0.25, 0.8, sum);
}

vec3 effect(vec2 uv) {
    vec3 clear = gradient_color(uProgress);
    // The pulse lights the clouds up towards the clear sky, never above it. Where there are none, the sound brings thin
    // ones along, as a clear sky already has its brightest color.
    float depth = max(uGradientDepth, 0.1 * min(uLevel, 1.0));
    if (depth <= 0.0) return clear;
    depth *= 1.0 - min(0.2 * uLevel + 0.3 * uBeat, 0.8);
    // Never brighter than the clear sky, also where the second color is the darker one.
    return min(gradient_color(uProgress * (1.0 - depth * gradient_cloud(uv))), clear);
}
"""

    override fun scene(light: ScreenLight, seed: Int): EffectScene = Scene(light, seed)

    private class Scene(light: ScreenLight, seed: Int) : EffectScene {
        private val clouds = GradientClouds(light, seed)
        private val fade = if (light.fadeBetweenColors) 1f else 0f
        private val offsets = FloatArray(GradientClouds.OFFSET_COUNT)

        override fun write(frame: EffectFrame, uniforms: UniformWriter) {
            clouds.offsetsAt(frame.timeMillis, offsets)
            uniforms.float("uGradientDepth", clouds.depth)
            uniforms.float("uGradientFade", fade)
            uniforms.floats("uGradientOffsets", offsets)
        }
    }
}
