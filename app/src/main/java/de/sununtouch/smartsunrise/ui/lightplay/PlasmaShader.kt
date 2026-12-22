package de.sununtouch.smartsunrise.ui.lightplay

import de.sununtouch.smartsunrise.domain.PlasmaWaves
import de.sununtouch.smartsunrise.domain.ScreenLight
import kotlin.math.PI

/**
 * The extended plasma: the clouds of `PlasmaScene`, swirled into each other by moving the place each pixel takes its color
 * from. The waves, their motion and the colors are those of the simple plasma, so without swirl and pulse both show the
 * same picture. `PlasmaScene` computes it for stills: change both together.
 */
internal object PlasmaShader : EffectShader {

    override val source = """
// How far the waves run along the short side of the screen, in radians.
uniform float uPlasmaScale;
// 1 or -1: the direction of the diagonal wave.
uniform float uPlasmaDiagonal;
uniform float uPlasmaSwirl;
// Where each wave is, wrapped to one turn on the processor, so that the sines stay exact on long runs.
uniform float uPlasmaPhases[6];

vec3 effect(vec2 uv) {
    vec2 size = uPlasmaScale * (uAspect < 1.0 ? vec2(1.0, 1.0 / uAspect) : vec2(uAspect, 1.0));
    // From the top like the picture of the simple plasma.
    vec2 q = vec2(uv.x, 1.0 - uv.y) * size;
    vec2 center = size * 0.5 * (1.0 + vec2(sin(uPlasmaPhases[0]), sin(uPlasmaPhases[1])));
    // The swirl: three layers of sine waves move the place, finer and weaker from one to the next.
    float frequency = 0.6;
    for (int i = 0; i < 3; i++) {
        float reach = uPlasmaSwirl * 1.1 / frequency;
        q += reach * sin(q.yx * frequency + vec2(uPlasmaPhases[i], uPlasmaPhases[i + 2]));
        frequency *= 1.8;
    }
    float diagonal = uPlasmaDiagonal > 0.0 ? q.x + q.y : size.x - q.x + q.y;
    float sum = sin(q.y * 0.9 + uPlasmaPhases[3]) + sin(q.x + uPlasmaPhases[2]) + sin(diagonal * 0.6 - uPlasmaPhases[4])
        + sin(distance(q, center) * 0.8 - uPlasmaPhases[5]);
    float wave = clamp((sum / 4.0 * 1.6 + 1.0) / 2.0, 0.0, 1.0);
    // The pulse lifts the waves towards their crests, never above: the crest is the brightest color at any time.
    wave += min(0.16 * uLevel + 0.2 * uBeat, 0.6) * (1.0 - wave);
    // The colors of WavePalette.
    vec3 color = mix(uStartColor, uEndColor, clamp(wave + uProgress * 1.7 - 1.0, 0.0, 1.0));
    return color * uProgress * (0.45 + 0.55 * wave);
}
"""

    override fun scene(light: ScreenLight, seed: Int): EffectScene = Scene(light, seed)

    private class Scene(light: ScreenLight, seed: Int) : EffectScene {
        private val waves = PlasmaWaves(light, seed)
        private val swirl = light.extendedEffects.plasmaSwirlPercent / 100f
        private val phases = FloatArray(PlasmaWaves.PHASE_COUNT)

        override fun write(frame: EffectFrame, uniforms: UniformWriter) {
            val loopPhase = waves.loopPhase(frame.timeMillis)
            for (index in phases.indices) phases[index] = waves.phase(index, loopPhase) % TWO_PI
            uniforms.float("uPlasmaScale", waves.radiansPerShortSide)
            uniforms.float("uPlasmaDiagonal", waves.diagonalSign.toFloat())
            uniforms.float("uPlasmaSwirl", swirl)
            uniforms.floats("uPlasmaPhases", phases)
        }
    }

    private const val TWO_PI = (2 * PI).toFloat()
}
