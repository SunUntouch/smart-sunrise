package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant

class WorldMapTest {

    @Test
    fun `the corners of the map are the date line and the cut off latitudes`() {
        assertEquals(0f, WorldMap.x(-180.0), 0.0001f)
        assertEquals(0.5f, WorldMap.x(0.0), 0.0001f)
        assertEquals(0f, WorldMap.y(WorldMap.TOP), 0.0001f)
        assertEquals(1f, WorldMap.y(WorldMap.BOTTOM), 0.0001f)
        assertEquals(52.5, WorldMap.latitudeAt(WorldMap.y(52.5)), 0.0001)
    }

    @Test
    fun `it is day below the sun, night on the other side, and dusk in between`() {
        val sun = SunPosition.Point(latitude = 10.0, longitude = 20.0)

        assertEquals(0f, WorldMap.darkness(10.0, 20.0, sun), 0f)
        assertEquals(1f, WorldMap.darkness(-10.0, -160.0, sun), 0f)
        // A quarter of the world away from the sun at the equator, it is only just below the horizon.
        val dusk = WorldMap.darkness(0.0, 20.0 + 95, sun)
        assertTrue(dusk > 0f && dusk < 1f)
    }

    @Test
    fun `at noon in Berlin in summer it is day there and night in New Zealand`() {
        val sun = SunPosition.subsolarPoint(Instant.parse("2026-06-21T11:00:00Z"))

        assertEquals(0f, WorldMap.darkness(52.5, 13.4, sun), 0f)
        assertEquals(1f, WorldMap.darkness(-41.3, 174.8, sun), 0f)
    }

    @Test
    fun `the grid goes row by row from the top left`() {
        val sun = SunPosition.Point(latitude = 0.0, longitude = -179.0)
        val grid = WorldMap.darknessGrid(columns = 4, rows = 2, sun)

        assertEquals(8, grid.size)
        // The first column lies near the sun, the third on the other side of the world.
        assertEquals(0f, grid[0], 0f)
        assertEquals(1f, grid[2], 0f)
    }

    @Test
    fun `a label goes right of its dot, and the next one moves where there is room`() {
        val dots = listOf(WorldMap.Offset(100f, 100f), WorldMap.Offset(100f, 104f))
        val sizes = listOf(WorldMap.Offset(60f, 20f), WorldMap.Offset(60f, 20f))
        val boxes = WorldMap.placeLabels(dots, sizes, width = 400f, height = 200f, gap = 6f)

        assertEquals(WorldMap.LabelBox(106f, 90f, 60f, 20f), boxes[0])
        assertTrue(!boxes[1].overlaps(boxes[0]))
        assertTrue(boxes.all { it.isInside(400f, 200f) })
    }

    @Test
    fun `a label near the right edge goes to the left of its dot`() {
        val boxes = WorldMap.placeLabels(
            dots = listOf(WorldMap.Offset(390f, 100f)),
            sizes = listOf(WorldMap.Offset(60f, 20f)),
            width = 400f,
            height = 200f,
            gap = 6f,
        )

        assertEquals(324f, boxes[0].left, 0.001f)
    }

    @Test
    fun `the land is read, and broken lines and comments are left out`() {
        val land = WorldMap.parseLand("# comment\n1,2 3,4 5,6\nbroken line\n1,2 3\n\n7,8 9,10 11,12 13,14\n")

        assertEquals(2, land.size)
        assertEquals(8, land[1].size)
    }

    @Test
    fun `the bundled land has all its coasts`() {
        val land = WorldMap.parseLand(File("src/main/res/raw/world_land.txt").readText())

        assertEquals(128, land.size)
        assertTrue(land.all { ring -> ring.indices.step(2).all { ring[it] in -180f..180f && ring[it + 1] in -90f..90f } })
    }
}
