package de.sununtouch.smartsunrise.alarm

/**
 * The notification IDs of the whole app in one place. A notification with the same ID replaces the one before it, so
 * every fixed one needs its own number, which once was not so for the watch alert of an alarm and the coming one.
 */
internal object NotificationIds {
    /** The run of an alarm, which keeps the service in the foreground. */
    const val RUN_STATUS = 1

    /** The alert of a ringing or lit alarm, with the full-screen intent. */
    const val ALARM_ALERT = 2

    /** The next alarm that is coming. */
    const val UPCOMING = 3

    /** The plain alert of a ringing timer, for a fitness watch. */
    const val WEARABLE_TIMER = 4

    /** The plain alert of a ringing alarm, for a fitness watch. */
    const val WEARABLE_ALARM = 5

    /** The daily backup has failed for days. */
    const val BACKUP_FAILED = 6

    /** A missed alarm gets its own notification, counting up from here by the ID of the alarm. */
    const val MISSED_ALARM_BASE = 1000

    const val STOPWATCH = 7301
    const val TIMER_RINGING = 7302
    const val TIMER_MISSED = 7303

    /** Holds the notifications of a ringing timer together in the shade of the phone. */
    const val TIMER_GROUP_SUMMARY = 7304

    /** A running timer gets its own notification, counting up from here by the ID of the timer. */
    const val TIMER_BASE = 7400

    /** A change by the remote control, with "Undo"; one per command, told apart by the command ID as the tag. */
    const val REMOTE_CHANGE = 8

    /** A command of the remote control that waits for a tap; one per command, with the command ID as the tag. */
    const val REMOTE_APPROVAL = 9

    /** The alarms were lost with a damaged database. */
    const val ALARM_LOSS = 10

    /** Exact alarms are not allowed, so that no alarm can ring. */
    const val EXACT_ALARMS_MISSING = 11

    /** A timer that ran out without being allowed to ring; one per timer, with the timer ID as the tag. */
    const val TIMER_RUN_OUT = 12

    /** All IDs that stand for exactly one notification. */
    val fixed = listOf(
        RUN_STATUS,
        ALARM_ALERT,
        UPCOMING,
        WEARABLE_TIMER,
        WEARABLE_ALARM,
        BACKUP_FAILED,
        STOPWATCH,
        TIMER_RINGING,
        TIMER_MISSED,
        TIMER_GROUP_SUMMARY,
        REMOTE_CHANGE,
        REMOTE_APPROVAL,
        ALARM_LOSS,
        EXACT_ALARMS_MISSING,
        TIMER_RUN_OUT,
    )
}
