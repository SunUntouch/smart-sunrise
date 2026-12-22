package de.sununtouch.smartsunrise.domain

import de.sununtouch.smartsunrise.domain.landscape.LandscapeScenery

/**
 * The land in front of the rising sun, simple or extended (smart-sunrise#126). The values are stored by name. One that
 * nothing draws yet is not in [AVAILABLE]: the editor does not offer it, and reading it gives [NONE].
 */
enum class Landscape {
    /** Only the sun and the sky, as before there were landscapes. */
    NONE,
    SEA,
    LOW_MOUNTAINS,
    HIGH_MOUNTAINS,
    DESERT,
    FOREST,
    LAKE,
    CITY,
    ;

    companion object {
        /** What can be chosen, in this order. */
        val AVAILABLE: List<Landscape> by lazy { entries.filter { it == NONE || LandscapeScenery.of(it) != null } }
    }
}

/** How a landscape is drawn: as clear dark shapes, or softly behind haze, which leaves more light in the picture. */
enum class LandscapeStyle { SILHOUETTE, HAZE }
