package de.sununtouch.smartsunrise.alarm

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import androidx.core.net.toUri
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
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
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

    private lateinit var context: Application
    private lateinit var alarmManager: AlarmManager
    private lateinit var scheduler: SystemAlarmScheduler

    private val wakeAt = Instant.now().plus(Duration.ofHours(8)).truncatedTo(ChronoUnit.MINUTES)
    private val lightStartAt = wakeAt.minus(Duration.ofMinutes(30))

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        context = ApplicationProvider.getApplicationContext()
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

    @Test
    fun theFollowUpStandsBesideTheRunUntilTheNextPlanningOrACancel() {
        scheduler.schedule(runWithLight(alarmId = 1))
        val day = Duration.ofDays(1)
        val next = ScheduledRun(1, ScheduledWake(wakeAt = wakeAt.plus(day), screenStartAt = lightStartAt.plus(day)))

        scheduler.scheduleFollowUp(next)
        scheduler.scheduleFollowUp(next)
        assertEquals(setOf("start", "wake", "next-start", "next-wake"), scheduledAlarms().map { it.kind() }.toSet())
        assertEquals(4, scheduledAlarms().size)
        assertEquals(wakeAt.toEpochMilli(), alarmManager.nextAlarmClock?.triggerTime)

        scheduler.schedule(next)
        assertEquals(setOf("start", "wake"), scheduledAlarms().map { it.kind() }.toSet())

        scheduler.scheduleFollowUp(next)
        scheduler.cancel(1)
        assertTrue(scheduledAlarms().isEmpty())
    }

    /**
     * Two plannings on different threads (smart-sunrise#103): one has fetched the pending intent of the light start and
     * sets its system alarm only after the other took the run back. That system alarm has to stay reachable for a
     * later cancel, which it is not if cancelling also cancelled the pending intent.
     *
     * Robolectric compares pending intents by their content, not as records of the system, so it shows only that the
     * cancel still reaches such a system alarm. That planning again does not replace one of a cancelled pending intent
     * shows on a device only.
     */
    @Test
    fun aSystemAlarmSetWithAPendingIntentFetchedBeforeACancelCanStillBeCancelled() {
        scheduler.schedule(runWithLight(alarmId = 1))
        val heldByOtherPlanning = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, AlarmReceiver::class.java).setData("smartsunrise://alarm/1/start".toUri()),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )!!

        scheduler.cancel(1)
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, lightStartAt.toEpochMilli(), heldByOtherPlanning)
        scheduler.cancel(1)

        assertTrue(scheduledAlarms().isEmpty())
    }

    /** The process can die between any two calls to the system, which was seen while restoring a backup (smart-sunrise#173). */
    @Test
    @Config(shadows = [WatchedAlarms::class])
    fun planningAgainNeverLeavesTheAlarmWithoutASystemAlarm() {
        val day = Duration.ofDays(1)
        val next = ScheduledRun(1, ScheduledWake(wakeAt = wakeAt.plus(day), screenStartAt = lightStartAt.plus(day)))
        scheduler.schedule(runWithLight(alarmId = 1))
        WatchedAlarms.alarmsAfterEachCall.clear()

        scheduler.schedule(next)
        scheduler.scheduleFollowUp(next)
        scheduler.schedule(next)

        assertTrue(WatchedAlarms.alarmsAfterEachCall.isNotEmpty())
        assertTrue(WatchedAlarms.alarmsAfterEachCall.toString(), WatchedAlarms.alarmsAfterEachCall.all { "wake" in it })
    }

    /** A run without light replaces one with light, whose earlier start must not stay behind. */
    @Test
    fun planningAgainWithoutLightTakesTheOldLightStartBack() {
        scheduler.schedule(runWithLight(alarmId = 1))

        scheduler.schedule(ScheduledRun(1, ScheduledWake(wakeAt = wakeAt, screenStartAt = null)))

        assertEquals(listOf("wake"), scheduledAlarms().map { it.kind() })
    }

    /** Android 12 without the permission for exact alarms (smart-sunrise#146). */
    @Test
    @Config(shadows = [NoExactAlarms::class])
    fun withoutThePermissionForExactAlarmsPlanningDoesNotThrow() {
        scheduler.schedule(runWithLight(alarmId = 1))
        scheduler.scheduleFollowUp(runWithLight(alarmId = 1))

        assertTrue(scheduledAlarms().isEmpty())
    }

    @Implements(AlarmManager::class)
    class NoExactAlarms : ShadowAlarmManager() {
        @Suppress("UnusedParameter")
        @Implementation
        public override fun setAlarmClock(info: AlarmManager.AlarmClockInfo, operation: PendingIntent): Unit =
            throw SecurityException("needs to hold SCHEDULE_EXACT_ALARM")
    }

    /**
     * Notes which kinds of system alarms exist after each call that changes them. Robolectric cancels before it sets, the
     * system replaces a system alarm in one step, so that cancel does not count.
     */
    @Implements(AlarmManager::class)
    class WatchedAlarms : ShadowAlarmManager() {
        @Implementation
        public override fun setAlarmClock(info: AlarmManager.AlarmClockInfo, operation: PendingIntent) {
            replacing = true
            super.setAlarmClock(info, operation)
            replacing = false
            note()
        }

        @Implementation
        public override fun cancel(operation: PendingIntent) {
            super.cancel(operation)
            if (!replacing) note()
        }

        private fun note() {
            alarmsAfterEachCall += scheduledAlarms.map { shadowOf(it.operation).savedIntent.data!!.lastPathSegment!! }
        }

        companion object {
            private var replacing = false
            val alarmsAfterEachCall = mutableListOf<List<String>>()
        }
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
