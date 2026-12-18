package de.sununtouch.smartsunrise.domain

/**
 * The time the add button of a timer gives, split the way its short label names it: "+1 min", "+30 s" or "+1:30"
 * (smart-sunrise#51 N4).
 *
 * @property minutes Whole minutes.
 * @property seconds The seconds beyond them.
 */
data class TimerAddAmount(val minutes: Int, val seconds: Int) {
    /** How the label reads. */
    enum class Kind { MINUTES, SECONDS, MINUTES_AND_SECONDS }

    /** Which of the three label forms fits. */
    val kind: Kind
        get() = when {
            seconds == 0 -> Kind.MINUTES
            minutes == 0 -> Kind.SECONDS
            else -> Kind.MINUTES_AND_SECONDS
        }

    companion object {
        private const val SECONDS_PER_MINUTE = 60

        /** Splits [totalSeconds], see [AppSettings.timerAddSeconds]. */
        fun of(totalSeconds: Int): TimerAddAmount {
            val positive = totalSeconds.coerceAtLeast(0)
            return TimerAddAmount(positive / SECONDS_PER_MINUTE, positive % SECONDS_PER_MINUTE)
        }
    }
}
