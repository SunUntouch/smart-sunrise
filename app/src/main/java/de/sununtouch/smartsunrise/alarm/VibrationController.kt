package de.sununtouch.smartsunrise.alarm

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import de.sununtouch.smartsunrise.domain.VibrationPattern

private const val TICK_MILLIS = 80L
private const val TAG = "VibrationController"

/** Vibrates for an alarm, and gives a short tick as feedback where a strength can be set. */
class VibrationController(context: Context) {

    private var lastTickAt = 0L

    private val vibrator: Vibrator by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
    }

    /**
     * Repeats until [stop], with the strength as amplitude if the phone can do that, and otherwise as length. A failure is
     * only logged, as it must not keep the alarm from ringing (smart-sunrise#152).
     */
    fun start(strengthPercent: Int) {
        shielded(TAG, "Could not vibrate") {
            val timings = VibrationPattern.timings(strengthPercent)
            val effect = if (vibrator.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(timings, VibrationPattern.amplitudes(strengthPercent), 0)
            } else {
                VibrationEffect.createWaveform(timings, 0)
            }
            vibrate(effect)
        }
    }

    /** Plays a single pulse the way the alarm would, to give feedback while adjusting the strength. */
    fun preview(strengthPercent: Int) {
        val pulseMillis = VibrationPattern.timings(strengthPercent)[1]
        val amplitude = if (vibrator.hasAmplitudeControl()) {
            VibrationPattern.amplitude(strengthPercent)
        } else {
            VibrationEffect.DEFAULT_AMPLITUDE
        }
        vibrate(VibrationEffect.createOneShot(pulseMillis, amplitude))
    }

    /**
     * Plays a short tick in the given strength, for feedback while a slider is moving. Slider events
     * arrive much faster than a vibrator can follow, so ticks closer together than their own length
     * are dropped.
     */
    fun tick(strengthPercent: Int) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastTickAt < TICK_MILLIS) return
        lastTickAt = now

        val amplitude = if (vibrator.hasAmplitudeControl()) {
            VibrationPattern.amplitude(strengthPercent)
        } else {
            VibrationEffect.DEFAULT_AMPLITUDE
        }
        vibrate(VibrationEffect.createOneShot(TICK_MILLIS, amplitude))
    }

    /** Safe to call at any time, also when it does not vibrate. */
    fun stop() {
        shielded(TAG, "Could not stop the vibration") { vibrator.cancel() }
    }

    private fun vibrate(effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, attributes)
        }
    }
}
