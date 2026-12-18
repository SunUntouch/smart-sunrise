package de.sununtouch.smartsunrise.domain

import java.time.Duration
import java.time.Instant
import kotlin.math.floor
import kotlin.math.roundToInt

/** The look of the sunrise at one moment. */
data class SunriseFrame(
    val color: Int,
    /** Window brightness in the range 0.0..1.0. */
    val brightness: Float,
)

/** Computes the sunrise from black to its final color and brightness between two moments. */
class SunriseTimeline(
    val light: ScreenLight,
    private val startAt: Instant,
    private val endAt: Instant,
    private val brightnessSteps: Int,
) {
    /** Color and brightness at [now], following the clock so that a restarted run continues at the right place. */
    fun frameAt(now: Instant): SunriseFrame {
        val progress = progressAt(now)
        return SunriseFrame(colorAt(progress), brightnessAt(progress))
    }

    /**
     * Returns how often the picture has to change to look smooth. A long sunrise moves so slowly that
     * a rare update does the same, which saves a lot of power over a long run.
     */
    fun frameIntervalMillis(): Long =
        (Duration.between(startAt, endAt).toMillis() / FRAMES_PER_SUNRISE)
            .coerceIn(SMOOTHEST_FRAME_MILLIS, SLOWEST_FRAME_MILLIS)

    /** Returns how far the sunrise has come, in the range 0.0..1.0. */
    fun progressAt(now: Instant): Double {
        val total = Duration.between(startAt, endAt).toMillis()
        if (total <= 0) return 1.0
        return (Duration.between(startAt, now).toMillis().toDouble() / total).coerceIn(0.0, 1.0)
    }

    /** With two colors, the first half fades from black to the first color and the second half on. */
    private fun colorAt(progress: Double): Int {
        if (!light.fadeBetweenColors) return blend(BLACK, light.startColor, progress)
        return if (progress < 0.5) {
            blend(BLACK, light.startColor, progress * 2)
        } else {
            blend(light.startColor, light.endColor, (progress - 0.5) * 2)
        }
    }

    private fun brightnessAt(progress: Double): Float {
        val steppedProgress = floor(progress * brightnessSteps) / brightnessSteps
        return (steppedProgress * light.brightnessPercent / 100).toFloat()
    }

    /** Blends two ARGB colors channel by channel. Android's own helper would not work in plain JVM tests. */
    private fun blend(from: Int, to: Int, fraction: Double): Int {
        fun channel(shift: Int): Int {
            val start = (from ushr shift) and 0xFF
            val end = (to ushr shift) and 0xFF
            return (start + (end - start) * fraction).roundToInt() shl shift
        }
        return channel(24) or channel(16) or channel(8) or channel(0)
    }

    private companion object {
        const val BLACK = 0xFF000000.toInt()

        /** About one frame for each pixel the sun moves across a phone screen. */
        const val FRAMES_PER_SUNRISE = 2_600L
        const val SMOOTHEST_FRAME_MILLIS = 33L
        const val SLOWEST_FRAME_MILLIS = 1_000L
    }
}
