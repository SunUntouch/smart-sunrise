package de.sununtouch.smartsunrise.domain

import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

/**
 * Decides whether a change from outside the phone (the remote control, smart-sunrise#4) needs a tap on the phone first.
 *
 * A change is weakening when the next run of the alarm it touches lies later afterwards, or is gone: switching off,
 * skipping, deleting, a later time, fewer days. A new time or new days that ring more than [MAX_EARLIER] before that run
 * and leave it out are weakening too: moved from 06:30 to 22:05 of the evening before, the alarm rings once at 22:05 and
 * then stays silent in the morning (smart-sunrise#155). Switching on, creating and a slightly earlier time never weaken
 * an alarm. A weakening change needs the tap when the next run before the change lies within the guard hours from now,
 * edge included, so that nobody can talk the phone out of a run that is close. With 0 guard hours the window is off.
 *
 * Pure logic on top of [NextAlarmCalculator], so the tests check it for all cases.
 */
object GuardWindow {
    /** The value that switches the window off. */
    const val OFF = 0

    /** The hours the window may span when it is on. */
    val HOURS_RANGE = 2..24

    /** The window that a new installation starts with. */
    const val DEFAULT_HOURS = 12

    /** How far a new time or new days may bring the next run forward without a tap, the edge included. */
    val MAX_EARLIER: Duration = Duration.ofHours(2)

    /** Brings a stored value into the allowed values: 0, or 2 to 24. Anything else falls back to [DEFAULT_HOURS]. */
    fun sanitize(hours: Int): Int = if (hours == OFF || hours in HOURS_RANGE) hours else DEFAULT_HOURS

    /**
     * The wake-up time of the next run of [alarm] as it is planned ([NextAlarmCalculator.nextPlanned]), or null when it
     * has none, as it is off or missing. A snooze in progress counts as the next run, like for the system alarm, and a
     * run that ended during its light no longer counts.
     */
    fun nextRun(alarm: Alarm?, now: ZonedDateTime): Instant? =
        alarm?.let { NextAlarmCalculator.nextPlanned(it, now) }?.wakeAt

    /**
     * Whether turning [before] into [after] moves its next run later, drops it, or replaces it by one more than
     * [MAX_EARLIER] before it. A new alarm ([before] null) and an alarm without a next run before the change are never
     * weakened.
     *
     * [after] is not planned yet, so its stored run does not count. It is planned like the AlarmController does, from
     * [NextAlarmCalculator.replanFrom].
     */
    fun isWeakening(before: Alarm?, after: Alarm?, now: ZonedDateTime): Boolean {
        if (before == null) return false
        val old = nextRun(before, now) ?: return false
        if (after?.enabled != true) return true
        val new = NextAlarmCalculator.next(after, NextAlarmCalculator.replanFrom(before, after, now)).wakeAt
        return new.isAfter(old) || isReplacedFarEarlier(before, after, now)
    }

    /**
     * Whether a new time or new days in [after] ring more than [MAX_EARLIER] before the next run of [before], which then
     * falls away. An added day alone keeps that run, so it does not count.
     */
    private fun isReplacedFarEarlier(before: Alarm, after: Alarm?, now: ZonedDateTime): Boolean {
        val old = nextRun(before, now)
        if (old == null || after?.enabled != true || hasSameTiming(before, after)) return false
        val new = NextAlarmCalculator.next(after, now).wakeAt
        val keepsOld = after.repeatDays.isNotEmpty() &&
            NextAlarmCalculator.next(after.copy(snoozedUntil = null), old.minusMillis(1).atZone(now.zone)).wakeAt == old
        return new.isBefore(old.minus(MAX_EARLIER)) && !keepsOld
    }

    private fun hasSameTiming(one: Alarm, other: Alarm) = one.time == other.time && one.repeatDays == other.repeatDays

    /**
     * Whether the change from [before] to [after] needs a tap on the phone: it is weakening, and the next run before
     * it lies within [guardHours] from [now], the edge included.
     *
     * @param earlierStates The alarm as it was before earlier changes from outside. A new time or new days are measured
     *   against each of them as well, so that several small steps cannot do what one big step may not.
     */
    fun needsApproval(
        before: Alarm?,
        after: Alarm?,
        now: ZonedDateTime,
        guardHours: Int,
        earlierStates: List<Alarm> = emptyList(),
    ): Boolean {
        val hours = sanitize(guardHours)
        if (hours == OFF) return false
        val edge = now.toInstant().plus(Duration.ofHours(hours.toLong()))
        fun isClose(alarm: Alarm?) = nextRun(alarm, now)?.isAfter(edge) == false
        if (isWeakening(before, after, now) && isClose(before)) return true
        val hasNewTiming = before != null && after != null && !hasSameTiming(before, after)
        return hasNewTiming && earlierStates.any { isReplacedFarEarlier(it, after, now) && isClose(it) }
    }
}
