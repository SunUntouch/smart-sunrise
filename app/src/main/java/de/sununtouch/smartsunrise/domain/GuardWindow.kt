package de.sununtouch.smartsunrise.domain

import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

/**
 * Decides whether a change from outside the phone (the remote control, smart-sunrise#4) needs a tap on the phone first.
 *
 * A change is weakening when the next run of the alarm it touches lies later afterwards, or is gone: switching off,
 * skipping, deleting, a later time, fewer days. Switching on, creating and an earlier time never weaken an alarm. A
 * weakening change needs the tap when the next run before the change lies within [guardHours] from now, edge included,
 * so that nobody can talk the phone out of a run that is close. With [guardHours] 0 the window is off.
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
     * Whether turning [before] into [after] moves its next run later or drops it. A new alarm ([before] null) and an
     * alarm without a next run before the change are never weakened.
     *
     * [after] is not planned yet, so its stored run does not count. It is planned like the AlarmController does, from
     * [NextAlarmCalculator.replanFrom].
     */
    fun isWeakening(before: Alarm?, after: Alarm?, now: ZonedDateTime): Boolean {
        if (before == null) return false
        val old = nextRun(before, now) ?: return false
        val new = after?.takeIf { it.enabled }
            ?.let { NextAlarmCalculator.next(it, NextAlarmCalculator.replanFrom(before, it, now)).wakeAt }
            ?: return true
        return new.isAfter(old)
    }

    /**
     * Whether the change from [before] to [after] needs a tap on the phone: it is weakening, and the next run before
     * it lies within [guardHours] from [now], the edge included.
     */
    fun needsApproval(before: Alarm?, after: Alarm?, now: ZonedDateTime, guardHours: Int): Boolean {
        val hours = sanitize(guardHours)
        if (hours == OFF) return false
        if (!isWeakening(before, after, now)) return false
        val old = nextRun(before, now) ?: return false
        return !old.isAfter(now.toInstant().plus(Duration.ofHours(hours.toLong())))
    }
}
