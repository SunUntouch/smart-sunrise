package de.sununtouch.smartsunrise.domain

import java.time.Duration
import java.time.Instant

/**
 * What the notifications about coming alarms should show at one moment.
 *
 * @property reminders Alarms that ring within the hour, in order of time.
 * @property lockScreen Alarms that ring within the next hours, in order of time, for the lock screen.
 * @property nextChangeAt When this has to be worked out again, or null if nothing will change by itself.
 */
data class UpcomingAlarms(
    val reminders: List<Alarm>,
    val lockScreen: List<Alarm>,
    val nextChangeAt: Instant?,
) {
    companion object {
        val REMINDER_AHEAD: Duration = Duration.ofHours(1)
        val LOCK_SCREEN_AHEAD: Duration = Duration.ofHours(12)

        /**
         * Works out what to show, from nothing but the alarms and the time, so that it can be repeated at any
         * time. A snooze or a repeat is left out of the reminders, as that alarm has just rung anyway.
         *
         * @param runningAlarmId The alarm whose run is in progress. It is no coming alarm any more, as the notification
         * of its run tells about it.
         */
        fun at(
            now: Instant,
            alarms: List<Alarm>,
            showReminders: Boolean,
            showLockScreen: Boolean,
            runningAlarmId: Long? = null,
        ): UpcomingAlarms {
            val planned = alarms
                .filter { it.enabled && it.id != runningAlarmId }
                .mapNotNull { alarm -> alarm.plannedWakeAt?.let { alarm to it } }
                .filter { (_, wakeAt) -> wakeAt.isAfter(now) }
                .sortedBy { (_, wakeAt) -> wakeAt }

            fun within(ahead: Duration, wakeAt: Instant) = !wakeAt.minus(ahead).isAfter(now)

            val reminders = if (showReminders) {
                planned.filter { (alarm, wakeAt) -> alarm.snoozedUntil == null && within(REMINDER_AHEAD, wakeAt) }
            } else {
                emptyList()
            }
            val lockScreen = if (showLockScreen) planned.filter { (_, wakeAt) -> within(LOCK_SCREEN_AHEAD, wakeAt) } else emptyList()

            val changes = if (showReminders || showLockScreen) {
                planned.flatMap { (_, wakeAt) ->
                    listOfNotNull(
                        wakeAt,
                        wakeAt.minus(REMINDER_AHEAD).takeIf { showReminders },
                        wakeAt.minus(LOCK_SCREEN_AHEAD).takeIf { showLockScreen },
                    )
                }
            } else {
                emptyList()
            }

            return UpcomingAlarms(
                reminders = reminders.map { (alarm, _) -> alarm },
                lockScreen = lockScreen.map { (alarm, _) -> alarm },
                nextChangeAt = changes.filter { it.isAfter(now) }.minOrNull(),
            )
        }
    }
}
