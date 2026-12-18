package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalTime

class AlarmSortTest {

    private val early = Alarm(id = 3, name = "Work", time = LocalTime.of(6, 0), enabled = true, plannedWakeAt = Instant.ofEpochSecond(300))
    private val late = Alarm(id = 1, name = "", time = LocalTime.of(9, 0), enabled = true, plannedWakeAt = Instant.ofEpochSecond(100))
    private val off = Alarm(id = 2, name = "Sport", time = LocalTime.of(7, 0), enabled = false, plannedWakeAt = Instant.ofEpochSecond(50))
    private val alarms = listOf(early, late, off)

    private fun AlarmSort.ids() = sort(alarms, naturalOrder()).map { it.id }

    @Test
    fun `the time of day is the default`() {
        assertEquals(listOf(3L, 2L, 1L), AlarmSort().ids())
        assertEquals(listOf(1L, 2L, 3L), AlarmSort(isDescending = true).ids())
    }

    @Test
    fun `the next ringing comes first, and switched off alarms stay last in both directions`() {
        assertEquals(listOf(1L, 3L, 2L), AlarmSort(AlarmSortKey.NEXT_RING).ids())
        assertEquals(listOf(3L, 1L, 2L), AlarmSort(AlarmSortKey.NEXT_RING, isDescending = true).ids())
    }

    @Test
    fun `alarms without a name stay last in both directions`() {
        assertEquals(listOf(2L, 3L, 1L), AlarmSort(AlarmSortKey.NAME).ids())
        assertEquals(listOf(3L, 2L, 1L), AlarmSort(AlarmSortKey.NAME, isDescending = true).ids())
    }

    @Test
    fun `creation follows the order the alarms were added in`() {
        assertEquals(listOf(1L, 2L, 3L), AlarmSort(AlarmSortKey.CREATED).ids())
        assertEquals(listOf(3L, 2L, 1L), AlarmSort(AlarmSortKey.CREATED, isDescending = true).ids())
    }

    @Test
    fun `equal values keep the order by time`() {
        val twin = early.copy(id = 4, time = LocalTime.of(5, 0))

        assertEquals(listOf(4L, 3L), AlarmSort(AlarmSortKey.NAME).sort(listOf(early, twin), naturalOrder()).map { it.id })
        assertEquals(listOf(4L, 3L), AlarmSort(AlarmSortKey.NAME, isDescending = true).sort(listOf(early, twin), naturalOrder()).map { it.id })
    }

    @Test
    fun `choosing the same key turns the direction, another key starts ascending`() {
        val sort = AlarmSort(AlarmSortKey.NAME)

        assertEquals(AlarmSort(AlarmSortKey.NAME, isDescending = true), sort.choose(AlarmSortKey.NAME))
        assertEquals(AlarmSort(AlarmSortKey.TIME), sort.choose(AlarmSortKey.NAME).choose(AlarmSortKey.TIME))
    }
}
