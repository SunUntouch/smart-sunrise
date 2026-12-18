package de.sununtouch.smartsunrise.alarm

import de.sununtouch.smartsunrise.data.RingingSettings
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.CountdownTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which timer a system alarm of a timer stands for, also when the settings are gone (smart-sunrise#75). */
class TimerForSystemAlarmTest {
    private val now = 1_000_000L
    private val known = CountdownTimer(id = 7, durationMillis = 60_000, endsAt = now)

    @Test
    fun `a known timer is the one that rings`() {
        val read = RingingSettings(AppSettings(timers = listOf(known)), isDefault = false)
        assertEquals(known, timerForSystemAlarm(read, id = 7, now = now))
    }

    @Test
    fun `an unknown timer in readable settings is outdated`() {
        val read = RingingSettings(AppSettings(timers = listOf(known)), isDefault = false)
        assertNull(timerForSystemAlarm(read, id = 8, now = now))
    }

    @Test
    fun `an unknown timer rings when the settings could not be read`() {
        val read = RingingSettings(AppSettings(), isDefault = true)
        val timer = timerForSystemAlarm(read, id = 8, now = now)
        assertEquals(8L, timer?.id)
        assertEquals(now, timer?.endsAt)
    }

    @Test
    fun `an unknown timer rings when the settings were reset after a damaged file`() {
        // The damaged file was replaced by the defaults: reading works, but the running timers are gone with it.
        val read = RingingSettings(AppSettings(settingsReset = true), isDefault = false)
        assertEquals(8L, timerForSystemAlarm(read, id = 8, now = now)?.id)
    }
}
