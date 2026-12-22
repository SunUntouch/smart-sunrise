package de.sununtouch.smartsunrise.ui.lightplay

import android.opengl.GLSurfaceView
import de.sununtouch.smartsunrise.data.AppLog
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay

/**
 * The EGL setup of the light play, made so that a driver without a fitting configuration or context can never take
 * the app down, and with it the sound of the alarm.
 *
 * GLSurfaceView sets up EGL on its own GL thread, outside the renderer, and throws there when that fails ("No configs
 * match", "createContext failed"): an uncaught exception on that thread would end the whole process. So the first call
 * on that thread, [chooseConfig], gives the thread a handler of its own for uncaught exceptions ([guard]): the failure
 * is reported, the GL thread ends, and the screen shows a simple effect. GLSurfaceView copes with a GL thread that has
 * ended, as it waits for it only while it still runs. The chooser and the factory themselves never throw: they report
 * a failure and return null or no context, which GLSurfaceView then turns into the exception that the handler takes.
 *
 * Not covered: eglGetDisplay and eglInitialize, which GLSurfaceView calls before [chooseConfig]. They fail only where
 * no OpenGL works at all, which the check for OpenGL ES 3.0 in [LightPlaySupport] rules out beforehand.
 *
 * @param onFailure Called with the cause, on the GL thread, at most once per failure.
 */
internal class SafeEgl(private val onFailure: (Throwable) -> Unit) :
    GLSurfaceView.EGLConfigChooser,
    GLSurfaceView.EGLContextFactory {

    /** Picks an RGB 888 configuration for OpenGL ES 3 without depth, or null after reporting that there is none. */
    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig? {
        guard(Thread.currentThread())
        return try {
            val count = IntArray(1)
            if (!egl.eglChooseConfig(display, CONFIG_SPEC, null, 0, count) || count[0] <= 0) {
                return null.also { fail(IllegalStateException("No EGL configuration for OpenGL ES 3")) }
            }
            val configs = arrayOfNulls<EGLConfig>(count[0])
            if (!egl.eglChooseConfig(display, CONFIG_SPEC, configs, configs.size, count)) {
                return null.also { fail(IllegalStateException("eglChooseConfig failed: 0x${egl.eglGetError().toString(16)}")) }
            }
            val value = IntArray(1)
            pickConfig(configs.take(count[0]).filterNotNull()) { config, attribute ->
                if (egl.eglGetConfigAttrib(display, config, attribute, value)) value[0] else -1
            } ?: null.also { fail(IllegalStateException("No usable EGL configuration")) }
        } catch (e: RuntimeException) {
            null.also { fail(e) }
        }
    }

    /** Creates an OpenGL ES 3 context, or reports why not and returns [EGL10.EGL_NO_CONTEXT]. */
    override fun createContext(egl: EGL10, display: EGLDisplay, config: EGLConfig?): EGLContext {
        // Without a configuration the failure is reported already.
        if (config == null) return EGL10.EGL_NO_CONTEXT
        val context = try {
            egl.eglCreateContext(display, config, EGL10.EGL_NO_CONTEXT, CONTEXT_SPEC)
        } catch (e: RuntimeException) {
            fail(e)
            return EGL10.EGL_NO_CONTEXT
        }
        if (context == null || context == EGL10.EGL_NO_CONTEXT) {
            fail(IllegalStateException("eglCreateContext failed: 0x${egl.eglGetError().toString(16)}"))
            return EGL10.EGL_NO_CONTEXT
        }
        return context
    }

    /** Gives the context back; a failure only goes to the log, as the context is no longer used anyway. */
    override fun destroyContext(egl: EGL10, display: EGLDisplay, context: EGLContext) {
        val destroyed = try {
            egl.eglDestroyContext(display, context)
        } catch (e: RuntimeException) {
            AppLog.w(TAG, "eglDestroyContext threw", e)
            true
        }
        if (!destroyed) AppLog.w(TAG, "eglDestroyContext failed: 0x${egl.eglGetError().toString(16)}")
    }

    /**
     * Gives [thread] a handler for uncaught exceptions that reports them and lets only that thread end, instead of the
     * default one that ends the process.
     */
    fun guard(thread: Thread) {
        if (thread.uncaughtExceptionHandler is Guard) return
        thread.uncaughtExceptionHandler = Guard()
    }

    private fun fail(error: Throwable) {
        if (failed) return
        failed = true
        onFailure(error)
    }

    @Volatile
    private var failed = false

    private inner class Guard : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, error: Throwable) {
            AppLog.e(TAG, "The GL thread ended: ${thread.name}", error)
            fail(error)
        }
    }

    internal companion object {
        private const val TAG = "LightPlay"

        /** EGL_RENDERABLE_TYPE bit of OpenGL ES 3 (EGL_KHR_create_context). */
        private const val EGL_OPENGL_ES3_BIT = 0x40
        private const val EGL_CONTEXT_CLIENT_VERSION = 0x3098
        private const val GLES_VERSION = 3

        private val CONFIG_SPEC = intArrayOf(
            EGL10.EGL_RED_SIZE, 8,
            EGL10.EGL_GREEN_SIZE, 8,
            EGL10.EGL_BLUE_SIZE, 8,
            EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
            EGL10.EGL_NONE,
        )
        private val CONTEXT_SPEC = intArrayOf(EGL_CONTEXT_CLIENT_VERSION, GLES_VERSION, EGL10.EGL_NONE)
        /** The format wanted exactly: a deeper one would only cost memory and bandwidth for nothing. */
        val EXACT = listOf(
            EGL10.EGL_RED_SIZE to 8,
            EGL10.EGL_GREEN_SIZE to 8,
            EGL10.EGL_BLUE_SIZE to 8,
            EGL10.EGL_ALPHA_SIZE to 0,
            EGL10.EGL_DEPTH_SIZE to 0,
            EGL10.EGL_STENCIL_SIZE to 0,
        )
    }
}

/**
 * The configuration to draw with among [found]: the first one with the exact wanted format (RGB 888, no alpha, depth
 * or stencil), else the first one at all, else null.
 *
 * @param value Reads an attribute of a configuration, -1 if it cannot be read.
 */
internal fun <C : Any> pickConfig(found: List<C>, value: (C, Int) -> Int): C? =
    found.firstOrNull { config -> SafeEgl.EXACT.all { (attribute, wanted) -> value(config, attribute) == wanted } }
        ?: found.firstOrNull()
