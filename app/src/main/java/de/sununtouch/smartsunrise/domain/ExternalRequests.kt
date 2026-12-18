package de.sununtouch.smartsunrise.domain

/**
 * What other apps and voice assistants may ask the app for, and how it answers.
 *
 * @property setsAlarms Whether they may set an alarm.
 * @property setsTimers Whether they may set a timer.
 * @property shows Whether they may open the alarms or the timer.
 * @property stopsRinging Whether they may stop or snooze an alarm, or stop a timer, that rings already.
 * @property alarmsWithLight Whether an alarm set from outside gets the sunrise like a new one in the app, or only sound.
 * @property skipsEditor Whether an alarm is set right away when the asking app wants that, or the editor always opens.
 */
data class ExternalRequests(
    val setsAlarms: Boolean = true,
    val setsTimers: Boolean = true,
    val shows: Boolean = true,
    val stopsRinging: Boolean = true,
    val alarmsWithLight: Boolean = true,
    val skipsEditor: Boolean = true,
)
