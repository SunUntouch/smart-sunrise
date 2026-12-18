package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class HorizonTrackerTest {

    private val gravity = 9.81f

    private fun firstPose(x: Float, y: Float, z: Float) = HorizonTracker().update(x, y, z, 0)

    @Test
    fun `upright phone has its bottom edge down`() {
        assertEquals(DevicePose(ScreenEdge.BOTTOM), firstPose(0f, gravity, 0f))
    }

    @Test
    fun `upside down phone has its top edge down`() {
        assertEquals(DevicePose(ScreenEdge.TOP), firstPose(0f, -gravity, 0f))
    }

    @Test
    fun `phone with its right side up has its left edge down`() {
        assertEquals(DevicePose(ScreenEdge.LEFT), firstPose(gravity, 0f, 0f))
    }

    @Test
    fun `phone with its left side up has its right edge down`() {
        assertEquals(DevicePose(ScreenEdge.RIGHT), firstPose(-gravity, 0f, 0f))
    }

    @Test
    fun `phone lying on its back or front is flat`() {
        assertTrue(firstPose(0f, 0f, gravity).isFlat)
        assertTrue(firstPose(0f, 0f, -gravity).isFlat)
    }

    @Test
    fun `flat phone without any reading before uses the bottom edge`() {
        assertEquals(ScreenEdge.BOTTOM, firstPose(0f, 0f, gravity).edge)
    }

    @Test
    fun `new pose applies only after it was stable`() {
        val tracker = HorizonTracker(stableMillis = 3_000)
        tracker.update(0f, gravity, 0f, 0)

        assertEquals(ScreenEdge.BOTTOM, tracker.update(gravity, 0f, 0f, 1_000).edge)
        assertEquals(ScreenEdge.BOTTOM, tracker.update(gravity, 0f, 0f, 3_999).edge)
        assertEquals(ScreenEdge.LEFT, tracker.update(gravity, 0f, 0f, 4_000).edge)
    }

    @Test
    fun `short bump does not change the pose`() {
        val tracker = HorizonTracker(stableMillis = 3_000)
        tracker.update(0f, gravity, 0f, 0)

        tracker.update(gravity, 0f, 0f, 1_000)
        tracker.update(0f, gravity, 0f, 1_500)
        val pose = tracker.update(0f, gravity, 0f, 9_000)

        assertEquals(ScreenEdge.BOTTOM, pose.edge)
    }

    @Test
    fun `flat phone keeps the last edge`() {
        val tracker = HorizonTracker(stableMillis = 1_000)
        tracker.update(gravity, 0f, 0f, 0)

        tracker.update(0f, 0f, gravity, 100)
        val pose = tracker.update(0f, 0f, gravity, 1_100)

        assertEquals(DevicePose(ScreenEdge.LEFT, isFlat = true), pose)
    }

    /** A reading tilted by the given angle from lying flat, towards the bottom edge. */
    private fun HorizonTracker.tilted(degrees: Double, now: Long): DevicePose {
        val radians = Math.toRadians(degrees)
        return update(0f, (gravity * sin(radians)).toFloat(), (gravity * cos(radians)).toFloat(), now)
    }

    @Test
    fun `tilt between the limits keeps the current pose`() {
        val flat = HorizonTracker(stableMillis = 0)
        flat.tilted(5.0, 0)
        assertTrue(flat.tilted(15.0, 100).isFlat)
        assertFalse(flat.tilted(25.0, 200).isFlat)

        val tilted = HorizonTracker(stableMillis = 0)
        tilted.tilted(30.0, 0)
        assertFalse(tilted.tilted(15.0, 100).isFlat)
        assertTrue(tilted.tilted(5.0, 200).isFlat)
    }
}
