package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

class WorldCitiesTest {

    @Test
    fun `a city is saved with its zone, name and place, and a plain zone stays as it was`() {
        val seattle = WorldClock.cityEntry("America/Los_Angeles", "Seattle", 47.61, -122.33)

        assertEquals("America/Los_Angeles", WorldClock.zoneOf(seattle))
        assertEquals("Seattle", WorldClock.customName(seattle))
        assertEquals("Seattle", WorldClock.cityOf(seattle))
        assertEquals(SunPosition.Point(47.61, -122.33), WorldClock.placeOf(seattle))

        assertEquals("Europe/Berlin", WorldClock.zoneOf("Europe/Berlin"))
        assertNull(WorldClock.customName("Europe/Berlin"))
        assertNull(WorldClock.placeOf("Europe/Berlin"))
        assertEquals("New York", WorldClock.cityOf("America/New_York"))
    }

    @Test
    fun `the separators of the settings never get into a saved name`() {
        val entry = WorldClock.cityEntry("Europe/Paris", "A,B=C|D", 1.0, 2.0)

        assertEquals("ABCD", WorldClock.customName(entry))
        assertTrue(',' !in entry && '=' !in entry)
    }

    @Test
    fun `a city clock shows the time of its zone`() {
        val now = ZonedDateTime.of(2026, 11, 3, 12, 0, 0, 0, ZoneId.of("Europe/Berlin"))
        val seattle = WorldClock.cityEntry("America/Los_Angeles", "Seattle", 47.61, -122.33)

        assertEquals(WorldClock.timeAt("America/Los_Angeles", now).time, WorldClock.timeAt(seattle, now).time)
        assertEquals(listOf(seattle), WorldClock.knownZones(listOf(seattle, "Nowhere/Gone|X|1|2"), setOf("America/Los_Angeles")))
    }

    @Test
    fun `cities are read with their zone from the zone line, and unknown zones and broken lines are left out`() {
        val text = "# comment\n@Europe/Madrid Old/Zone\nBarcelona\tES\t0\t41.39\t2.16\t1620343\nGone\tXX\t1\t1\t1\t1\nbroken\n"
        val cities = WorldCities.parse(text, setOf("Europe/Madrid"))

        assertEquals(listOf(City("Barcelona", "ES", "Europe/Madrid", 41.39, 2.16, 1620343)), cities)
    }

    @Test
    fun `searching ignores accents and case`() {
        assertEquals("sao paulo", WorldCities.searchable("São Paulo"))
        assertEquals("munchen", WorldCities.searchable("München"))
    }

    @Test
    fun `soft hyphens of German zone names do not hide a city from the search`() {
        // The German name of Atlantic/Reykjavik as TimeZoneNames gives it, with soft hyphens for breaking lines.
        val zoneName = WorldCities.searchable("Reyk\u00ADja\u00ADvík")

        assertEquals("reykjavik", zoneName)
        assertTrue(WorldCities.searchable("Reykja") in zoneName)
        assertTrue(WorldCities.searchable("kjav") in zoneName)
        assertEquals(0, WorldCities.matchRank(zoneName, "island", WorldCities.searchable("Reykja")))
        assertEquals(2, WorldCities.matchRank(zoneName, "island", WorldCities.searchable("kjav")))
    }

    @Test
    fun `a zone name with soft hyphens and the city of the list are the same place, so it is listed once`() {
        // The world clock dialog leaves out a city of the list whose searchable name and zone equal those of a zone.
        val zone = WorldCities.searchable("Reyk\u00ADja\u00ADvík") to "Atlantic/Reykjavik"
        val listed = WorldCities.searchable("Reykjavík") to "Atlantic/Reykjavik"

        assertEquals(zone, listed)
        assertEquals(1, listOf(zone, listed).distinct().size)
    }

    @Test
    fun `a place is ranked by where the search fits its name, then by its country`() {
        assertEquals(0, WorldCities.matchRank("tokyo", "japan", "tok"))
        assertEquals(1, WorldCities.matchRank("new york", "usa", "york"))
        assertEquals(1, WorldCities.matchRank("'s-hertogenbosch", "netherlands", "hertog"))
        assertEquals(2, WorldCities.matchRank("basingstoke", "uk", "tok"))
        assertEquals(3, WorldCities.matchRank("madrid", "spanien", "spa"))
        assertNull(WorldCities.matchRank("madrid", "spanien", "tok"))
        assertEquals(0, WorldCities.matchRank("madrid", "spanien", ""))
    }

    @Test
    fun `searching Tok finds Tokyo first and not Basingstoke`() {
        // In the order of the dialog: the largest places first, and the names alike in the order of the alphabet.
        val places = listOf("Tokyo", "Basingstoke", "Tokorozawa", "Baytokay", "Little Tokyo", "Tokat")

        val found = WorldCities.byRelevance(places, WorldCities.searchable("Tok"), WorldCities::searchable) { "" }

        assertEquals(listOf("Tokyo", "Tokorozawa", "Tokat", "Little Tokyo", "Basingstoke", "Baytokay"), found)
    }

    @Test
    fun `searching Tok in the bundled list by population finds Tokyo first`() {
        val text = File("src/main/res/raw/world_cities.txt").readText()
        val cities = WorldCities.parse(text, ZoneId.getAvailableZoneIds()).sortedByDescending { it.population }

        val found = WorldCities.byRelevance(cities, "tok", { WorldCities.searchable(it.name) }, { it.country.lowercase() })

        assertEquals("Tokyo", found.first().name)
        assertTrue(found.indexOfFirst { it.name == "Basingstoke" } > found.indexOfFirst { it.name == "Tokat" })
    }

    @Test
    fun `an empty search keeps every place in its order`() {
        val places = listOf("b", "a", "c")

        assertEquals(places, WorldCities.byRelevance(places, "", { it }, { it }))
    }

    @Test
    fun `the bundled list has Seattle and Barcelona in the right zones`() {
        val text = File("src/main/res/raw/world_cities.txt").readText()
        val cities = WorldCities.parse(text, ZoneId.getAvailableZoneIds())

        assertTrue(cities.size > 30_000)
        assertEquals("America/Los_Angeles", cities.first { it.name == "Seattle" }.zone)
        assertEquals("Europe/Madrid", cities.first { it.name == "Barcelona" }.zone)
    }
}
