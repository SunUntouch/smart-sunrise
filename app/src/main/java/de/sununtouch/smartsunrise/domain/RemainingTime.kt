package de.sununtouch.smartsunrise.domain

import java.time.Duration
import java.time.Instant

/** The time until an alarm, split up for display. */
data class RemainingTime(val days: Int, val hours: Int, val minutes: Int) {
    companion object {
        private const val SECONDS_PER_MINUTE = 60L
        private const val MINUTES_PER_HOUR = 60L
        private const val HOURS_PER_DAY = 24L

        /**
         * Returns the time until [target]. It rounds up to whole minutes, so that an alarm that is
         * seconds away never reads as "0 minutes". A moment in the past counts as no time left.
         */
        fun between(now: Instant, target: Instant): RemainingTime {
            val seconds = Duration.between(now, target).seconds.coerceAtLeast(0)
            val totalMinutes = (seconds + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE
            val totalHours = totalMinutes / MINUTES_PER_HOUR
            return RemainingTime(
                days = (totalHours / HOURS_PER_DAY).toInt(),
                hours = (totalHours % HOURS_PER_DAY).toInt(),
                minutes = (totalMinutes % MINUTES_PER_HOUR).toInt(),
            )
        }
    }
}

/** Returns the earliest wake-up time of all enabled alarms, or null if none is planned. */
/** Returns the alarm that rings next, or null if none is planned. */
fun List<Alarm>.nextAlarm(): Alarm? =
    filter { it.enabled && it.plannedWakeAt != null }.minByOrNull { it.plannedWakeAt!! }

/** The earliest planned wake-up time of the alarms that are on, or null if none is. */
fun List<Alarm>.nextWakeAt(): Instant? =
    filter { it.enabled }.mapNotNull { it.plannedWakeAt }.minOrNull()
