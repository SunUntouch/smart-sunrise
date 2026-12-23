package de.sununtouch.smartsunrise.ui.lightplay

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import de.sununtouch.smartsunrise.domain.LightPlayStyle
import de.sununtouch.smartsunrise.domain.ShaderTuning
import de.sununtouch.smartsunrise.domain.SoundPulse
import de.sununtouch.smartsunrise.domain.SunriseEffect
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * What the renderer draws, set from the main thread.
 *
 * @property effect The extended effect.
 * @property scene The settings of an effect with an [EffectShader], null for the light play.
 * @property style The style of the light play; [LightPlayStyle.LAYERED] keeps three feedback pictures.
 * @property startColor The first color of the alarm as red, green and blue from 0 to 1.
 * @property endColor The second color, the first one again if the alarm does not fade between them.
 * @property moves False for a still picture, while animations are switched off in the system.
 * @property pulseAmplitude The factor on the pulse of the sound, 0 for none.
 * @property framesPerSecond The planned frame rate, for the length of the first step.
 */
internal class LightPlayLook(
    val effect: SunriseEffect,
    val scene: EffectScene?,
    val style: LightPlayStyle,
    val startColor: FloatArray,
    val endColor: FloatArray,
    val moves: Boolean,
    val pulseAmplitude: Float,
    val framesPerSecond: Int,
)

/**
 * Draws the extended effects: the light play (smart-sunrise#104) with its feedback, and each effect with an [EffectShader]
 * in one pass straight to the screen (smart-sunrise#114), or in two where it has a [SmoothedSource] (smart-sunrise#128).
 *
 * Each style of the light play keeps a feedback pair of textures that take turns: one holds the
 * newest step of the light, the other the one before; a step reads the newest and overwrites the older one. The
 * layered style keeps three pairs, one per single style, each drawn by the program of that style. Then the newest
 * pictures go to the screen with the sky and the sun. A still picture draws one frame straight to the screen instead.
 *
 * Every style and every other effect has a program of its own, built when it is first needed (see [EffectPrograms]). One
 * that fails to compile ends in [onFailure] with an [EffectShaderException], and only its effect is not drawn any more, so
 * that the screen falls back to its simple variant. Any other failure stops the drawing for good.
 *
 * All callbacks run on the GL thread of the [GLSurfaceView]. Every resource belongs to the EGL context: the view
 * destroys it on pause and when it leaves the window, which frees the textures with it, and [onSurfaceCreated] builds
 * everything anew. A failure of the graphics driver ends in [onFailure] instead of a crash of the alarm.
 *
 * @param onFailure Called on the GL thread when an effect or all of them cannot be drawn, once for each.
 */
internal class LightPlayRenderer(private val onFailure: (Throwable) -> Unit) : GLSurfaceView.Renderer {

    /** How far the sunrise has come, from 0 to 1. */
    @Volatile
    var progress = 0f

    /** How flat the phone lies and how far the effect is turned, see [EffectFrame]. */
    @Volatile
    var flatness = 0f

    @Volatile
    var quarterTurns = 0f

    /** What to draw; null draws black. */
    @Volatile
    var look: LightPlayLook? = null

    /** The sound to pulse with, or null for none. */
    @Volatile
    var pulse: SoundPulse? = null

    private val startNanos = System.nanoTime()
    /** When the last step was drawn, 0 before the first one. */
    private var lastStepNanos = 0L
    private var failures = DrawingFailures()

    /** The programs built so far in this context. */
    private val programs = EffectPrograms { source -> GlProgram(GlPrograms.build(LightPlayShaders.VERTEX, source)) }

    /** Used again for every picture. */
    private val frame = EffectFrame()

    /** The scene of the last picture, whose motion a new one goes on with. */
    private var drawnScene: EffectScene? = null

    /** Two textures and framebuffers per layer, as many layers as [allocatedLayers]. */
    private val textures = IntArray(2 * MAX_LAYERS)
    private val framebuffers = IntArray(2 * MAX_LAYERS)
    private var allocatedLayers = 0
    private var allocatedFormat = 0
    private var needsClear = false

    /** Per layer, which of its two textures holds the newest step. */
    private val newest = IntArray(MAX_LAYERS)
    private var width = 0
    private var height = 0

    override fun onSurfaceCreated(unused: GL10?, config: EGLConfig?) = guarded {
        // A new context: everything of the old one is gone with it.
        allocatedLayers = 0
        lastStepNanos = 0L
        programs.clear()
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_DITHER)
    }

    override fun onSurfaceChanged(unused: GL10?, width: Int, height: Int) = guarded {
        this.width = width
        this.height = height
        // The size changed: the pictures are made anew at the next moving frame.
        releaseTargets()
    }

    override fun onDrawFrame(unused: GL10?) {
        val current = look
        if (current == null || failures.affect(current.effect) || width == 0 || height == 0) {
            // A failed picture may have left a framebuffer of its own bound.
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glClearColor(0f, 0f, 0f, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            return
        }
        guarded {
            val now = System.nanoTime()
            when {
                current.scene != null -> drawEffect(current, current.scene, now)
                current.moves -> drawMoving(current, now)
                else -> drawStill(current)
            }
        }
    }

    /** The scene program of [style], built on first use. */
    private fun scene(style: LightPlayStyle): GlProgram =
        programs.of(SunriseEffect.LIGHT_PLAY, style) { LightPlayShaders.scene(style) }

    /** One picture of an effect with an [EffectShader]. */
    private fun drawEffect(current: LightPlayLook, scene: EffectScene, now: Long) {
        // The light play may come back: its trails start anew then.
        lastStepNanos = 0L
        val smoothed = if (current.moves) EffectShader.of(current.effect)?.smoothed else null
        if (smoothed != null) {
            drawSmoothed(current, scene, smoothed, now)
            return
        }
        releaseTargets()
        val ownSource = scene.ownSource
        val program = programs.of(current.effect, ownSource ?: current.effect) {
            EffectShader.program(ownSource ?: requireNotNull(EffectShader.of(current.effect)).source)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glUseProgram(program.id)
        setShared(program.shared, current, if (current.moves) time(now) else 0f, step = 1f, now = now.takeIf { current.moves })
        prepareFrame(current, scene)
        scene.write(frame, program)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }

    /** One moving picture mixed with the one before, which the feedback pair keeps, and then its colors on the screen. */
    private fun drawSmoothed(current: LightPlayLook, scene: EffectScene, source: SmoothedSource, now: Long) {
        val hasKept = allocatedLayers == 1 && allocatedFormat == KEPT_FORMAT
        if (!hasKept) allocateTargets(1, KEPT_FORMAT)
        prepareFrame(current, scene)
        frame.hasKept = hasKept
        GLES30.glViewport(0, 0, width, height)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)

        val step = programs.of(current.effect, current.effect to STEP_KEY) { EffectShader.stepProgram(source) }
        val target = 1 - newest[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffers[target])
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[newest[0]])
        GLES30.glUseProgram(step.id)
        setShared(step.shared, current, time(now), step = 1f, now = now)
        GLES30.glUniform1i(step.shared.kept, 0)
        scene.writeStep(frame, step)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        newest[0] = target

        val show = programs.of(current.effect, current.effect to PRESENT_KEY) { EffectShader.showProgram(source) }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[target])
        GLES30.glUseProgram(show.id)
        setShared(show.shared, current, time(now), step = 1f, now = now)
        GLES30.glUniform1i(show.shared.kept, 0)
        scene.write(frame, show)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }

    /** Fills [frame] for the next picture, and lets [scene] go on where the one before it was. */
    private fun prepareFrame(current: LightPlayLook, scene: EffectScene) {
        frame.timeMillis = if (current.moves) System.currentTimeMillis() else 0L
        frame.progress = progress.coerceIn(0f, 1f)
        frame.aspect = width.toFloat() / height
        frame.flatness = flatness
        frame.quarterTurns = quarterTurns
        if (scene !== drawnScene) {
            drawnScene?.let(scene::continueFrom)
            drawnScene = scene
        }
    }

    private fun drawMoving(current: LightPlayLook, now: Long) {
        val styles = LightPlayShaders.layers(current.style)
        val layers = styles.size
        if (allocatedLayers != layers || allocatedFormat != GLES30.GL_RGBA8) allocateTargets(layers, GLES30.GL_RGBA8)
        // After a still, the trails start from black instead of from the light of long ago.
        if (needsClear) clearTargets()
        val step = ShaderTuning.stepLength(if (lastStepNanos == 0L) 0L else now - lastStepNanos, current.framesPerSecond)
        lastStepNanos = now
        val seconds = time(now)

        // One step per layer: the warped newest picture plus new light, into the older texture of its pair.
        GLES30.glViewport(0, 0, width, height)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        for (layer in styles.indices) {
            val program = scene(styles[layer])
            val scene = program.shared
            GLES30.glUseProgram(program.id)
            val target = 1 - newest[layer]
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffers[2 * layer + target])
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[2 * layer + newest[layer]])
            setShared(scene, current, seconds, step, now)
            GLES30.glUniform1i(scene.previous, 0)
            GLES30.glUniform1f(scene.feedback, 1f)
            GLES30.glUniform1f(scene.final, 0f)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
            newest[layer] = target
        }

        // To the screen, with the sky and the sun disc.
        val presentProgram = programs.of(SunriseEffect.LIGHT_PLAY, PRESENT_KEY) { LightPlayShaders.PRESENT }
        val present = presentProgram.shared
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glUseProgram(presentProgram.id)
        setShared(present, current, seconds, step, now)
        for (layer in 0 until MAX_LAYERS) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + layer)
            // Unused samplers get the first layer, so every sampler has a valid texture.
            val shown = if (layer < layers) layer else 0
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[2 * shown + newest[shown]])
        }
        GLES30.glUniform1i(present.texture0, 0)
        GLES30.glUniform1i(present.texture1, 1)
        GLES30.glUniform1i(present.texture2, 2)
        GLES30.glUniform1i(present.layers, layers)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    /** One frame without feedback and without time, so that only the sunrise changes it. */
    private fun drawStill(current: LightPlayLook) {
        lastStepNanos = 0L
        needsClear = true
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        val program = scene(current.style)
        val scene = program.shared
        GLES30.glUseProgram(program.id)
        setShared(scene, current, seconds = 0f, step = 1f, now = null)
        GLES30.glUniform1f(scene.feedback, 0f)
        GLES30.glUniform1f(scene.final, 1f)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }

    /** Seconds since the start, wrapped so that the float keeps its precision on long runs. */
    private fun time(now: Long): Float = ((now - startNanos) / NANOS_PER_SECOND % TIME_WRAP_SECONDS).toFloat()

    /** The uniforms all programs share. [now] null means no pulse. */
    private fun setShared(uniforms: Uniforms, current: LightPlayLook, seconds: Float, step: Float, now: Long?) {
        val sound = if (now != null && current.pulseAmplitude > 0f) pulse else null
        val beat = if (sound != null && now != null) sound.beatAt(now) * current.pulseAmplitude else 0f
        val level = if (sound != null && now != null) sound.levelAt(now) * current.pulseAmplitude else 0f
        GLES30.glUniform1f(uniforms.time, seconds)
        GLES30.glUniform1f(uniforms.progress, progress.coerceIn(0f, 1f))
        GLES30.glUniform1f(uniforms.aspect, width.toFloat() / height)
        GLES30.glUniform1f(uniforms.beat, beat)
        GLES30.glUniform1f(uniforms.level, level)
        GLES30.glUniform3fv(uniforms.startColor, 1, current.startColor, 0)
        GLES30.glUniform3fv(uniforms.endColor, 1, current.endColor, 0)
        GLES30.glUniform1f(uniforms.step, step)
    }

    /** Creates the textures of [layers] feedback pairs in [format] at the size of the surface, cleared to black. */
    private fun allocateTargets(layers: Int, format: Int) {
        releaseTargets()
        val count = 2 * layers
        GLES30.glGenTextures(count, textures, 0)
        GLES30.glGenFramebuffers(count, framebuffers, 0)
        for (index in 0 until count) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[index])
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, format, width, height)
            // Linear filtering gives the smooth sub-pixel warp.
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffers[index])
            GLES30.glFramebufferTexture2D(
                GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, textures[index], 0,
            )
            val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
            check(status == GLES30.GL_FRAMEBUFFER_COMPLETE) { "framebuffer $index incomplete: 0x${status.toString(16)}" }
        }
        allocatedLayers = layers
        allocatedFormat = format
        clearTargets()
    }

    /** Gives the textures back, for a new size or a style with another number of layers. */
    private fun releaseTargets() {
        if (allocatedLayers == 0) return
        GLES30.glDeleteFramebuffers(2 * allocatedLayers, framebuffers, 0)
        GLES30.glDeleteTextures(2 * allocatedLayers, textures, 0)
        allocatedLayers = 0
    }

    /** Clears all textures to black. */
    private fun clearTargets() {
        needsClear = false
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        for (index in 0 until 2 * allocatedLayers) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffers[index])
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        newest.fill(0)
    }

    /** Runs [block]; a failure stops the drawing of its effect or of all for good and is handed on once. */
    private inline fun guarded(block: () -> Unit) {
        if (failures.all) return
        try {
            block()
        } catch (e: RuntimeException) {
            failures = failures.with(e)
            onFailure(e)
        }
    }

    private companion object {
        const val NANOS_PER_SECOND = 1e9
        const val TIME_WRAP_SECONDS = 3600.0

        /** The layered style keeps one feedback pair per single style. */
        const val MAX_LAYERS = 3

        /** The key of the program that puts the light play on the screen, beside those of its styles. */
        const val PRESENT_KEY = "present"

        /** With [PRESENT_KEY] the keys of the two programs of a [SmoothedSource], beside its effect. */
        const val STEP_KEY = "step"

        /** 10 bits, as 8 would leave visible steps after mixing many pictures. Every OpenGL ES 3.0 device can draw to it. */
        const val KEPT_FORMAT = GLES30.GL_RGB10_A2
    }
}

/**
 * A built program with the locations of its uniforms, looked up once instead of every frame.
 *
 * @property shared The uniforms of the light play and of [LightPlayShaders.HEADER].
 */
private class GlProgram(val id: Int) : UniformWriter {
    val shared = Uniforms.of(id)
    private val own = HashMap<String, Int>()

    override fun float(name: String, value: Float) = GLES30.glUniform1f(at(name), value)

    override fun floats(name: String, values: FloatArray) = GLES30.glUniform1fv(at(name), values.size, values, 0)

    override fun vectors(name: String, values: FloatArray) = GLES30.glUniform4fv(at(name), values.size / 4, values, 0)

    private fun at(name: String): Int = own.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }
}

/** The locations of the shared uniforms in a program; -1 where the program has none. */
private data class Uniforms(
    val time: Int = -1,
    val progress: Int = -1,
    val aspect: Int = -1,
    val beat: Int = -1,
    val level: Int = -1,
    val startColor: Int = -1,
    val endColor: Int = -1,
    val step: Int = -1,
    val previous: Int = -1,
    val feedback: Int = -1,
    val final: Int = -1,
    val texture0: Int = -1,
    val texture1: Int = -1,
    val texture2: Int = -1,
    val layers: Int = -1,
    val kept: Int = -1,
) {
    companion object {
        fun of(program: Int): Uniforms {
            fun at(name: String) = GLES30.glGetUniformLocation(program, name)
            return Uniforms(
                time = at("uTime"), progress = at("uProgress"), aspect = at("uAspect"), beat = at("uBeat"),
                level = at("uLevel"), startColor = at("uStartColor"), endColor = at("uEndColor"),
                step = at("uStep"), previous = at("uPrev"), feedback = at("uFeedback"), final = at("uFinal"),
                texture0 = at("uTex0"), texture1 = at("uTex1"), texture2 = at("uTex2"), layers = at("uLayers"),
                kept = at("uKept"),
            )
        }
    }
}

/** Compiling and linking with the error log in the exception, so that a shader mistake shows in the log at once. */
internal object GlPrograms {

    /** Builds a program from a vertex and a fragment shader source. */
    fun build(vertexSource: String, fragmentSource: String): Int {
        val vertex = shader(GLES30.GL_VERTEX_SHADER, vertexSource)
        val fragment = shader(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vertex)
        GLES30.glAttachShader(program, fragment)
        GLES30.glLinkProgram(program)
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        check(status[0] == GLES30.GL_TRUE) { "link failed: ${GLES30.glGetProgramInfoLog(program)}" }
        // The program keeps the compiled code; the shader objects are no longer needed.
        GLES30.glDeleteShader(vertex)
        GLES30.glDeleteShader(fragment)
        return program
    }

    private fun shader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GLES30.GL_TRUE) { "compile failed: ${GLES30.glGetShaderInfoLog(shader)}" }
        return shader
    }
}
