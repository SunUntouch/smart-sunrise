package de.sununtouch.smartsunrise.ui.lightplay

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import de.sununtouch.smartsunrise.domain.ShaderTuning
import de.sununtouch.smartsunrise.domain.SoundPulse
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * What the renderer draws, set from the main thread.
 *
 * @property styleIndex The index of the [de.sununtouch.smartsunrise.domain.LightPlayStyle] for the shader.
 * @property startColor The first color of the alarm as red, green and blue from 0 to 1.
 * @property endColor The second color, the first one again if the alarm does not fade between them.
 * @property moves False for a still picture, while animations are switched off in the system.
 */
internal class LightPlayLook(
    val styleIndex: Int,
    val startColor: FloatArray,
    val endColor: FloatArray,
    val moves: Boolean,
)

/**
 * Draws the light play (smart-sunrise#104). Two textures take turns: one holds the newest step of the light, the other
 * the one before; a step reads the newest and overwrites the older one, then the newest goes to the screen with the
 * sky and the sun. A still picture draws one frame straight to the screen instead.
 *
 * All callbacks run on the GL thread of the [GLSurfaceView]. Every resource belongs to the EGL context: the view
 * destroys it on pause and when it leaves the window, which frees the textures with it, and [onSurfaceCreated] builds
 * everything anew. A failure of the graphics driver ends in [onFailure] instead of a crash of the alarm.
 *
 * @param onFailure Called once, on the GL thread, when the light play cannot be drawn.
 */
internal class LightPlayRenderer(private val onFailure: (Throwable) -> Unit) : GLSurfaceView.Renderer {

    /** How far the sunrise has come, from 0 to 1. */
    @Volatile
    var progress = 0f

    /** What to draw; null draws black. */
    @Volatile
    var look: LightPlayLook? = null

    /** The sound to pulse with, or null for none. */
    @Volatile
    var pulse: SoundPulse? = null

    private val startNanos = System.nanoTime()
    private var lastStepNanos: Long? = null
    private var failed = false

    private var sceneProgram = 0
    private var presentProgram = 0
    private var scene = Uniforms()
    private var present = Uniforms()
    private val textures = IntArray(2)
    private val framebuffers = IntArray(2)
    private var hasTargets = false
    private var needsClear = false

    /** Index of the texture that holds the newest step. */
    private var newest = 0
    private var width = 0
    private var height = 0

    override fun onSurfaceCreated(unused: GL10?, config: EGLConfig?) = guarded {
        // A new context: everything of the old one is gone with it.
        hasTargets = false
        lastStepNanos = null
        sceneProgram = GlPrograms.build(LightPlayShaders.VERTEX, LightPlayShaders.SCENE)
        presentProgram = GlPrograms.build(LightPlayShaders.VERTEX, LightPlayShaders.PRESENT)
        scene = Uniforms.of(sceneProgram)
        present = Uniforms.of(presentProgram)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_DITHER)
    }

    override fun onSurfaceChanged(unused: GL10?, width: Int, height: Int) = guarded {
        this.width = width
        this.height = height
        allocateTargets()
    }

    override fun onDrawFrame(unused: GL10?) {
        val current = look
        if (failed || current == null || width == 0 || height == 0) {
            GLES30.glClearColor(0f, 0f, 0f, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            return
        }
        guarded {
            val now = System.nanoTime()
            if (current.moves) drawMoving(current, now) else drawStill(current)
        }
    }

    private fun drawMoving(current: LightPlayLook, now: Long) {
        // After a still, the trails start from black instead of from the light of long ago.
        if (needsClear) clearTargets()
        val step = ShaderTuning.stepLength(lastStepNanos?.let { now - it })
        lastStepNanos = now
        val seconds = time(now)

        // The step: the warped newest picture plus new light, into the older texture.
        val target = 1 - newest
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffers[target])
        GLES30.glViewport(0, 0, width, height)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[newest])
        GLES30.glUseProgram(sceneProgram)
        setShared(scene, current, seconds, step, now)
        GLES30.glUniform1i(scene.previous, 0)
        GLES30.glUniform1f(scene.feedback, 1f)
        GLES30.glUniform1f(scene.final, 0f)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        newest = target

        // To the screen, with the sky and the sun disc.
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glUseProgram(presentProgram)
        setShared(present, current, seconds, step, now)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[newest])
        GLES30.glUniform1i(present.texture, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }

    /** One frame without feedback and without time, so that only the sunrise changes it. */
    private fun drawStill(current: LightPlayLook) {
        lastStepNanos = null
        needsClear = true
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glUseProgram(sceneProgram)
        setShared(scene, current, seconds = 0f, step = 1f, now = null)
        GLES30.glUniform1f(scene.feedback, 0f)
        GLES30.glUniform1f(scene.final, 1f)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }

    /** Seconds since the start, wrapped so that the float keeps its precision on long runs. */
    private fun time(now: Long): Float = ((now - startNanos) / NANOS_PER_SECOND % TIME_WRAP_SECONDS).toFloat()

    /** The uniforms both programs share. [now] null means no pulse. */
    private fun setShared(uniforms: Uniforms, current: LightPlayLook, seconds: Float, step: Float, now: Long?) {
        val sound = if (now != null) pulse else null
        GLES30.glUniform1f(uniforms.time, seconds)
        GLES30.glUniform1f(uniforms.progress, progress.coerceIn(0f, 1f))
        GLES30.glUniform1f(uniforms.aspect, width.toFloat() / height)
        GLES30.glUniform1f(uniforms.beat, if (sound != null && now != null) sound.beatAt(now) else 0f)
        GLES30.glUniform1f(uniforms.level, if (sound != null && now != null) sound.levelAt(now) else 0f)
        GLES30.glUniform1i(uniforms.preset, current.styleIndex)
        GLES30.glUniform3fv(uniforms.startColor, 1, current.startColor, 0)
        GLES30.glUniform3fv(uniforms.endColor, 1, current.endColor, 0)
        GLES30.glUniform1f(uniforms.step, step)
    }

    /** (Re)creates both textures at the size of the surface and clears them to black. */
    private fun allocateTargets() {
        if (width == 0 || height == 0) return
        if (hasTargets) {
            GLES30.glDeleteFramebuffers(2, framebuffers, 0)
            GLES30.glDeleteTextures(2, textures, 0)
            hasTargets = false
        }
        GLES30.glGenTextures(2, textures, 0)
        GLES30.glGenFramebuffers(2, framebuffers, 0)
        for (index in 0..1) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[index])
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, width, height, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null,
            )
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
        hasTargets = true
        clearTargets()
    }

    /** Clears both textures to black. */
    private fun clearTargets() {
        needsClear = false
        if (!hasTargets) return
        for (index in 0..1) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffers[index])
            GLES30.glClearColor(0f, 0f, 0f, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        newest = 0
    }

    /** Runs [block]; a failure stops the drawing for good and is handed on once. */
    private inline fun guarded(block: () -> Unit) {
        if (failed) return
        try {
            block()
        } catch (e: RuntimeException) {
            failed = true
            onFailure(e)
        }
    }

    private companion object {
        const val NANOS_PER_SECOND = 1e9
        const val TIME_WRAP_SECONDS = 3600.0
    }
}

/** The uniform locations of a program, looked up once instead of every frame; -1 where the program has none. */
private data class Uniforms(
    val time: Int = -1,
    val progress: Int = -1,
    val aspect: Int = -1,
    val beat: Int = -1,
    val level: Int = -1,
    val preset: Int = -1,
    val startColor: Int = -1,
    val endColor: Int = -1,
    val step: Int = -1,
    val previous: Int = -1,
    val feedback: Int = -1,
    val final: Int = -1,
    val texture: Int = -1,
) {
    companion object {
        fun of(program: Int): Uniforms {
            fun at(name: String) = GLES30.glGetUniformLocation(program, name)
            return Uniforms(
                time = at("uTime"), progress = at("uProgress"), aspect = at("uAspect"), beat = at("uBeat"),
                level = at("uLevel"), preset = at("uPreset"), startColor = at("uStartColor"), endColor = at("uEndColor"),
                step = at("uStep"), previous = at("uPrev"), feedback = at("uFeedback"), final = at("uFinal"),
                texture = at("uTex"),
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
