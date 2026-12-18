package de.sununtouch.smartsunrise.domain

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** The screen edges, in the order of the clockwise quarter turns that bring content to them. */
enum class ScreenEdge(val quarterTurns: Int) {
    BOTTOM(0),
    LEFT(1),
    TOP(2),
    RIGHT(3),
}

/**
 * How the phone lies.
 *
 * @property edge The edge pointing down. While the phone is flat it is the last one known.
 * @property isFlat Whether no edge points down, for example on a nightstand.
 */
data class DevicePose(
    val edge: ScreenEdge = ScreenEdge.BOTTOM,
    val isFlat: Boolean = false,
)

/**
 * Finds the pose from accelerometer readings, which show gravity along the axes of the device: x to
 * the right, y to the top and z out of the screen. An axis pointing up reads positive.
 *
 * A new pose only applies after it was stable for [stableMillis], so that a bump against the
 * nightstand does not move the sun. Different limits for entering and leaving the flat pose keep a
 * phone lying right at the limit from going back and forth.
 */
class HorizonTracker(private val stableMillis: Long = DEFAULT_STABLE_MILLIS) {

    var pose = DevicePose()
        private set

    private var hasReading = false
    private var candidate = pose
    private var candidateSince = 0L

    /** Takes a reading and returns the current pose. */
    fun update(x: Float, y: Float, z: Float, nowMillis: Long): DevicePose {
        val measured = measure(x, y, z)
        if (!hasReading) {
            // The very first reading applies right away, as there is nothing to keep steady yet.
            hasReading = true
            pose = measured
            candidate = measured
            candidateSince = nowMillis
            return pose
        }

        if (measured != candidate) {
            candidate = measured
            candidateSince = nowMillis
        }
        if (nowMillis - candidateSince >= stableMillis) pose = candidate
        return pose
    }

    private fun measure(x: Float, y: Float, z: Float): DevicePose {
        val tiltDegrees = Math.toDegrees(atan2(hypot(x, y).toDouble(), abs(z).toDouble()))
        val flatLimit = if (pose.isFlat) LEAVE_FLAT_DEGREES else ENTER_FLAT_DEGREES
        if (tiltDegrees < flatLimit) return pose.copy(isFlat = true)

        val edge = when {
            abs(y) >= abs(x) -> if (y >= 0) ScreenEdge.BOTTOM else ScreenEdge.TOP
            x > 0 -> ScreenEdge.LEFT
            else -> ScreenEdge.RIGHT
        }
        return DevicePose(edge, isFlat = false)
    }

    private companion object {
        const val DEFAULT_STABLE_MILLIS = 1_500L
        const val ENTER_FLAT_DEGREES = 10.0
        const val LEAVE_FLAT_DEGREES = 20.0
    }
}
