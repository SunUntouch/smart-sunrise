package de.sununtouch.smartsunrise.alarm

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.NextAlarmCalculator
import de.sununtouch.smartsunrise.domain.ScreenLight
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZonedDateTime

/**
 * After a restart the system has forgotten all system alarms, so an alarm would stay silent if this receiver missed one
 * of its broadcasts. The broadcasts go through the manifest to the real [SmartSunriseApplication], as on a device.
 *
 * The daily alarm of the test ended its next run during the light, so its stored run is the one after that. A restart has
 * to keep the stored run, and a change of the clock has to plan from now, which gives the next one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RescheduleReceiverTest {

    private val app = ApplicationProvider.getApplicationContext<SmartSunriseApplication>()
    private val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private lateinit var nextRun: Instant
    private lateinit var storedRun: Instant

    @Before
    fun storeAlarmWithoutSystemAlarm() {
        val now = ZonedDateTime.now()
        val alarm = Alarm(
            time = now.plusHours(1).toLocalTime().withSecond(0).withNano(0),
            repeatDays = DayOfWeek.entries.toSet(),
            enabled = true,
            screenLight = ScreenLight(enabled = false),
        )
        nextRun = NextAlarmCalculator.next(alarm, now).wakeAt
        storedRun = NextAlarmCalculator.next(alarm, nextRun.atZone(now.zone)).wakeAt
        runBlocking { app.container.alarmRepository.add(alarm.copy(plannedWakeAt = storedRun)) }
        assertNull(alarmManager.nextAlarmClock)
    }

    @Test
    fun `a restart before the first unlock brings the stored run back`() =
        assertPlansAfter(Intent.ACTION_LOCKED_BOOT_COMPLETED) { storedRun }

    @Test
    fun `a restart brings the stored run back`() = assertPlansAfter(Intent.ACTION_BOOT_COMPLETED) { storedRun }

    @Test
    fun `an update of the app brings the stored run back`() = assertPlansAfter(Intent.ACTION_MY_PACKAGE_REPLACED) { storedRun }

    @Test
    fun `a change of the clock plans from now`() = assertPlansAfter(Intent.ACTION_TIME_CHANGED) { nextRun }

    @Test
    fun `a change of the time zone plans from now`() = assertPlansAfter(Intent.ACTION_TIMEZONE_CHANGED) { nextRun }

    @Test
    fun `getting the permission for exact alarms back brings the stored run back`() =
        assertPlansAfter(AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) { storedRun }

    private fun assertPlansAfter(action: String, expected: () -> Instant) {
        app.sendBroadcast(Intent(action).setPackage(app.packageName))
        ShadowLooper.idleMainLooper()

        // The receiver plans on a thread of its own.
        val giveUpAt = System.nanoTime() + WAIT_NANOS
        while (alarmManager.nextAlarmClock == null && System.nanoTime() < giveUpAt) Thread.sleep(POLL_MILLIS)

        assertEquals(expected(), alarmManager.nextAlarmClock?.triggerTime?.let(Instant::ofEpochMilli))
    }

    private companion object {
        const val WAIT_NANOS = 5_000_000_000L
        const val POLL_MILLIS = 20L
    }
}
