package de.sununtouch.smartsunrise.domain

import java.time.DayOfWeek

/** The repeat days of an alarm in words, as the line under the weekday buttons of the editor names them. */
enum class RepeatPattern {
    /** No day chosen: the alarm rings once. */
    ONCE,

    /** Monday to Friday. */
    WEEKDAYS,

    /** Saturday and Sunday. */
    WEEKENDS,

    /** All seven days. */
    DAILY,

    /** Any other choice, which is named by its days. */
    CUSTOM,
    ;

    companion object {
        private val WEEKDAY_SET = DayOfWeek.entries.toSet() - DayOfWeek.SATURDAY - DayOfWeek.SUNDAY
        private val WEEKEND_SET = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

        /** Returns the pattern of [days]. */
        fun of(days: Set<DayOfWeek>): RepeatPattern = when (days) {
            emptySet<DayOfWeek>() -> ONCE
            WEEKDAY_SET -> WEEKDAYS
            WEEKEND_SET -> WEEKENDS
            DayOfWeek.entries.toSet() -> DAILY
            else -> CUSTOM
        }
    }
}

/**
 * Splits the chosen [days] into runs of days that follow each other in [order], the week as the language counts it, so
 * that three or more in a row can be named as a range such as "Mo–Fr" (as in the overview of the draft, #53).
 */
fun dayRuns(days: Set<DayOfWeek>, order: List<DayOfWeek>): List<List<DayOfWeek>> {
    val runs = mutableListOf<MutableList<DayOfWeek>>()
    var previousChosen = false
    order.forEach { day ->
        val chosen = day in days
        if (chosen) {
            if (previousChosen) runs.last().add(day) else runs.add(mutableListOf(day))
        }
        previousChosen = chosen
    }
    return runs
}
