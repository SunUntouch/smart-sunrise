package de.sununtouch.smartsunrise.domain

import java.time.Duration
import java.time.Instant

/**
 * When a text made from [RemainingTime] changes next, so that something that shows it without a running screen, such
 * as the Next alarm widget, is updated exactly then and not more often.
 */
object RemainingTimeChange {
    private const val MILLIS_PER_MINUTE = 60_000L
    private const val MINUTES_PER_HOUR = 60L
    private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR

    /**
     * Returns the next moment after [now] at which the remaining time until [target] reads differently, or null once
     * [target] has come. [RemainingTime] rounds up to whole minutes, so the minutes change whenever a whole number of
     * minutes is left. From one day on the text names days and hours only, so it changes with the hours.
     */
    fun next(now: Instant, target: Instant): Instant? {
        val millis = Duration.between(now, target).toMillis()
        if (millis <= 0) return null
        val minutes = (millis + MILLIS_PER_MINUTE - 1) / MILLIS_PER_MINUTE
        // The last minute count of the hour before, as the whole hours are what is shown.
        val nextMinutes = if (minutes >= MINUTES_PER_DAY) {
            minutes / MINUTES_PER_HOUR * MINUTES_PER_HOUR - 1
        } else {
            minutes - 1
        }
        return target.minusMillis(nextMinutes * MILLIS_PER_MINUTE)
    }
}
