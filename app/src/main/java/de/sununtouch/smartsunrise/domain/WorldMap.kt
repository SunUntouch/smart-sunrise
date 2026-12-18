package de.sununtouch.smartsunrise.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

/**
 * The world map of the world clocks: the land of Natural Earth (public domain) in a plain projection, where longitude
 * and latitude are spread evenly, so that the line between day and night follows straight from the position of the sun.
 * The far north and the south beyond [BOTTOM] are cut off, as no clock lives there and they would take a lot of room.
 */
object WorldMap {
    const val TOP = 84.0
    const val BOTTOM = -58.0

    /** The width divided by the height of the map. */
    const val ASPECT = (360 / (TOP - BOTTOM)).toFloat()

    /** Where night is at its darkest, the sun this far below the horizon, which is the end of the nautical dusk. */
    private const val DARK_DEGREES = -12.0

    /** From 0 at the left edge, the date line in the west, to 1 at the right edge. */
    fun x(longitude: Double): Float = ((longitude + 180) / 360).toFloat()

    /** From 0 at [TOP] to 1 at [BOTTOM], and beyond those for places outside the map. */
    fun y(latitude: Double): Float = ((TOP - latitude) / (TOP - BOTTOM)).toFloat()

    fun latitudeAt(y: Float): Double = TOP - y * (TOP - BOTTOM)

    fun longitudeAt(x: Float): Double = x * 360.0 - 180

    /**
     * How dark it is at a place, from 0 while the sun is up to 1 once it is [DARK_DEGREES] below the horizon, with the
     * dusk in between. [sun] is the point where the sun stands right above.
     */
    fun darkness(latitude: Double, longitude: Double, sun: SunPosition.Point): Float {
        val lat = Math.toRadians(latitude)
        val sunLat = Math.toRadians(sun.latitude)
        val hourAngle = Math.toRadians(longitude - sun.longitude)
        val height = Math.toDegrees(asin(sin(lat) * sin(sunLat) + cos(lat) * cos(sunLat) * cos(hourAngle)))
        return (height / DARK_DEGREES).coerceIn(0.0, 1.0).toFloat()
    }

    /**
     * The darkness of a grid of [columns] by [rows] cells over the map, row by row, for a picture that the screen
     * stretches smoothly over the map.
     */
    fun darknessGrid(columns: Int, rows: Int, sun: SunPosition.Point): FloatArray = FloatArray(columns * rows) { index ->
        val column = index % columns
        val row = index / columns
        darkness(latitudeAt((row + 0.5f) / rows), longitudeAt((column + 0.5f) / columns), sun)
    }

    /**
     * Reads the land, one ring of a coast per line as `longitude,latitude` pairs apart by spaces. Lines starting with
     * `#` and broken ones are left out, so that a damaged file costs a coast, never the screen.
     */
    fun parseLand(text: String): List<FloatArray> = text.lineSequence()
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .mapNotNull { line ->
            val values = line.trim().split(' ').flatMap { it.split(',') }.map { it.toFloatOrNull() ?: return@mapNotNull null }
            values.toFloatArray().takeIf { it.size >= MIN_RING_VALUES && it.size % 2 == 0 }
        }
        .toList()

    /**
     * Places the labels of the marks, each at the first of eight spots around its dot that stays inside the map and
     * covers neither a label placed before nor a dot, starting to the right of the dot. Without a free spot it takes
     * the first one that fits into the map, as a covered label is better than none.
     *
     * @param dots The centers of the dots in pixels.
     * @param sizes The width and height of each label.
     * @param gap The room between a dot and its label, also taken as the size of a dot.
     */
    fun placeLabels(dots: List<Offset>, sizes: List<Offset>, width: Float, height: Float, gap: Float): List<LabelBox> {
        val dotBoxes = dots.map { LabelBox(it.x - gap / 2, it.y - gap / 2, gap, gap) }
        val placed = mutableListOf<LabelBox>()
        dots.forEachIndexed { index, dot ->
            val (w, h) = sizes[index]
            val spots = listOf(
                LabelBox(dot.x + gap, dot.y - h / 2, w, h),
                LabelBox(dot.x - gap - w, dot.y - h / 2, w, h),
                LabelBox(dot.x - w / 2, dot.y - gap - h, w, h),
                LabelBox(dot.x - w / 2, dot.y + gap, w, h),
                LabelBox(dot.x + gap, dot.y - gap - h, w, h),
                LabelBox(dot.x + gap, dot.y + gap, w, h),
                LabelBox(dot.x - gap - w, dot.y - gap - h, w, h),
                LabelBox(dot.x - gap - w, dot.y + gap, w, h),
            ).filter { it.isInside(width, height) }
            val free = spots.firstOrNull { spot -> placed.none(spot::overlaps) && dotBoxes.none(spot::overlaps) }
            placed += free ?: spots.firstOrNull() ?: LabelBox(dot.x + gap, dot.y - h / 2, w, h).clampedInto(width, height)
        }
        return placed
    }

    /** A pair of numbers, such as a point or a width with a height. */
    data class Offset(val x: Float, val y: Float)

    /** Where a label goes, in pixels. */
    data class LabelBox(val left: Float, val top: Float, val width: Float, val height: Float) {
        fun overlaps(other: LabelBox): Boolean = left < other.left + other.width && other.left < left + width &&
            top < other.top + other.height && other.top < top + height

        fun isInside(mapWidth: Float, mapHeight: Float): Boolean =
            left >= 0 && top >= 0 && left + width <= mapWidth && top + height <= mapHeight

        fun clampedInto(mapWidth: Float, mapHeight: Float): LabelBox = copy(
            left = left.coerceIn(0f, (mapWidth - width).coerceAtLeast(0f)),
            top = top.coerceIn(0f, (mapHeight - height).coerceAtLeast(0f)),
        )
    }

    /** Three points at least, each with longitude and latitude. */
    private const val MIN_RING_VALUES = 6
}
