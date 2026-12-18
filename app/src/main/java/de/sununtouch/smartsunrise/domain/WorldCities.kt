package de.sununtouch.smartsunrise.domain

import java.text.Normalizer

/** A city of the bundled list, with its country as a code such as `US`, and the time zone it lives in. */
data class City(
    val name: String,
    val country: String,
    val zone: String,
    val latitude: Double,
    val longitude: Double,
    val population: Long,
) {
    /** How it is saved among the clocks, see [WorldClock.cityEntry]. */
    val entry: String get() = WorldClock.cityEntry(zone, name, latitude, longitude)
}

/**
 * The cities of GeoNames (CC BY 4.0) with more than 15000 people, so that a clock can be found for places that are no
 * city of a time zone, such as Seattle or Barcelona. The file holds a line with all zones after `@`, and then one city
 * per line, apart by tabs: name, country, the number of its zone in that line, latitude, longitude and population.
 */
object WorldCities {
    fun parse(text: String, available: Set<String>): List<City> {
        var zones = emptyList<String>()
        return text.lineSequence().mapNotNull { line ->
            when {
                line.startsWith("#") || line.isBlank() -> null
                line.startsWith("@") -> {
                    zones = line.substring(1).split(' ')
                    null
                }
                else -> parseCity(line, zones, available)
            }
        }.toList()
    }

    /** A broken line, or a city of a zone this phone does not know, is left out. */
    private fun parseCity(line: String, zones: List<String>, available: Set<String>): City? {
        val fields = line.split('\t')
        if (fields.size != FIELDS) return null
        val zone = fields[2].toIntOrNull()?.let(zones::getOrNull)?.takeIf { it in available } ?: return null
        return City(
            name = fields[0],
            country = fields[1],
            zone = zone,
            latitude = fields[3].toDoubleOrNull() ?: return null,
            longitude = fields[4].toDoubleOrNull() ?: return null,
            population = fields[5].toLongOrNull() ?: 0,
        )
    }

    /**
     * For searching without accents and case, so that "sao paulo" finds São Paulo. Soft hyphens are left out too, as
     * the system puts them into some names of zones for breaking lines, such as German "Reyk\u00ADja\u00ADvík".
     */
    fun searchable(text: String): String = if (text.all { it.code < ASCII_END }) {
        // Most names, and far quicker than taking them apart.
        text.lowercase()
    } else {
        Normalizer.normalize(text.replace(SOFT_HYPHEN, ""), Normalizer.Form.NFD).replace(MARKS, "").lowercase()
    }

    /**
     * How well a place fits a search, both as made by [searchable]: 0 when its name starts with it, 1 when a word of
     * the name does, 2 when the name holds it elsewhere, 3 when only its country holds it, and null when nothing does.
     * An empty search fits every place alike.
     */
    fun matchRank(name: String, country: String, query: String): Int? = when {
        query.isEmpty() || name.startsWith(query) -> RANK_START
        name.indexOfWordStart(query) -> RANK_WORD
        query in name -> RANK_INSIDE
        query in country -> RANK_COUNTRY
        else -> null
    }

    /**
     * The places that fit a search, the best fitting first, see [matchRank]. Among places that fit alike, the order of
     * [places] stays, which for the best order is the one by population, so that "Tok" finds Tokyo first.
     */
    fun <T> byRelevance(places: List<T>, query: String, name: (T) -> String, country: (T) -> String): List<T> =
        if (query.isEmpty()) {
            places
        } else {
            places.mapNotNull { place -> matchRank(name(place), country(place), query)?.let { place to it } }
                .sortedBy { it.second }
                .map { it.first }
        }

    private fun String.indexOfWordStart(query: String): Boolean {
        var index = indexOf(query, 1)
        while (index > 0) {
            if (!this[index - 1].isLetterOrDigit()) return true
            index = indexOf(query, index + 1)
        }
        return false
    }

    private const val SOFT_HYPHEN = "\u00AD"
    private const val RANK_START = 0
    private const val RANK_WORD = 1
    private const val RANK_INSIDE = 2
    private const val RANK_COUNTRY = 3
    private val MARKS = Regex("\\p{M}+")
    private const val FIELDS = 6
    private const val ASCII_END = 128
}
