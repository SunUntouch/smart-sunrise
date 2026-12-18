package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class WorldClockTest {
    private val berlinNoon = ZonedDateTime.of(2026, 11, 2, 12, 0, 30, 0, ZoneId.of("Europe/Berlin"))

    @Test
    fun `shows time and difference of a zone ahead`() {
        val tokyo = WorldClock.timeAt("Asia/Tokyo", berlinNoon)

        assertEquals(LocalTime.of(20, 0), tokyo.time)
        assertEquals(0, tokyo.dayDifference)
        assertEquals(8 * 60, tokyo.minutesFromHere)
    }

    @Test
    fun `half hour zones and day changes work in both directions`() {
        val lateEvening = berlinNoon.withHour(23)
        val india = WorldClock.timeAt("Asia/Kolkata", lateEvening)
        assertEquals(LocalTime.of(3, 30), india.time)
        assertEquals(1, india.dayDifference)
        assertEquals(4 * 60 + 30, india.minutesFromHere)

        val earlyMorning = berlinNoon.withHour(1)
        val newYork = WorldClock.timeAt("America/New_York", earlyMorning)
        assertEquals(LocalTime.of(19, 0), newYork.time)
        assertEquals(-1, newYork.dayDifference)
        assertEquals(-6 * 60, newYork.minutesFromHere)
    }

    @Test
    fun `offers places and names their city`() {
        val zones = WorldClock.selectableZones()

        assertTrue("Europe/Berlin" in zones)
        assertFalse("US/Pacific" in zones)
        assertFalse("UTC" in zones)
        assertEquals("New York", WorldClock.cityOf("America/New_York"))
        assertEquals("Ushuaia", WorldClock.cityOf("America/Argentina/Ushuaia"))
    }

    @Test
    fun `saved zones keep their order without unknown ones and duplicates`() {
        val saved = listOf("Asia/Tokyo", "Mars/Olympus", "Europe/Paris", "Asia/Tokyo")

        assertEquals(listOf("Asia/Tokyo", "Europe/Paris"), WorldClock.knownZones(saved))
    }

    @Test
    fun `clock colors survive as text and broken entries are skipped`() {
        val colors = mapOf("Asia/Tokyo" to -16711936, "America/New_York" to 255)

        assertEquals(colors, WorldClock.colorsFromText(WorldClock.colorsToText(colors)))
        assertEquals(mapOf("Asia/Tokyo" to 1), WorldClock.colorsFromText("Asia/Tokyo=1,Europe/Paris=x,nonsense"))
        assertEquals(emptyMap<String, Int>(), WorldClock.colorsFromText(null))
    }

    @Test
    fun `hands point to the time`() {
        assertEquals(0f to 0f, WorldClock.handAngles(0, 0))
        assertEquals(90f to 0f, WorldClock.handAngles(15, 0))
        assertEquals(195f to 180f, WorldClock.handAngles(6, 30))
    }

    @Test
    fun `clock faces survive as text and broken entries are skipped`() {
        val dials = mapOf("Asia/Tokyo" to WorldClockDial.NUMBERS, "Europe/Paris" to WorldClockDial.PLAIN)

        assertEquals(dials, WorldClock.dialsFromText(WorldClock.dialsToText(dials)))
        assertEquals(emptyMap<String, WorldClockDial>(), WorldClock.dialsFromText("MARKS,Asia/Tokyo=x"))
    }
}
