package de.sununtouch.smartsunrise.domain

import java.time.DayOfWeek
import java.time.LocalTime

/**
 * An alarm that another app or a voice assistant asks for through `AlarmClock.ACTION_SET_ALARM`. It becomes an alarm
 * like a new one in the app, with all its defaults, and is switched on.
 *
 * @property days The days to repeat on, empty for an alarm that rings once.
 * @property withLight Whether it keeps the sunrise of a new alarm, or only rings, see [ExternalRequests.alarmsWithLight].
 */
data class AlarmRequest(
    val time: LocalTime,
    val name: String = "",
    val days: Set<DayOfWeek> = emptySet(),
    val withLight: Boolean = true,
) {

    fun toAlarm(): Alarm = Alarm(time = time, name = name, repeatDays = days, enabled = true).let {
        if (withLight) it else it.copy(screenLight = it.screenLight.copy(enabled = false))
    }

    /** Whether [alarm] is what this asks for already, so that asking twice does not make two alarms. */
    fun matches(alarm: Alarm): Boolean = alarm.time == time && alarm.repeatDays == days && alarm.name == name

    /** For handing the request to the editor. Names may hold any character, so the name comes last. */
    fun toText(): String = listOf(
        time.hour.toString(),
        time.minute.toString(),
        days.sorted().joinToString(DAY_SEPARATOR) { it.value.toString() },
        withLight.toString(),
        name,
    ).joinToString(PART_SEPARATOR)

    companion object {
        private const val PART_SEPARATOR = ";"
        private const val DAY_SEPARATOR = ","
        private const val PARTS = 5

        /**
         * Reads the extras of the request, or null without a valid time, in which case the editor opens as for a new
         * alarm. The days come as the constants of `java.util.Calendar`, from 1 for Sunday to 7 for Saturday.
         */
        fun of(hour: Int?, minutes: Int?, message: String?, calendarDays: List<Int>?, withLight: Boolean = true): AlarmRequest? {
            if (hour == null || hour !in 0..23 || (minutes ?: 0) !in 0..59) return null
            val days = calendarDays.orEmpty().mapNotNull { day ->
                // Calendar starts the week with Sunday as 1, while DayOfWeek starts with Monday as 1.
                if (day in 1..7) DayOfWeek.of((day + 5) % 7 + 1) else null
            }.toSet()
            return AlarmRequest(LocalTime.of(hour, minutes ?: 0), message?.trim().orEmpty(), days, withLight)
        }

        fun fromText(text: String?): AlarmRequest? {
            val parts = text?.split(PART_SEPARATOR, limit = PARTS)?.takeIf { it.size == PARTS } ?: return null
            val hour = parts[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
            val minute = parts[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
            val days = parts[2].split(DAY_SEPARATOR).mapNotNull { it.toIntOrNull()?.takeIf { day -> day in 1..7 } }
                .map(DayOfWeek::of)
                .toSet()
            return AlarmRequest(LocalTime.of(hour, minute), parts[4], days, parts[3].toBooleanStrictOrNull() ?: true)
        }
    }
}
