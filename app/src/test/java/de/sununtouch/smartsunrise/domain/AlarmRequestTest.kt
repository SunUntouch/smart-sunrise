package de.sununtouch.smartsunrise.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalTime

class AlarmRequestTest {

    @Test
    fun `the days of Calendar become days of the week`() {
        // Calendar: 1 is Sunday, 2 is Monday, 7 is Saturday.
        val request = AlarmRequest.of(7, 30, " Work ", listOf(2, 7, 1, 9))

        assertEquals(LocalTime.of(7, 30), request?.time)
        assertEquals("Work", request?.name)
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), request?.days)
    }

    @Test
    fun `missing minutes mean the full hour, and a wrong time means no request`() {
        assertEquals(LocalTime.of(6, 0), AlarmRequest.of(6, null, null, null)?.time)
        assertNull(AlarmRequest.of(null, 30, null, null))
        assertNull(AlarmRequest.of(24, 0, null, null))
        assertNull(AlarmRequest.of(6, 60, null, null))
    }

    @Test
    fun `a request becomes a new alarm that is switched on, with the defaults of the app`() {
        val alarm = AlarmRequest(LocalTime.of(7, 0), "Gym", setOf(DayOfWeek.FRIDAY)).toAlarm()

        assertTrue(alarm.enabled)
        assertEquals("Gym", alarm.name)
        assertEquals(setOf(DayOfWeek.FRIDAY), alarm.repeatDays)
        assertEquals(Alarm.startingAt(LocalTime.of(7, 0)).screenLight, alarm.screenLight)
    }

    @Test
    fun `an alarm without light only rings`() {
        val alarm = AlarmRequest(LocalTime.of(7, 0), withLight = false).toAlarm()

        assertFalse(alarm.screenLight.enabled)
        assertTrue(alarm.enabled)
    }

    @Test
    fun `an alarm with the same time, days and name is the one asked for`() {
        val request = AlarmRequest(LocalTime.of(7, 0), "Gym")

        assertTrue(request.matches(Alarm(id = 3, time = LocalTime.of(7, 0), name = "Gym")))
        assertFalse(request.matches(Alarm(time = LocalTime.of(7, 0), name = "Gym", repeatDays = setOf(DayOfWeek.MONDAY))))
    }

    @Test
    fun `a request survives the text it is handed on as, also with separators in the name`() {
        val request = AlarmRequest(LocalTime.of(5, 45), "Early; really, early", setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY), withLight = false)

        assertEquals(request, AlarmRequest.fromText(request.toText()))
        assertNull(AlarmRequest.fromText("nonsense"))
        assertNull(AlarmRequest.fromText(null))
    }
}
