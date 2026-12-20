package de.sununtouch.smartsunrise.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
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
     * Calculating from [now] would bring back a run that ended during its light: stopped at 06:50 for 07:00, a
     * repeating alarm is planned for the next day, but 07:00 of today still lies ahead. So the calculation starts after
     * such a run ([endedRun]), which gives the stored run ([Alarm.plannedWakeAt]) again, and otherwise at [now]. A light
     * whose start has passed starts at [now], as in [next].
     */
    fun nextPlanned(alarm: Alarm, now: ZonedDateTime): ScheduledWake? {
        if (!alarm.enabled) return null
        return next(alarm, endedRun(alarm, now)?.atZone(now.zone) ?: now, startsNotBefore = now.toInstant())
    }

    /**
     * The longest lead that can be set, in minutes: the remote control accepts up to this, the editor up to 100. A run
     * can only have ended during its light this long before its wake-up time, see [endedRun].
     */
    const val MAX_LEAD_MINUTES = 120

    /**
     * Returns the wake-up time of a run of [alarm] that ended during its light, or null when there is none.
     *
     * Stopped at 06:50 for 07:00, a repeating alarm is planned for its next day, while 07:00 still lies ahead. That run
     * is the next one from [now] of the stored [alarm], when all of this holds:
     * - it lies before [Alarm.plannedWakeAt];
     * - it could have started: [now] lies at most [MAX_LEAD_MINUTES] before its wake-up time, or the longest lead of
     *   [alarm] when that is longer;
     * - the stored run is exactly the one after it.
     *
     * The window does not use the leads as they are stored now, as they may have changed since the stop: a light
     * shortened from 30 to 5 minutes at 06:52, or switched off, has not started at 06:53 by its new lead, yet the run
     * of 07:00 ended at 06:50.
     *
     * Anything else, such as a stored run from before a change of the time zone, is not trusted, and the caller plans
     * from [now]: that may ring once more, but never leaves a run out. An alarm that is off or snoozed, and a planned
     * run that has passed, have none.
     */
    fun endedRun(alarm: Alarm, now: ZonedDateTime): Instant? {
        val planned = alarm.plannedWakeAt
        if (!alarm.enabled || alarm.snoozedUntil != null || planned == null || !planned.isAfter(now.toInstant())) return null
        val run = next(alarm, now)
        val window = Duration.ofMinutes(maxOf(MAX_LEAD_MINUTES, alarm.longestLeadMinutes).toLong())
        val couldHaveStarted = !run.wakeAt.minus(window).isAfter(now.toInstant())
        val isFollowedByPlanned = next(alarm, run.wakeAt.atZone(now.zone)).wakeAt == planned
        return run.wakeAt.takeIf { it.isBefore(planned) && couldHaveStarted && isFollowedByPlanned }
    }

    /** The longest of the stored leads, also of a light that is off, as it may have been on during the run. */
    private val Alarm.longestLeadMinutes: Int
        get() = maxOf(screenLight.leadMinutes, ledLight.leadMinutes, leadSound.leadMinutes)

    /**
     * Where planning starts when the stored alarm [before] is changed into [after]. A change that leaves time and days
     * alone starts at a run of [before] that ended during its light ([endedRun]), so that this run does not come back.
     * Anything else starts at [now]: a new time or new days, and switching on an alarm that was off, which has no
     * planned run.
     */
    fun replanFrom(before: Alarm, after: Alarm, now: ZonedDateTime): ZonedDateTime {
        val keepsTiming = after.time == before.time && after.repeatDays == before.repeatDays
        return if (keepsTiming) endedRun(before, now)?.atZone(now.zone) ?: now else now
    }

    /**
     * The day that skipping the next run of the stored [alarm] sets as its skipped date: the day of its next regular
     * run, which is the one after a run that ended during its light. A snooze and an earlier skipped day do not count.
     */
    fun nextRunDate(alarm: Alarm, now: ZonedDateTime): LocalDate {
        val regular = alarm.copy(snoozedUntil = null, skippedDate = null)
        return next(regular, replanFrom(alarm, regular, now)).wakeAt.atZone(now.zone).toLocalDate()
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
