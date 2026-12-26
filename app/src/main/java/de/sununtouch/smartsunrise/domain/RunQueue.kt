package de.sununtouch.smartsunrise.domain

import java.time.Duration
import java.time.Instant

/** One planned run of an alarm. */
data class ScheduledRun(
    val alarmId: Long,
    val wake: ScheduledWake,
) {
    /**
     * Whether the alarm screen belongs on the display by [now]: from the start of the screen light on or, without one,
     * from the wake-up time on.
     */
    fun isScreenDue(now: Instant): Boolean = !(wake.screenStartAt ?: wake.wakeAt).isAfter(now)
}

/**
 * The alarm runs waiting to be performed, ordered by wake-up time.
 *
 * Only the first run is active. A run that wakes earlier takes over from one that is still in its
 * light phase, so no alarm rings late because of a long sunrise. A ringing run only gives way to another
 * alarm once that one has to ring itself, see [replacesRinging].
 *
 * A snoozing run waits in the service only while nothing else is queued, and gives way to any other run that
 * comes in, see [snoozeCurrent]. It is dropped then without being settled, as its snooze is stored and planned
 * as a system alarm, which brings it back (smart-sunrise#61).
 */
class RunQueue {
    private val runs = mutableListOf<ScheduledRun>()

    val current: ScheduledRun?
        get() = runs.firstOrNull()

    /** The alarm whose current run snoozes, or null. */
    var snoozingAlarmId: Long? = null
        private set

    /**
     * Lets the current run snooze in the service. That is only allowed while no other run waits, as it would block
     * that one; the caller ends the run as a plain snooze then.
     *
     * @return Whether the current run snoozes now.
     */
    fun snoozeCurrent(): Boolean {
        val run = current ?: return false
        if (runs.size > 1) return false
        snoozingAlarmId = run.alarmId
        return true
    }

    /** Ends the snooze of the current run, as it rings again. */
    fun endSnooze() {
        snoozingAlarmId = null
    }

    /**
     * Whether [run] is the system alarm at the end of the snooze in progress, which then has to ring it, as the wait
     * in the service may run late.
     */
    fun isSnoozeBackstop(run: ScheduledRun): Boolean = snoozingAlarmId != null && run.alarmId == snoozingAlarmId

    /**
     * Whether [run] is the system alarm at the wake-up time of the current run, which then has to ring at once if it is
     * still in its light. The service waits for that time as well, but it may run late, or the alarm was moved to an earlier
     * time during its light (smart-sunrise#148).
     */
    fun isWakeCall(run: ScheduledRun, now: Instant): Boolean = snoozingAlarmId == null &&
        run.alarmId == current?.alarmId && !run.wake.wakeAt.isAfter(now.plus(EARLY_TOLERANCE))

    /**
     * Adds [run] unless its alarm is already queued, which happens when the wake-up system alarm of
     * a run fires as a backstop while the run is still active.
     *
     * @param keepCurrent Whether the current run must stay active, because it is ringing.
     * @return Whether [current] changed.
     */
    fun offer(run: ScheduledRun, keepCurrent: Boolean): Boolean {
        if (isSnoozeBackstop(run)) return false
        // Any other alarm takes over from a snooze, which comes back by its own system alarm.
        snoozingAlarmId?.let { snoozing ->
            runs.removeAll { it.alarmId == snoozing }
            snoozingAlarmId = null
        }
        if (runs.any { it.alarmId == run.alarmId }) return false

        val previous = current
        runs += run
        // A ringing run stays first. Everything else is simply sorted by who has to wake first.
        val pinned = previous?.takeIf { keepCurrent }
        val waiting = runs.filterNot { it === pinned }.sortedBy { it.wake.wakeAt }
        runs.clear()
        runs += listOfNotNull(pinned) + waiting
        return current !== previous
    }

    /**
     * Whether [run] has to take over from the ringing current run. Every alarm rings on time this way. Until
     * its wake-up time it waits, as its light would not be worth interrupting a ringing alarm.
     */
    fun replacesRinging(run: ScheduledRun, now: Instant): Boolean =
        current?.alarmId != run.alarmId && !run.wake.wakeAt.isAfter(now)

    /** Gives the current run a new wake-up time, for a snooze during which the run stays active, and for a wake call. */
    fun updateCurrentWake(wake: ScheduledWake) {
        if (runs.isNotEmpty()) runs[0] = runs[0].copy(wake = wake)
    }

    /** Removes the current run and returns the next one. */
    fun removeCurrent(): ScheduledRun? {
        if (runs.removeFirstOrNull()?.alarmId == snoozingAlarmId) snoozingAlarmId = null
        return current
    }

    /** Removes the run of [alarmId] if it waits behind the current one, as its alarm rings at another time now. */
    fun removeWaiting(alarmId: Long) {
        val active = current
        runs.removeAll { it !== active && it.alarmId == alarmId }
    }

    companion object {
        /** The system may deliver a little early. */
        private val EARLY_TOLERANCE: Duration = Duration.ofSeconds(1)

        /**
         * Whether a run that Android delivered again after the process was killed is outdated by a snooze: the alarm
         * now snoozes until another moment that is still ahead, and the system alarm of the snooze brings it back.
         */
        fun isOutdatedBySnooze(run: ScheduledRun, snoozedUntil: Instant?, now: Instant): Boolean =
            snoozedUntil != null && snoozedUntil.isAfter(now) && snoozedUntil != run.wake.wakeAt

        /**
         * Whether a run that Android delivered again after the process was killed is outdated by the stored planning:
         * the alarm is on and planned for another wake-up time that is still ahead, so its system alarm is set for
         * that moment and brings the alarm back (smart-sunrise#63). This is the case for a repeating alarm stopped
         * during or after its run, which `AlarmController.onRunDismissed` moved to its
         * next day, and for a snooze.
         *
         * A planned moment in the past never outdates a run. Opening the app while an alarm rings plans it again for a
         * few seconds later as a missed run, a system alarm that the running queue ignores; after the process was
         * killed, that moment is over and the run has to ring on.
         *
         * Known gap: if the app is opened more than the grace period for missed runs (30 minutes) after the wake-up
         * time while the alarm still rings, a repeating alarm is planned for its next day and a killed process does not
         * bring the ringing run back.
         *
         * @param enabled Whether the alarm is on.
         * @param plannedWakeAt The stored wake-up time of the alarm's planned run, or null if none is planned.
         */
        fun isOutdatedByPlanning(run: ScheduledRun, enabled: Boolean, plannedWakeAt: Instant?, now: Instant): Boolean =
            enabled && plannedWakeAt != null && plannedWakeAt != run.wake.wakeAt && plannedWakeAt.isAfter(now)

        /**
         * Whether a stop meant for [requestedAlarmId] applies to the run of [currentAlarmId]. A stop without an alarm
         * always applies, as before. One for another alarm is outdated: when a run ends, the next one is current at
         * once, while the ended alarm still shows as running until it is settled, and a stop pressed for it in that
         * moment would end the next alarm before it ever rang (smart-sunrise#63).
         */
        fun isStopFor(requestedAlarmId: Long?, currentAlarmId: Long?): Boolean =
            requestedAlarmId == null || requestedAlarmId == currentAlarmId
    }
}
