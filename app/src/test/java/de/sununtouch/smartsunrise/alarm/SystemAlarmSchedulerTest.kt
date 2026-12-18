package de.sununtouch.smartsunrise.alarm

import android.app.AlarmManager
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.domain.ScheduledRun
import de.sununtouch.smartsunrise.domain.ScheduledWake
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Checks which system alarms [SystemAlarmScheduler] sets: only the wake-up time may be an alarm clock,
 * so that the system shows it, and not the start of the light, as the next alarm.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SystemAlarmSchedulerTest {

    private lateinit var alarmManager: AlarmManager
    private lateinit var scheduler: SystemAlarmScheduler

    private val wakeAt = Instant.now().plus(Duration.ofHours(8)).truncatedTo(ChronoUnit.MINUTES)
    private val lightStartAt = wakeAt.minus(Duration.ofMinutes(30))

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val context = ApplicationProvider.getApplicationContext<Application>()
        alarmManager = context.getSystemService(AlarmManager::class.java)
        scheduler = SystemAlarmScheduler(context)
    }

    @Test
    fun runWithLightPhaseShowsTheWakeUpTimeAsNextAlarm() {
        scheduler.schedule(runWithLight(alarmId = 1))

        assertEquals(wakeAt.toEpochMilli(), alarmManager.nextAlarmClock?.triggerTime)
    }

    @Test
    fun runWithLightPhaseSetsAnAlarmClockAtWakeUpAndAnExactIdleAlarmAtTheLightStart() {
        scheduler.schedule(runWithLight(alarmId = 1))

        val alarms = scheduledAlarms()
        assertEquals(2, alarms.size)

        val wake = alarms.single { it.kind() == "wake" }
        assertEquals(wakeAt.toEpochMilli(), wake.triggerAtMs)
        assertNotNull(wake.alarmClockInfo)

        val start = alarms.single { it.kind() == "start" }
        assertEquals(lightStartAt.toEpochMilli(), start.triggerAtMs)
        assertEquals(AlarmManager.RTC_WAKEUP, start.type)
        assertNull(start.alarmClockInfo)
        assertTrue(start.isAllowWhileIdle)
    }

    @Test
    fun runWithoutLightPhaseSetsExactlyOneAlarmClock() {
        scheduler.schedule(ScheduledRun(1, ScheduledWake(wakeAt = wakeAt)))

        val alarm = scheduledAlarms().single()
        assertEquals("wake", alarm.kind())
        assertEquals(wakeAt.toEpochMilli(), alarm.triggerAtMs)
        assertNotNull(alarm.alarmClockInfo)
        assertEquals(wakeAt.toEpochMilli(), alarmManager.nextAlarmClock?.triggerTime)
    }

    @Test
    fun schedulingAgainReplacesThePreviousRun() {
        scheduler.schedule(runWithLight(alarmId = 1))
        val laterWake = wakeAt.plus(Duration.ofDays(1))
        scheduler.schedule(ScheduledRun(1, ScheduledWake(wakeAt = laterWake)))

        val alarm = scheduledAlarms().single()
        assertEquals("wake", alarm.kind())
        assertEquals(laterWake.toEpochMilli(), alarm.triggerAtMs)
    }

    @Test
    fun cancelRemovesBothAlarmsAndLeavesOtherAlarmsAlone() {
        scheduler.schedule(runWithLight(alarmId = 1))
        val otherWake = wakeAt.plus(Duration.ofHours(1))
        scheduler.schedule(
            ScheduledRun(2, ScheduledWake(wakeAt = otherWake, screenStartAt = otherWake.minus(Duration.ofMinutes(20)))),
        )

        scheduler.cancel(1)

        val alarms = scheduledAlarms()
        assertEquals(2, alarms.size)
        assertTrue(alarms.all { it.alarmId() == 2L })
        assertFalse(alarms.any { it.alarmId() == 1L })
        assertEquals(otherWake.toEpochMilli(), alarmManager.nextAlarmClock?.triggerTime)
    }

    private fun runWithLight(alarmId: Long) =
        ScheduledRun(alarmId, ScheduledWake(wakeAt = wakeAt, screenStartAt = lightStartAt))

    private fun scheduledAlarms(): List<ScheduledAlarm> = shadowOf(alarmManager).scheduledAlarms

    /** The data URI of the scheduler's intents is `smartsunrise://alarm/<id>/<kind>`. */
    private fun ScheduledAlarm.uriSegments(): List<String> =
        shadowOf(operation).savedIntent.data!!.pathSegments

    private fun ScheduledAlarm.alarmId(): Long = uriSegments()[0].toLong()

    private fun ScheduledAlarm.kind(): String = uriSegments()[1]
}
