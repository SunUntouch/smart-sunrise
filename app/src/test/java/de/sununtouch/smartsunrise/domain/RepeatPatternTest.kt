package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY

class RepeatPatternTest {

    @Test
    fun `no day means once`() {
        assertEquals(RepeatPattern.ONCE, RepeatPattern.of(emptySet()))
    }

    @Test
    fun `monday to friday are the weekdays`() {
        assertEquals(RepeatPattern.WEEKDAYS, RepeatPattern.of(setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY)))
    }

    @Test
    fun `saturday and sunday are the weekend`() {
        assertEquals(RepeatPattern.WEEKENDS, RepeatPattern.of(setOf(SATURDAY, SUNDAY)))
    }

    @Test
    fun `all days are daily`() {
        assertEquals(RepeatPattern.DAILY, RepeatPattern.of(DayOfWeek.entries.toSet()))
    }

    @Test
    fun `other choices are named by their days`() {
        assertEquals(RepeatPattern.CUSTOM, RepeatPattern.of(setOf(MONDAY, WEDNESDAY, FRIDAY)))
        assertEquals(RepeatPattern.CUSTOM, RepeatPattern.of(setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY)))
        assertEquals(RepeatPattern.CUSTOM, RepeatPattern.of(setOf(SUNDAY)))
        assertEquals(RepeatPattern.CUSTOM, RepeatPattern.of(DayOfWeek.entries.toSet() - SUNDAY))
    }

    @Test
    fun `days in a row form runs in the order of the week`() {
        val mondayFirst = DayOfWeek.entries.toList()
        assertEquals(
            listOf(listOf(MONDAY, TUESDAY, WEDNESDAY), listOf(FRIDAY)),
            dayRuns(setOf(FRIDAY, WEDNESDAY, MONDAY, TUESDAY), mondayFirst),
        )
    }

    @Test
    fun `a week starting on Sunday splits the weekend`() {
        val sundayFirst = listOf(SUNDAY) + DayOfWeek.entries.dropLast(1)
        assertEquals(listOf(listOf(SUNDAY), listOf(SATURDAY)), dayRuns(setOf(SATURDAY, SUNDAY), sundayFirst))
    }
}
