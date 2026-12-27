package de.sununtouch.smartsunrise.alarm

import android.app.Service
import android.content.Intent
import android.os.Looper
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.AppContainer
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.CountdownTimer
import de.sununtouch.smartsunrise.domain.ScheduledRun
import de.sununtouch.smartsunrise.domain.ScheduledWake
import de.sununtouch.smartsunrise.domain.ScreenLight
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowService
import java.io.File
import java.time.Instant
import java.time.LocalTime

/**
 * An alarm or timer that is due in the very moment another one ends still rings: the service only ends if no other start is
 * on its way (smart-sunrise#149). The shadow plays the part of Android, which knows of such a start before the service does.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [ServiceEndTest.StartCounting::class])
class ServiceEndTest {
    private val app = ApplicationProvider.getApplicationContext<SmartSunriseApplication>()
    private val store get() = app.container.alarmRunStore
    private var controller: ServiceController<out Service>? = null
    private var gate = CompletableDeferred(Unit)

    @Before
    fun setUp() {
        newestStartId = 0
        hasPlainStop = false
        isEnded = false
    }

    @After
    fun tearDown() {
        controller?.destroy()
        app.finishPlanning()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + TIMEOUT_NANOS
        while (System.nanoTime() < end) {
            idle()
            if (condition()) return
            Thread.sleep(STEP_MILLIS)
        }
        throw AssertionError("Not reached: $what; the run is ${store.activeRun.value}")
    }

    private fun settle() = repeat(20) {
        idle()
        Thread.sleep(STEP_MILLIS)
    }

    private inline fun <reified T : Service> send(intent: Intent, startId: Int = newestStartId + 1) {
        newestStartId = maxOf(newestStartId, startId)
        val service = controller ?: Robolectric.buildService(T::class.java).create().also { controller = it }
        service.get().onStartCommand(intent, 0, startId)
    }

    private fun addAlarm() = runBlocking {
        app.container.alarmRepository.add(Alarm(time = LocalTime.of(7, 0), enabled = true, screenLight = ScreenLight(enabled = false)))
    }

    private fun runIntent(id: Long) = Intent(app, SunriseService::class.java)
        .setAction(SunriseService.ACTION_RUN).putRun(ScheduledRun(id, ScheduledWake(Instant.now())))

    @Test
    fun `an alarm due in the moment another one ends still rings`() {
        val first = addAlarm()
        val second = addAlarm()
        send<SunriseService>(runIntent(first))
        waitUntil("the first alarm") { store.activeRun.value?.alarmId == first }

        send<SunriseService>(SunriseService.stopIntent(app, first))
        // Android has taken the start of the second alarm, and the service has not seen it yet.
        val pending = ++newestStartId
        waitUntil("the end of the first alarm") { store.runningAlarmId.value == null }
        settle()
        assertFalse("the service goes on", isEnded)

        send<SunriseService>(runIntent(second), pending)
        waitUntil("the second alarm") { store.activeRun.value?.phase == RunPhase.RINGING }
        assertEquals(second, store.activeRun.value?.alarmId)

        send<SunriseService>(SunriseService.stopIntent(app, second))
        waitUntil("the end of the service") { isEnded }
        assertFalse("never without a start ID", hasPlainStop)
    }

    @Test
    fun `a start that finds nothing to do ends the service`() {
        send<SunriseService>(Intent(app, SunriseService::class.java).setAction(SunriseService.ACTION_RUN))

        waitUntil("the end of the service") { isEnded }
    }

    private fun addTimers(vararg ids: Long) {
        val endsAt = System.currentTimeMillis()
        runBlocking { app.container.settingsRepository.setTimers(ids.map { CountdownTimer(it, durationMillis = 60_000, endsAt = endsAt) }) }
    }

    @Test
    fun `a timer due in the moment another one ends still rings`() {
        addTimers(1, 2)
        send<TimerRingService>(TimerRingService.ringIntent(app, 1))
        waitUntil("the first timer") { store.ringingTimerIds.value == setOf(1L) }

        val pending = newestStartId + 2
        val stop = newestStartId + 1
        newestStartId = pending
        send<TimerRingService>(TimerRingService.stopIntent(app), stop)
        settle()
        assertFalse("the service goes on", isEnded)

        send<TimerRingService>(TimerRingService.ringIntent(app, 2), pending)
        waitUntil("the second timer") { store.ringingTimerIds.value == setOf(2L) }

        send<TimerRingService>(TimerRingService.stopIntent(app))
        waitUntil("the end of the service") { isEnded }
        assertFalse("never without a start ID", hasPlainStop)
    }

    /** Lets reading the settings wait while [gate] is closed. */
    private fun useSlowSettings() {
        val file = File(app.filesDir, "slow.preferences_pb")
        val real = PreferenceDataStoreFactory.create { file }
        val slow = object : DataStore<Preferences> by real {
            override val data = real.data.onStart { gate.await() }
        }
        AppContainer::class.java.getDeclaredField("settingsRepository\$delegate")
            .apply { isAccessible = true }
            .set(app.container, lazyOf(SettingsRepository(slow)))
    }

    @Test
    fun `a timer that is still being looked up keeps the service`() {
        useSlowSettings()
        addTimers(1, 2)
        send<TimerRingService>(TimerRingService.ringIntent(app, 1))
        waitUntil("the first timer") { store.ringingTimerIds.value == setOf(1L) }

        // Both starts have come in, but the settings of the second timer are not read yet.
        gate = CompletableDeferred()
        send<TimerRingService>(TimerRingService.ringIntent(app, 2))
        send<TimerRingService>(TimerRingService.stopIntent(app))

        assertFalse("the service goes on", isEnded)
        gate.complete(Unit)
        waitUntil("the second timer") { store.ringingTimerIds.value == setOf(2L) }
    }

    /** Ends a service like Android does: with a start ID only if that is the newest one, and without one in any case. */
    @Implements(Service::class)
    class StartCounting : ShadowService() {
        @Implementation
        public override fun stopSelfResult(startId: Int): Boolean {
            if (startId != newestStartId) return false
            isEnded = true
            return true
        }

        @Implementation
        public override fun stopSelf() {
            hasPlainStop = true
            isEnded = true
        }
    }

    private companion object {
        const val STEP_MILLIS = 20L
        const val TIMEOUT_NANOS = 8_000_000_000L

        var newestStartId = 0
        var hasPlainStop = false
        var isEnded = false
    }
}
