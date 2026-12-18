package de.sununtouch.smartsunrise.domain

import java.time.LocalTime

/**
 * The templates that come with the app, offered next to the own ones when adding an alarm. They are made in code
 * from the defaults of [Alarm], so that they follow a change of the defaults, and cannot be deleted.
 */
enum class BuiltInTemplate {
    /** Only the sound, as an ordinary alarm clock rings, without any light. */
    NORMAL,

    /** The defaults of a new alarm: a sunrise over half an hour, and a sound that fades in. */
    GENTLE_SUNRISE,

    /** For deep sleepers: a sum to stop it, louder, stronger vibration, longer ringing and only one snooze. */
    HARD_TO_WAKE,
    ;

    /** A new alarm at [time], switched on, as the editor starts it. */
    fun alarm(time: LocalTime): Alarm {
        val base = Alarm(time = time, enabled = true)
        return when (this) {
            NORMAL -> base.copy(
                screenLight = base.screenLight.copy(enabled = false),
                ledLight = base.ledLight.copy(enabled = false),
                leadSound = base.leadSound.copy(enabled = false),
                snoozeKeepsLight = false,
            )
            GENTLE_SUNRISE -> base
            HARD_TO_WAKE -> base.copy(
                sound = base.sound.copy(volumePercent = HARD_VOLUME),
                vibration = base.vibration.copy(enabled = true, strengthPercent = HARD_VIBRATION),
                ringing = RingBehavior(ringMinutes = HARD_RING_MINUTES, repeatCount = HARD_REPEATS, pauseMinutes = HARD_PAUSE),
                snoozeLimit = 1,
                dismissTask = DismissTask(kind = DismissTaskKind.MATH, level = DismissTaskLevel.MEDIUM, count = 2),
            )
        }
    }

    companion object {
        private const val HARD_VOLUME = 80
        private const val HARD_VIBRATION = 100
        private const val HARD_RING_MINUTES = 15
        private const val HARD_REPEATS = 3
        private const val HARD_PAUSE = 5

        /** The template of a name as stored in a route, or null for an unknown one. */
        fun of(name: String?): BuiltInTemplate? = entries.firstOrNull { it.name == name }
    }
}
