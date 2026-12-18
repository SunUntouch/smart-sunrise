package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class AutoLightTest {

    @Test
    fun `the sun stands high at noon in summer and deep below the horizon at midnight in winter`() {
        // Berlin, midsummer, around the solar noon: about 61 degrees.
        assertEquals(61.0, SunPosition.elevation(52.52, 13.40, Instant.parse("2026-06-21T11:10:00Z")), 1.0)
        // Berlin, midwinter, midnight: about 61 degrees below the horizon.
        assertEquals(-61.0, SunPosition.elevation(52.52, 13.40, Instant.parse("2026-12-20T23:10:00Z")), 1.0)
    }

    @Test
    fun `the sun rises in Berlin at the time of the almanac`() {
        // The sunrise in Berlin on 2026-11-03 is at about 07:12 local time, 06:12 UTC.
        assertTrue(SunPosition.elevation(52.52, 13.40, Instant.parse("2026-11-03T05:55:00Z")) < -0.83)
        assertTrue(SunPosition.elevation(52.52, 13.40, Instant.parse("2026-11-03T06:30:00Z")) > -0.83)
    }

    @Test
    fun `the sun stands over the equator at the equinox and moves west`() {
        val noon = SunPosition.subsolarPoint(Instant.parse("2026-03-20T12:00:00Z"))
        assertEquals(0.0, noon.latitude, 1.0)
        assertEquals(0.0, noon.longitude, 3.0)

        val evening = SunPosition.subsolarPoint(Instant.parse("2026-03-20T18:00:00Z"))
        assertEquals(-90.0, evening.longitude, 3.0)
    }

    @Test
    fun `the places of the zones are read, and broken lines are left out`() {
        val places = ZonePlaces.parse("Europe/Berlin 52.50 13.37\nbroken\nAmerica/New_York 40.71 -74.01\n")

        assertEquals(SunPosition.Point(52.50, 13.37), places["Europe/Berlin"])
        assertEquals(2, places.size)
    }

    @Test
    fun `switching on starts from dusky and the sun by the time zone, whatever was stored`() {
        val stored = AutoLight(level = AutoLightLevel.VERY_BRIGHT, fallback = AutoLightFallback.LIGHT)

        assertEquals(AutoLight(enabled = true, level = AutoLightLevel.DIM, fallback = AutoLightFallback.TIME_ZONE), stored.switchedOn())
        assertFalse(AutoLight().enabled)
    }

    @Test
    fun `a room counts as bright only after it stayed bright for a while`() {
        val judge = BrightRoomJudge(AutoLightLevel.BRIGHT, holdMillis = 20_000)

        assertEquals(false, judge.judge(lux = 20f, isCovered = false, now = 0))
        assertEquals(false, judge.judge(lux = 300f, isCovered = false, now = 1_000))
        assertEquals(false, judge.judge(lux = 300f, isCovered = false, now = 15_000))
        assertEquals(true, judge.judge(lux = 300f, isCovered = false, now = 21_000))
    }

    @Test
    fun `a short flash does not count, as the time starts again in the dark`() {
        val judge = BrightRoomJudge(AutoLightLevel.BRIGHT, holdMillis = 20_000)

        judge.judge(lux = 900f, isCovered = false, now = 0)
        assertFalse(judge.judge(lux = 10f, isCovered = false, now = 5_000)!!)
        assertFalse(judge.judge(lux = 900f, isCovered = false, now = 21_000)!!)
    }

    @Test
    fun `a covered dark sensor or none at all is no answer`() {
        val judge = BrightRoomJudge(AutoLightLevel.DIM)

        assertNull(judge.judge(lux = 2f, isCovered = true, now = 0))
        assertNull(judge.judge(lux = null, isCovered = false, now = 0))
    }

    @Test
    fun `light counts even with something near, as a covered sensor sees none`() {
        val judge = BrightRoomJudge(AutoLightLevel.BRIGHT, holdMillis = 20_000)

        assertEquals(false, judge.judge(lux = 3000f, isCovered = true, now = 0))
        assertEquals(true, judge.judge(lux = 3000f, isCovered = true, now = 20_000))
    }
}
