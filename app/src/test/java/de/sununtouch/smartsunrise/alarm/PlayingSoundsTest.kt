package de.sununtouch.smartsunrise.alarm

import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmSound
import de.sununtouch.smartsunrise.domain.LeadSound
import de.sununtouch.smartsunrise.domain.LightPlayPulse
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseEffect
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime

class PlayingSoundsTest {

    private val alarmOwner = Any()
    private val leadOwner = Any()

    @After
    fun tearDown() {
        PlayingSounds.stopped(alarmOwner)
        PlayingSounds.stopped(leadOwner)
    }

    @Test
    fun `the sound that started last is the one to pulse with`() {
        PlayingSounds.started(leadOwner, "lead") { 100 }
        PlayingSounds.started(alarmOwner, "alarm") { 200 }

        assertEquals("alarm", PlayingSounds.newest()?.uri)
        PlayingSounds.stopped(alarmOwner)
        assertEquals("lead", PlayingSounds.newest()?.uri)
        PlayingSounds.stopped(leadOwner)
        assertNull(PlayingSounds.newest())
    }

    @Test
    fun `a released player gives no position instead of an error`() {
        PlayingSounds.started(alarmOwner, "alarm") { throw IllegalStateException("released") }

        assertNull(PlayingSounds.newest()?.positionMillis())
    }

    @Test
    fun `only a pulsing light play works out sounds ahead`() {
        val alarm = Alarm(time = LocalTime.of(7, 0), sound = AlarmSound(uri = "content://song"))
        val pulsing = ScreenLight(effect = SunriseEffect.LIGHT_PLAY, lightPlayPulse = LightPlayPulse.GENTLE)

        assertEquals(listOf("content://song"), pulseSoundUris(alarm, pulsing, DEFAULT))
        assertEquals(emptyList<String>(), pulseSoundUris(alarm, pulsing.copy(lightPlayPulse = LightPlayPulse.OFF), DEFAULT))
        assertEquals(emptyList<String>(), pulseSoundUris(alarm, pulsing.copy(effect = SunriseEffect.PLASMA), DEFAULT))
        SunriseEffect.EXTENDED.forEach { effect ->
            assertEquals(pulseSoundUris(alarm, pulsing, DEFAULT), pulseSoundUris(alarm, pulsing.copy(effect = effect), DEFAULT))
        }
        assertEquals(emptyList<String>(), pulseSoundUris(alarm, null, DEFAULT))
    }

    @Test
    fun `the system sound and the lead sound are worked out too`() {
        val alarm = Alarm(time = LocalTime.of(7, 0), sound = AlarmSound(uri = null), leadSound = LeadSound(enabled = true, uri = "content://birds"))
        val pulsing = ScreenLight(effect = SunriseEffect.LIGHT_PLAY, lightPlayPulse = LightPlayPulse.GENTLE)

        assertEquals(listOf(DEFAULT, "content://birds"), pulseSoundUris(alarm, pulsing, DEFAULT))
        // A lead sound without a sound of its own plays the system sound as well, which is worked out once.
        val both = alarm.copy(leadSound = LeadSound(enabled = true, uri = null))
        assertEquals(listOf(DEFAULT), pulseSoundUris(both, pulsing, DEFAULT))
    }

    private companion object {
        const val DEFAULT = "content://settings/system/alarm_alert"
    }
}
