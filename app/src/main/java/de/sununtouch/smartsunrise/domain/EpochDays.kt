package de.sununtouch.smartsunrise.domain

import java.time.DateTimeException
import java.time.LocalDate

/**
 * The date of a stored [epochDay], or null for a day outside the calendar. Only a changed or foreign backup holds one, and
 * as [LocalDate.ofEpochDay] throws then, one such value made everything stored beside it unreadable (smart-sunrise#171).
 */
fun epochDayOrNull(epochDay: Long): LocalDate? = try {
    LocalDate.ofEpochDay(epochDay)
} catch (_: DateTimeException) {
    null
}
