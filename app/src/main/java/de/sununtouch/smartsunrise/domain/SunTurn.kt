package de.sununtouch.smartsunrise.domain

/**
 * How far the alarm screen turns its content for the rising sun, in clockwise quarter turns on top of what the system
 * has turned the screen already (smart-sunrise#55, AL7).
 *
 * - Before the first upright reading of the sensor, and while it has only seen the phone lying flat, the edge pointing
 *   down is unknown, so the content stays as the system shows it. The first edge that becomes known is taken at once.
 * - While the alarm rings, the content keeps its turn, so that a button does not move away from the finger. Each time
 *   the system turns the screen, though, the content follows the phone again until it stands upright on the turned
 *   screen, and keeps that. This also holds when the system turns the screen back before the content stood upright.
 */
class SunTurn {
    private var shownTurns = 0
    private var lastDisplayTurns: Int? = null
    private var hasKnownEdge = false
    private var isFollowing = false

    /**
     * Takes the current state and returns the quarter turns to apply.
     *
     * @param knownEdge The edge of the phone pointing down, or null while it is not known.
     * @param displayTurns How far the system has turned the screen, as `Surface.ROTATION_*`.
     * @param isRinging Whether the alarm rings now.
     */
    fun update(knownEdge: ScreenEdge?, displayTurns: Int, isRinging: Boolean): Int {
        val measured = knownEdge?.let { turnsFor(it, displayTurns) } ?: 0
        val last = lastDisplayTurns
        val isFirstEdge = knownEdge != null && !hasKnownEdge
        when {
            !isRinging || last == null || isFirstEdge -> {
                isFollowing = false
                shownTurns = measured
            }
            displayTurns != last -> isFollowing = true
        }
        if (isFollowing) {
            shownTurns = measured
            if (measured == 0) isFollowing = false
        }
        lastDisplayTurns = displayTurns
        if (knownEdge != null) hasKnownEdge = true
        return shownTurns
    }

    companion object {
        private const val QUARTER_TURNS = 4

        /** The quarter turns that bring the content to [edge] on a screen the system has turned by [displayTurns]. */
        fun turnsFor(edge: ScreenEdge, displayTurns: Int): Int = Math.floorMod(edge.quarterTurns - displayTurns, QUARTER_TURNS)

        /**
         * The quarter turns nearest to [from] that end at the same edge as [to], for a sun that goes there the short way
         * around the screen. They may be negative or more than a full turn.
         */
        fun shortWay(from: Int, to: Int): Int = from + Math.floorMod(to - from + 1, QUARTER_TURNS) - 1
    }
}
