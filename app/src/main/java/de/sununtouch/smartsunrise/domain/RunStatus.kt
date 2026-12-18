package de.sununtouch.smartsunrise.domain

import java.time.Instant

/** What a run in progress does, as far as its notification tells it. */
enum class RunStatusKind {
    /** Waiting for the wake-up time without a light, such as in a lead with sound only. */
    WAITING,

    /** The light is on and the wake-up time is still ahead. */
    LIGHT,

    /** The light was ended early, and the alarm still rings. */
    LIGHT_ENDED,

    RINGING,

    /** Snoozed with the light left on. */
    SNOOZED_WITH_LIGHT,

    /** Snoozed in the dark: no screen and no sound until it rings again. */
    SNOOZED,
}

/** A button of the notification of a run. */
enum class RunButton { STOP, END_LIGHT, SNOOZE }

/**
 * What the notification of a run shows, worked out without Android, so that it can be tested.
 *
 * @property countsTo The wake-up time the shown time counts down to, or the moment it counts up from while ringing.
 * @property countsDown Whether the shown time runs towards [countsTo].
 * @property buttons The buttons in their order.
 * @property countsFrom Where a countdown began, which tells how much of it is left.
 */
data class RunStatus(
    val kind: RunStatusKind,
    val countsTo: Instant,
    val countsDown: Boolean,
    val buttons: List<RunButton>,
    val countsFrom: Instant = countsTo,
) {
    companion object {
        /**
         * @param wakeAt When the run rings, or has started to.
         * @param canSnooze Whether the ringing alarm offers to snooze, which only matters while it rings.
         * @param countsFrom When the wait for [wakeAt] began, such as the start of the light or of a snooze.
         */
        fun of(kind: RunStatusKind, wakeAt: Instant, canSnooze: Boolean = false, countsFrom: Instant = wakeAt): RunStatus {
            val buttons = buildList {
                add(RunButton.STOP)
                if (kind == RunStatusKind.LIGHT || kind == RunStatusKind.SNOOZED_WITH_LIGHT) add(RunButton.END_LIGHT)
                if (kind == RunStatusKind.RINGING && canSnooze) add(RunButton.SNOOZE)
            }
            return RunStatus(kind, wakeAt, countsDown = kind != RunStatusKind.RINGING, buttons, countsFrom)
        }
    }

    /** Whether this is a snooze, with or without its light. */
    val isSnoozed: Boolean
        get() = kind == RunStatusKind.SNOOZED || kind == RunStatusKind.SNOOZED_WITH_LIGHT

    /**
     * Whether the notification of the run shows like any other one, or stays folded away.
     *
     * A snooze always shows, with its time and Stop, as the user has just pressed Snooze and would otherwise find
     * nothing about the alarm that is to ring again (smart-sunrise#49, N2). Everything else follows [isChosen], the
     * setting that turns the reminder or the lock-screen entry on.
     */
    fun showsVisibly(isChosen: Boolean): Boolean = isChosen || isSnoozed
}

/**
 * The alarm whose run is in progress, as the app shows it outside of the alarm screen, such as in the list.
 *
 * @property alarmId The alarm that runs.
 * @property name The name to show, already filled in for an alarm without one.
 * @property status What the run does now, with the buttons it offers.
 * @property needsTask Whether stopping needs the dismiss task. Then Stop has to open the alarm screen with the task
 * instead of stopping, as an unsolved task stops nothing. Snoozing stays free.
 */
data class RunningAlarm(
    val alarmId: Long,
    val name: String,
    val status: RunStatus,
    val needsTask: Boolean,
)
