package de.sununtouch.smartsunrise.domain

import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * What a saved clock shows at one moment.
 *
 * @property zoneId The saved clock it belongs to, a zone ID or a city of the list, see [WorldClock.cityEntry].
 * @property dayDifference The calendar day there compared to here, from -1 to 1 in practice.
 * @property minutesFromHere How far that clock is ahead of the local time, negative if it is behind.
 */
data class WorldTime(
    val zoneId: String,
    val time: LocalTime,
    val dayDifference: Int,
    val minutesFromHere: Int,
)

/** The logic of the world clock: which zones can be chosen, and how a time there relates to the time here. */
object WorldClock {
    /** The zones that belong to places, leaving out the old aliases such as `US/Pacific` or `Etc/GMT+5`. */
    private val PLACE_REGIONS = setOf(
        "Africa", "America", "Antarctica", "Asia", "Atlantic", "Australia", "Europe", "Indian", "Pacific",
    )

    /** Real places only, as the system also lists administrative zones nobody looks for. */
    fun selectableZones(available: Set<String> = ZoneId.getAvailableZoneIds()): List<String> =
        available.filter { it.substringBefore('/') in PLACE_REGIONS && '/' in it }.sortedBy(::cityOf)

    /** Stores clock colors as text. Zone IDs contain neither of the separators. */
    fun colorsToText(colors: Map<String, Int>): String =
        colors.entries.joinToString(",") { (zone, color) -> "$zone=$color" }

    /** Reads what [colorsToText] wrote, and skips any entry it cannot read. */
    fun colorsFromText(text: String?): Map<String, Int> = text.orEmpty().split(',').mapNotNull { entry ->
        val color = entry.substringAfter('=', "").toIntOrNull() ?: return@mapNotNull null
        entry.substringBefore('=') to color
    }.toMap()

    /** Stores the faces of clock tiles as text, like [colorsToText]. */
    fun dialsToText(dials: Map<String, WorldClockDial>): String =
        dials.entries.joinToString(",") { (zone, dial) -> "$zone=${dial.name}" }

    /** Reads what [dialsToText] wrote, and skips any entry it cannot read. */
    fun dialsFromText(text: String?): Map<String, WorldClockDial> = text.orEmpty().split(',').mapNotNull { entry ->
        val name = entry.substringAfter('=', "")
        val dial = WorldClockDial.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
        entry.substringBefore('=') to dial
    }.toMap()

    /** The angles of the hour and minute hand in degrees, clockwise from twelve o'clock. */
    fun handAngles(hour: Int, minute: Int): Pair<Float, Float> =
        (hour % 12 + minute / 60f) * 30f to minute * 6f

    /**
     * The city of a saved clock: the name of a city from the list, or for a plain zone the city in its ID, in English.
     * The UI prefers a translated name for a zone if there is one.
     */
    fun cityOf(clock: String): String =
        customName(clock) ?: zoneOf(clock).substringAfterLast('/').replace('_', ' ')

    /**
     * A saved clock is a zone ID, or a city of the list as `zone|name|latitude|longitude`. The separator is in no zone ID
     * and in no name of the list, and neither of those has the separators of the other settings.
     */
    fun cityEntry(zone: String, name: String, latitude: Double, longitude: Double): String =
        listOf(zone, name.filterNot { it in RESERVED }, latitude, longitude).joinToString(ENTRY_SEPARATOR)

    /** The zone of a saved clock. */
    fun zoneOf(clock: String): String = clock.substringBefore(ENTRY_SEPARATOR)

    /** The name of a city from the list, or null for a plain zone. */
    fun customName(clock: String): String? =
        clock.split(ENTRY_SEPARATOR).getOrNull(1)?.takeIf { it.isNotBlank() }

    /** Where a city from the list lies, or null for a plain zone, whose place comes from the time zone database. */
    fun placeOf(clock: String): SunPosition.Point? {
        val parts = clock.split(ENTRY_SEPARATOR)
        val latitude = parts.getOrNull(2)?.toDoubleOrNull() ?: return null
        val longitude = parts.getOrNull(3)?.toDoubleOrNull() ?: return null
        return SunPosition.Point(latitude, longitude)
    }

    /** The time of a saved clock, with the difference in days and minutes to [now]. */
    fun timeAt(clock: String, now: ZonedDateTime): WorldTime {
        val there = now.withZoneSameInstant(ZoneId.of(zoneOf(clock)))
        return WorldTime(
            zoneId = clock,
            time = there.toLocalTime().truncatedTo(ChronoUnit.MINUTES),
            dayDifference = ChronoUnit.DAYS.between(now.toLocalDate(), there.toLocalDate()).toInt(),
            minutesFromHere = Duration.between(now.toLocalDateTime(), there.toLocalDateTime()).toMinutes().toInt(),
        )
    }

    /** Drops what the system does not know, as a saved zone can disappear with a system update. */
    fun knownZones(saved: List<String>, available: Set<String> = ZoneId.getAvailableZoneIds()): List<String> =
        saved.filter { zoneOf(it) in available }.distinct()

    private const val ENTRY_SEPARATOR = "|"
    private val RESERVED = setOf('|', ',', '=')
}
