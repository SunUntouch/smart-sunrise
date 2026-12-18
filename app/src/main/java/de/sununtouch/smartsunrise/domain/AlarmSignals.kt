package de.sununtouch.smartsunrise.domain

import kotlin.math.ln
import kotlin.math.sqrt

/** Turns the volume settings into what a player needs. */
object VolumeCurve {
    private const val MAX_PERCENT = 100.0

    /**
     * Converts a perceived volume in percent into a logarithmic player gain in the range 0.0..1.0.
     * Hearing is logarithmic, so a linear gain would sound loud almost right from the start.
     */
    fun gain(percent: Double): Float {
        if (percent >= MAX_PERCENT) return 1f
        if (percent <= 0) return 0f
        return (1 - ln(MAX_PERCENT - percent) / ln(MAX_PERCENT)).toFloat()
    }

    /** Returns the gain [elapsedMillis] after the sound started, for the fade-in of [sound]. */
    fun gainAt(sound: AlarmSound, elapsedMillis: Long): Float {
        val target = sound.volumePercent.toDouble()
        if (!sound.fadeInEnabled || sound.fadeInSeconds == 0) return gain(target)

        val fraction = (elapsedMillis / (sound.fadeInSeconds * 1000.0)).coerceIn(0.0, 1.0)
        return gain(target * fraction)
    }
}

/** Turns the vibration strength into a waveform. */
object VibrationPattern {
    /**
     * Returns the repeating waveform timings in milliseconds: delay, vibrate, pause. A higher strength
     * vibrates longer with shorter pauses, which also works on devices without amplitude control.
     */
    fun timings(strengthPercent: Int): LongArray = longArrayOf(
        0,
        8L * strengthPercent + 350,
        4000L / sqrt(strengthPercent + 1.0).toLong(),
    )

    /** Returns the amplitudes matching [timings], for devices that can vary their vibration force. */
    fun amplitudes(strengthPercent: Int): IntArray =
        intArrayOf(0, amplitude(strengthPercent), 0)

    /** Returns the vibration force in the range 1..255. Zero would mean no vibration at all. */
    fun amplitude(strengthPercent: Int): Int =
        (strengthPercent * MAX_AMPLITUDE / 100).coerceIn(1, MAX_AMPLITUDE)

    private const val MAX_AMPLITUDE = 255
}
