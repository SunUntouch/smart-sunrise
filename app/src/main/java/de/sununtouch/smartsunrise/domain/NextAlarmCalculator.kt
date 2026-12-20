package de.sununtouch.smartsunrise.domain

import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

/**
 * The moments of one alarm run.
 *
 * @property wakeAt When sound and vibration start.
 * @property screenStartAt When the screen light starts, or null if it does not run.
 * @property ledStartAt When the camera LED turns on, or null if it does not run.
 * @property leadSoundStartAt When the quiet sound before the alarm starts, or null if it does not run.
 */
data class ScheduledWake(
    val wakeAt: Instant,
    val screenStartAt: Instant? = null,
    val ledStartAt: Instant? = null,
    val leadSoundStartAt: Instant? = null,
) {
    /** The earliest moment of this run, which is when the system alarm has to fire. */
    val triggerAt: Instant
        get() = listOfNotNull(screenStartAt, ledStartAt, leadSoundStartAt, wakeAt).min()
}

/** Works out when an alarm rings next, and when its light, LED and sound start before that. Pure logic, which the tests check for all cases. */
object NextAlarmCalculator {

    /** Two weeks, as a skipped run of an alarm on a single weekday moves it two weeks ahead at most. */
    private const val DAYS_TO_SEARCH = 14L

    /**
     * Returns the next run of [alarm] after [now], regardless of whether the alarm is enabled.
     *
     * Wall-clock times are resolved in the zone of [now]. A time skipped by a daylight saving change
     * moves forward by the length of the gap, and a time occurring twice uses its first occurrence.
     * A light whose start has already passed starts at [startsNotBefore], so it is shortened and the wake-up
     * time stays the same. That is the real time, which differs from [now] when planning goes on from a later moment,
     * such as just before a run that is kept, see [de.sununtouch.smartsunrise.alarm.AlarmController.rescheduleAll].
     */
    fun next(alarm: Alarm, now: ZonedDateTime, startsNotBefore: Instant = now.toInstant()): ScheduledWake {
        val snoozedUntil = alarm.snoozedUntil
        if (snoozedUntil != null && snoozedUntil.isAfter(now.toInstant())) {
            // The sunrise already ran before the snooze, so only the sound comes back.
            return ScheduledWake(wakeAt = snoozedUntil)
        }

        val wakeAt = nextOccurrence(alarm, now).toInstant()
        return ScheduledWake(
            wakeAt = wakeAt,
            screenStartAt = alarm.screenLight
                .takeIf { it.enabled }
                ?.let { lightStart(wakeAt, it.leadMinutes, startsNotBefore) },
            ledStartAt = alarm.ledLight
                .takeIf { it.enabled }
                ?.let { lightStart(wakeAt, it.leadMinutes, startsNotBefore) },
            leadSoundStartAt = alarm.leadSound
                .takeIf { it.enabled && it.leadMinutes > 0 }
                ?.let { lightStart(wakeAt, it.leadMinutes, startsNotBefore) },
        )
    }

    /**
     * Returns the next run of [alarm] as it is planned, or null when the alarm is off.
     *
     * A stored run that is still ahead ([Alarm.plannedWakeAt]) is the one that comes, so the calculation starts just
     * before it, like [de.sununtouch.smartsunrise.alarm.AlarmController.rescheduleAll] does. Calculating from [now]
     * would bring back a run that ended during its light: stopped at 06:50 for 07:00, a repeating alarm is planned for
     * the next day, but 07:00 of today still lies ahead. A snooze, and a stored run that has passed or is missing,
     * plan from [now]. A light whose start has passed starts at [now], as in [next].
     */
    fun nextPlanned(alarm: Alarm, now: ZonedDateTime): ScheduledWake? {
        if (!alarm.enabled) return null
        val planned = alarm.plannedWakeAt
        val keeps = alarm.snoozedUntil == null && planned != null && planned.isAfter(now.toInstant())
        // Just before the stored moment, so that the same run comes out of the calculation again.
        val from = if (keeps) planned.minusMillis(1).atZone(now.zone) else now
        return next(alarm, from, startsNotBefore = now.toInstant())
    }

    /** Returns the wake-up time of a snooze started at [now]. */
    fun snoozeUntil(alarm: Alarm, now: Instant): Instant {
        require(alarm.snoozeMinutes > 0) { "Alarm ${alarm.id} does not allow snoozing" }
        return now.plus(Duration.ofMinutes(alarm.snoozeMinutes.toLong()))
    }

    /**
     * Checks today and the following days, leaving out a day that the user chose to skip.
     *
     * Each candidate is built from its calendar date, never by adding hours. This keeps the wall-clock
     * time correct across daylight saving changes.
     */
    private fun nextOccurrence(alarm: Alarm, now: ZonedDateTime): ZonedDateTime {
        val today = now.toLocalDate()
        return (0..DAYS_TO_SEARCH)
            .asSequence()
            .map(today::plusDays)
            .filter { alarm.repeatDays.isEmpty() || it.dayOfWeek in alarm.repeatDays }
            .filter { it != alarm.skippedDate }
            .map { it.atTime(alarm.time).atZone(now.zone) }
            .first { it.isAfter(now) }
    }

    /** The lead counts real minutes, so a daylight saving change within it does not stretch the light. */
    private fun lightStart(wakeAt: Instant, leadMinutes: Int, now: Instant): Instant {
        val start = wakeAt.minus(Duration.ofMinutes(leadMinutes.toLong()))
        return if (start.isAfter(now)) start else now
    }
}
