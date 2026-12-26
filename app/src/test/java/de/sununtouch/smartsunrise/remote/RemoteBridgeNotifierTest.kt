package de.sununtouch.smartsunrise.remote

import android.app.Application
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.alarm.AlarmRunStore
import de.sununtouch.smartsunrise.alarm.SunriseService
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AppSettings
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalTime

/** The broadcasts to the bridge app, and the way of the remote control to the run. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RemoteBridgeNotifierTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val harness = RemoteHarness()

    private var settings = AppSettings(remoteGroup1Enabled = true)

    /** What was sent, with the receiver permission, and handed on to Android. */
    private val sent = mutableListOf<Pair<Intent, String>>()

    private val notifier = RemoteBridgeNotifier(context, { settings }) { intent, permission ->
        sent += intent to permission
        context.sendBroadcast(intent, permission)
    }

    @After
    fun tearDown() = harness.close()

    private fun installBridge() {
        val info = PackageInfo().apply {
            packageName = RemoteBridgeNotifier.bridgePackage(context.packageName)
            applicationInfo = ApplicationInfo().apply { packageName = RemoteBridgeNotifier.bridgePackage(context.packageName) }
        }
        shadowOf(context.packageManager).installPackage(info)
    }

    private fun broadcasts(): List<Intent> = shadowOf(context).broadcastIntents

    @Test
    fun aChangeGoesOutToTheBridgeOnlyWithThePermission() = runTest {
        installBridge()

        notifier.notifyChanged()

        val (intent, permission) = sent.single()
        assertEquals(RemoteBridgeNotifier.ACTION_CHANGED, intent.action)
        assertEquals(RemoteBridgeNotifier.bridgePackage(context.packageName), intent.`package`)
        assertEquals("${context.packageName}.permission.REMOTE_CONTROL", permission)
        assertEquals(RemoteBridgeNotifier.ACTION_CHANGED, broadcasts().single().action)
    }

    @Test
    fun aConfirmationNamesTheCommand() = runTest {
        installBridge()

        notifier.notifyConfirmed("c-4")

        val intent = broadcasts().single()
        assertEquals(RemoteBridgeNotifier.ACTION_CONFIRMED, intent.action)
        assertEquals("c-4", intent.getStringExtra(RemoteBridgeNotifier.EXTRA_COMMAND_ID))
        assertEquals(RemoteBridgeNotifier.remoteControlPermission(context.packageName), sent.single().second)
    }

    @Test
    fun nothingGoesOutWithoutTheBridge() = runTest {
        notifier.notifyChanged()
        notifier.notifyConfirmed("c-4")

        assertTrue(sent.isEmpty())
        assertTrue(broadcasts().isEmpty())
    }

    @Test
    fun nothingGoesOutWhileReadingIsOff() = runTest {
        installBridge()
        settings = settings.copy(remoteGroup1Enabled = false)

        notifier.notifyChanged()
        notifier.notifyConfirmed("c-4")

        assertTrue(broadcasts().isEmpty())
    }

    @Test
    fun approvingAndRejectingTellTheBridge() = runTest {
        installBridge()
        val decided = mutableListOf<String>()
        val executor = RemoteCommandExecutor(
            harness.controller,
            harness.repository,
            harness.runPort,
            RemoteStateStore(harness.directory),
            { harness.settings.copy(remoteGuardHours = 12) },
            onDecided = { decided += it; notifier.notifyConfirmed(it) },
        ) { harness.now }
        val id = harness.controller.create(
            Alarm(time = LocalTime.of(7, 0), repeatDays = setOf(DayOfWeek.MONDAY), enabled = true),
        )
        executor.execute(harness.command("alarm.disable", mapOf("alarmId" to id), id = "a"))
        executor.execute(harness.command("alarm.skip_next", mapOf("alarmId" to id), id = "b"))
        assertTrue(decided.isEmpty())

        executor.approve("a")
        executor.reject("b")

        assertEquals(listOf("a", "b"), decided)
        assertEquals(listOf("a", "b"), broadcasts().map { it.getStringExtra(RemoteBridgeNotifier.EXTRA_COMMAND_ID) })
    }

    @Test
    fun anAlarmWhoseLightWasEndedHasNotRungYet() {
        val runStore = AlarmRunStore()
        val port = SunriseRemoteRunPort(context, runStore)
        assertNull(port.currentRun())

        // Ending the light publishes no run any more, while the service still waits for the wake-up time.
        runStore.setRunningAlarm(5)
        assertEquals(CurrentRun(5, CurrentRun.LIGHT, canEndLight = false), port.currentRun())

        runStore.darkSnoozeAlarmId = 5
        assertEquals(CurrentRun(5, CurrentRun.SNOOZED), port.currentRun())
    }

    @Test
    fun theEndOfTheLightNamesItsAlarm() {
        SunriseRemoteRunPort(context, AlarmRunStore()).endLight(5)

        val intent = shadowOf(context).nextStartedService
        assertEquals(SunriseService.ACTION_END_LIGHT, intent.action)
        assertEquals(5L, intent.getLongExtra("alarm_id", -1))
        assertNull(shadowOf(context).nextStartedService)
    }

    @Test
    fun aServiceThatAndroidDoesNotLetStartWasNotReached() {
        val refusing = object : ContextWrapper(context) {
            override fun startService(service: Intent?): ComponentName = error("Not allowed to start service")
        }
        val port = SunriseRemoteRunPort(refusing, AlarmRunStore())

        assertFalse(port.snooze(5))
        assertFalse(port.endLight(5))
        assertFalse(port.stop(5))
        assertTrue(SunriseRemoteRunPort(context, AlarmRunStore()).stop(5))
    }

    @Test
    fun `each build talks to the bridge with its own suffix`() {
        assertEquals("de.sununtouch.smartsunrise.bridge", RemoteBridgeNotifier.bridgePackage("de.sununtouch.smartsunrise"))
        assertEquals("de.sununtouch.smartsunrise.bridge.debug", RemoteBridgeNotifier.bridgePackage("de.sununtouch.smartsunrise.debug"))
        assertEquals(
            "de.sununtouch.smartsunrise.debug.permission.REMOTE_CONTROL",
            RemoteBridgeNotifier.remoteControlPermission("de.sununtouch.smartsunrise.debug"),
        )
    }
}
