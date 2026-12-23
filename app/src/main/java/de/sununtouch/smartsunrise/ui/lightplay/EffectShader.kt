package de.sununtouch.smartsunrise.ui.lightplay

import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseEffect

/**
 * An extended effect that computes each picture on its own, in one pass straight to the screen (smart-sunrise#114),
 * except for a moving picture with a [smoothed] source.
 * [LightPlayRenderer] draws all of them; the light play has a path of its own there, as it feeds its pictures back.
 *
 * ## The contract
 *
 * [source] is a piece of GLSL ES 3.00 that defines `vec3 effect(vec2 uv)`: the color from 0 to 1 at `uv` (0 to 1 on both
 * axes, y up). It may use the uniforms and helpers of [LightPlayShaders.HEADER], and declares its own uniforms, whose
 * names start with `u` and the name of the effect. Its [scene] sets every one of them for each picture.
 *
 * What has to hold for each effect:
 *
 * - Without the pulse, no picture is brighter than what the simple variant shows at the same progress; the pulse
 *   (`uBeat`, `uLevel`) stays below its brightest color. At `uProgress` 0 it is black.
 * - Motion comes from [EffectFrame.timeMillis], turned into wrapped phases on the processor. `uTime` starts over every hour,
 *   which shows as a jump unless the motion repeats by then.
 * - No `fract(sin(x) * 43758.5)` and no integer hash: both fail on Adreno graphics chips. Use `hash` and `noise`.
 */
internal interface EffectShader {
    /** The GLSL source of `effect` with its uniforms and helpers. */
    val source: String

    /** The two sources of a moving picture that is mixed with the one before, or null where every picture stands alone. */
    val smoothed: SmoothedSource? get() = null

    /** The settings of [light] as this shader needs them. [seed] chooses the pattern, as for the simple variant. */
    fun scene(light: ScreenLight, seed: Int): EffectScene

    companion object {
        /** The shader of [effect], or null for the light play and the simple effects. */
        fun of(effect: SunriseEffect): EffectShader? = when (effect) {
            SunriseEffect.PLASMA_EXTENDED -> PlasmaShader
            SunriseEffect.RISING_SUN_EXTENDED -> ExtendedSunShader
            SunriseEffect.MANDELBROT_EXTENDED -> MandelbrotShader
            SunriseEffect.GRADIENT_EXTENDED -> GradientShader
            SunriseEffect.LIGHT_PLAY,
            SunriseEffect.GRADIENT, SunriseEffect.RISING_SUN, SunriseEffect.PLASMA, SunriseEffect.MANDELBROT,
            -> null
        }

        /** The whole fragment shader around the [source] of an effect. */
        fun program(source: String): String = LightPlayShaders.HEADER + source + MAIN

        /** The whole fragment shader for [SmoothedSource.step]. */
        fun stepProgram(source: SmoothedSource): String = LightPlayShaders.HEADER + KEPT + source.step + STEP_MAIN

        /** The whole fragment shader for [SmoothedSource.show]. */
        fun showProgram(source: SmoothedSource): String = LightPlayShaders.HEADER + KEPT + source.show + MAIN

        // Without the precision, a texture may be read with 8 bits only.
        private const val KEPT = """
uniform highp sampler2D uKept;
"""

        private const val STEP_MAIN = """
in vec2 vUv;
out vec4 outColor;

void main() {
    outColor = vec4(clamp(effectStep(vUv), 0.0, 1.0), 0.0, 0.0, 1.0);
}
"""

        private const val MAIN = """
in vec2 vUv;
out vec4 outColor;

void main() {
    outColor = vec4(clamp(effect(vUv), 0.0, 1.0) + grain(), 1.0);
}
"""
    }
}

/**
 * An effect in two passes for a moving picture (smart-sunrise#128). Both may use what [EffectShader.source] may, and `uKept`,
 * a texture of the size of the picture with 10 bits in its red channel.
 *
 * @property step Defines `float effectStep(vec2 uv)` from 0 to 1, the value to keep; `uKept` holds that of the picture before.
 * @property show Defines `vec3 effect(vec2 uv)`, the color; `uKept` holds the value of this picture.
 */
internal class SmoothedSource(val step: String, val show: String)

/** The settings of one alarm for an [EffectShader]. Made on the main thread, used on the GL thread. */
internal interface EffectScene {
    /**
     * The source for these settings where it is not [EffectShader.source], with the same contract; null where it is. Each one
     * is a program of its own, for a part of the picture that costs nothing while it is not chosen.
     */
    val ownSource: String? get() = null

    /** Sets the uniforms of the effect for the picture [frame]. Called for every picture, so it should not allocate. */
    fun write(frame: EffectFrame, uniforms: UniformWriter)

    /**
     * Sets the uniforms of [SmoothedSource.step] for the picture [frame], called once for each picture. [write] follows with
     * the same frame for [SmoothedSource.show].
     */
    fun writeStep(frame: EffectFrame, uniforms: UniformWriter) = write(frame, uniforms)

    /**
     * Takes over the motion of the scene drawn before this one, for an effect whose motion does not follow from the time
     * alone. Called on the GL thread before the first picture, whenever a setting has changed.
     */
    fun continueFrom(previous: EffectScene) = Unit
}

/**
 * When a picture is drawn, and how the phone lies. Progress and shape are in the shared uniforms as well; they are here for
 * a scene that works something out from them on the processor.
 *
 * @property timeMillis The time of the picture, the clock of the system as for the simple effects; always 0 while
 * animations are switched off, so that only the sunrise changes the picture.
 * @property progress How far the sunrise has come, from 0 to 1.
 * @property aspect Width divided by height of the picture.
 * @property flatness From 0 for a phone standing upright to 1 for one lying flat.
 * @property quarterTurns How far the effect is turned clockwise to the edge pointing down, with values between on the way.
 * @property hasKept Whether the picture before is still there for [EffectScene.writeStep].
 */
internal class EffectFrame(
    var timeMillis: Long = 0L,
    var progress: Float = 0f,
    var aspect: Float = 1f,
    var flatness: Float = 0f,
    var quarterTurns: Float = 0f,
    var hasKept: Boolean = false,
)

/** Sets the uniforms of the program in use by name. A name the program does not have is ignored, as OpenGL does. */
internal interface UniformWriter {
    /** Sets a `float`. */
    fun float(name: String, value: Float)

    /** Sets a `float[]` of the length of [values]. */
    fun floats(name: String, values: FloatArray)

    /** Sets a `vec4[]` with four of the [values] for each element. */
    fun vectors(name: String, values: FloatArray)
}
