package de.sununtouch.smartsunrise.ui.lightplay

import android.app.ActivityManager
import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.sununtouch.smartsunrise.alarm.PlayingSounds
import de.sununtouch.smartsunrise.alarm.SoundEnvelopes
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.ShaderTuning
import de.sununtouch.smartsunrise.domain.SoundPulse
import de.sununtouch.smartsunrise.domain.SunriseEffect

/**
 * Whether this device can show the extended effects: they need OpenGL ES 3.0, which nearly every device from Android 8
 * on has, and a driver that compiled their shaders. Where it cannot, [shownLight] puts a simple effect in their place.
 */
internal object LightPlaySupport {
    private const val GLES_3_0 = 0x30000
    private const val TAG = "LightPlay"

    /**
     * What failed so far in this process; it falls back from then on, in the editor preview and the alarm alike. An
     * effect whose shaders do not compile falls back alone, a failure of the driver itself takes all with it. It is not
     * reset per screen: what failed once would likely fail again, and at the alarm a dark start before the fallback is
     * worse than the simple effect right away. Read in composition.
     */
    private var failures by mutableStateOf(DrawingFailures())

    /** Whether [effect] can be drawn here, which a simple one always can. */
    fun isAvailable(context: Context, effect: SunriseEffect): Boolean {
        if (!effect.isExtended) return true
        if (failures.affect(effect)) return false
        val activityManager = context.getSystemService(ActivityManager::class.java) ?: return false
        return activityManager.deviceConfigurationInfo.reqGlEsVersion >= GLES_3_0
    }

    /** Called on the main thread when drawing failed, so that the screen switches to the fallback. */
    fun reportFailure(error: Throwable) {
        val failed = if (error is EffectShaderException) "${error.effect}" else "No extended effect"
        AppLog.e(TAG, "$failed cannot be drawn, showing the simple variant instead", error)
        failures = failures.with(error)
    }

    /** [light] as it can be shown: with the simple variant of its effect if that is not [available]. */
    fun shownLight(light: ScreenLight, available: Boolean): ScreenLight =
        if (available) light else light.copy(effect = light.effect.fallback)
}

/**
 * The view that draws the extended effects. It asks for a frame at the frame rate of the alarm instead of once per display
 * refresh, as the renderer only draws when asked, and lets the display enlarge a small surface (see
 * [ShaderTuning.pictureSize]), which costs nothing. Both halve the power against a full-size picture at the display
 * rate many times over (measured in smart-sunrise#104).
 *
 * The owner calls [resume] and [pause] with the lifecycle; while paused, or once off the window, nothing is drawn and
 * the graphics context with all its memory is given back.
 */
internal class LightPlaySurface(context: Context) : GLSurfaceView(context) {

    /** Called on the main thread when an effect or all of them cannot be drawn. */
    var onFailure: (Throwable) -> Unit = {}

    /**
     * Not View.post: a view that is off the window keeps such a task until it is attached again, which may be never,
     * and the screen would stay black instead of falling back.
     */
    private val mainThread = Handler(Looper.getMainLooper())
    private val renderer = LightPlayRenderer(::reportFromGlThread)
    private val egl = SafeEgl(::reportFromGlThread)

    /** Reads how far the sunrise has come, on the main thread before every frame. */
    var progress: () -> Float = { 0f }

    /** Read like [progress]: how flat the phone lies and how far the effect is turned, see [EffectFrame]. */
    var flatness: () -> Float = { 0f }
    var quarterTurns: () -> Float = { 0f }

    /** Whether the light pulses with the sound of the alarm that plays. */
    var pulses = false

    private var moves = true
    private var framesPerSecond = ShaderTuning.DEFAULT_FRAMES_PER_SECOND
    private var sizedFor = ScreenLight()
    private var isResumed = false
    private var isPacing = false
    private var syncedSound: PlayingSounds.Playing? = null
    private var lastSyncNanos = 0L

    private val pacer = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isPacing) return
            renderer.progress = progress()
            renderer.flatness = flatness()
            renderer.quarterTurns = quarterTurns()
            renderer.pulse = if (pulses && moves) currentPulse(System.nanoTime()) else null
            requestRender()
            val delay = if (moves) {
                ShaderTuning.frameDelayMillis(framesPerSecond, refreshRate())
            } else {
                ShaderTuning.STILL_FRAME_MILLIS
            }
            Choreographer.getInstance().postFrameCallbackDelayed(this, delay)
        }
    }

    init {
        // Our own EGL setup, which reports a failure instead of throwing on the GL thread.
        setEGLConfigChooser(egl)
        setEGLContextFactory(egl)
        setRenderer(renderer)
        // Draws only the frames the pacer asks for.
        renderMode = RENDERMODE_WHEN_DIRTY
        holder.addCallback(RateHint())
        addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) applyFixedSize()
        }
    }

    /**
     * Sets what to draw: the effect, colors, pulse, size and frame rate of [light], moving or as a still. [seed] chooses
     * the pattern of an effect that has one.
     */
    fun setLook(light: ScreenLight, seed: Int, moves: Boolean) {
        val end = if (light.fadeBetweenColors) light.endColor else light.startColor
        val rate = ShaderTuning.frameRateOrDefault(light.lightPlayFramesPerSecond)
        renderer.look = LightPlayLook(
            effect = light.effect,
            scene = EffectShader.of(light.effect)?.scene(light, seed),
            style = light.lightPlayStyle,
            startColor = rgb(light.startColor),
            endColor = rgb(end),
            moves = moves,
            pulseAmplitude = light.lightPlayPulse.amplitude,
            framesPerSecond = rate,
        )
        val before = sizedFor
        sizedFor = light
        if (ShaderTuning.pictureSize(width, height, before) != ShaderTuning.pictureSize(width, height, light)) applyFixedSize()
        if (this.moves != moves || framesPerSecond != rate) {
            this.moves = moves
            framesPerSecond = rate
            applyRateHint()
            restartPacing()
        }
    }

    /** Starts drawing, with the lifecycle of the screen. */
    fun resume() {
        if (isResumed) return
        isResumed = true
        onResume()
        restartPacing()
    }

    /** Stops drawing and gives the graphics context back, with the lifecycle of the screen. */
    fun pause() {
        if (!isResumed) return
        isResumed = false
        stopPacing()
        onPause()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        restartPacing()
    }

    override fun onDetachedFromWindow() {
        stopPacing()
        super.onDetachedFromWindow()
    }

    private fun restartPacing() {
        stopPacing()
        if (!isResumed || !isAttachedToWindow) return
        isPacing = true
        Choreographer.getInstance().postFrameCallback(pacer)
    }

    private fun stopPacing() {
        isPacing = false
        Choreographer.getInstance().removeFrameCallback(pacer)
        renderer.pulse = null
        syncedSound = null
    }

    /**
     * The pulse of the sound that plays, aligned with its playback position again when the sound changes and every
     * [ShaderTuning.PULSE_SYNC_MILLIS], as the player runs on its own clock. A sound whose loudness is not worked out
     * yet is started on, and pulses once it is there. A failed try also waits that long, as asking the player for its
     * position is a call to another process.
     */
    private fun currentPulse(now: Long): SoundPulse? {
        val playing = PlayingSounds.newest() ?: return null.also { syncedSound = null }
        if (playing === syncedSound && now - lastSyncNanos < ShaderTuning.PULSE_SYNC_MILLIS * NANOS_PER_MILLI) {
            return renderer.pulse
        }
        syncedSound = playing
        lastSyncNanos = now
        val envelope = SoundEnvelopes.get(playing.uri) ?: return null.also { SoundEnvelopes.prepare(context, playing.uri) }
        val position = playing.positionMillis() ?: return null
        return SoundPulse.at(envelope, position, now)
    }

    private fun reportFromGlThread(error: Throwable) {
        mainThread.post { onFailure(error) }
    }

    /** Lets the surface itself have the small size; the display compositor enlarges it to the view. */
    private fun applyFixedSize() {
        if (width <= 0 || height <= 0) return
        val (pictureWidth, pictureHeight) = ShaderTuning.pictureSize(width, height, sizedFor)
        holder.setFixedSize(pictureWidth, pictureHeight)
    }

    private fun refreshRate(): Float = display?.refreshRate ?: 0f

    /**
     * Tells the display the frame rate of this surface (Android 11+), so that a 120 Hz panel may run slower while the
     * light is in front, which saves power in the display itself.
     */
    private fun applyRateHint() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val surface = holder.surface ?: return
        if (!surface.isValid) return
        val rate = if (moves) framesPerSecond.toFloat() else 0f
        try {
            surface.setFrameRate(rate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
        } catch (e: IllegalStateException) {
            // Only a hint; a surface that is going away refuses it.
            AppLog.w(TAG, "No frame rate hint", e)
        }
    }

    private inner class RateHint : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) = applyRateHint()
        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = applyRateHint()
        override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
    }

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L
        const val TAG = "LightPlay"

        fun rgb(argb: Int) = floatArrayOf(
            ((argb shr 16) and 0xFF) / 255f,
            ((argb shr 8) and 0xFF) / 255f,
            (argb and 0xFF) / 255f,
        )
    }
}
