package de.sununtouch.smartsunrise.alarm

import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.MediaPlayer
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AutoLight
import de.sununtouch.smartsunrise.domain.AutoLightFallback
import de.sununtouch.smartsunrise.domain.LedLight
import de.sununtouch.smartsunrise.domain.ScheduledRun
import de.sununtouch.smartsunrise.domain.ScheduledWake
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunPosition
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
import org.robolectric.shadows.ShadowCameraManager
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowSystemVibrator
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** The LED, the vibration, the automatic light and a broken player never keep an alarm from ringing (smart-sunrise#152). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RunExtrasTest {
    private val app = ApplicationProvider.getApplicationContext<SmartSunriseApplication>()
    private val store get() = app.container.alarmRunStore
    private val crashes = CopyOnWriteArrayList<Throwable>()
    private var handlerBefore: Thread.UncaughtExceptionHandler? = null
    private var service: ServiceController<SunriseService>? = null

    @Before
    fun setUp() {
        uses.set(0)
        handlerBefore = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> crashes += e }
    }

    @After
    fun tearDown() {
        service?.destroy()
        app.finishPlanning()
        setZonePlaces(null)
        Thread.setDefaultUncaughtExceptionHandler(handlerBefore)
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + TIMEOUT_NANOS
        while (System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(STEP_MILLIS)
        }
        throw AssertionError("Not reached: $what; the run is ${store.activeRun.value}, crashes: $crashes")
    }

    private val alarm = Alarm(time = LocalTime.of(7, 0), enabled = true, screenLight = ScreenLight(enabled = true, leadMinutes = 30))

    private fun start(alarm: Alarm, wake: ScheduledWake) {
        val id = runBlocking { app.container.alarmRepository.add(alarm) }
        val intent = Intent(app, SunriseService::class.java).setAction(SunriseService.ACTION_RUN).putRun(ScheduledRun(id, wake))
        service = Robolectric.buildService(SunriseService::class.java, intent).also { it.get().useLooperClock() }.create().startCommand(0, 1)
    }

    /** Starts the light, waits until the extra that breaks was used, and lets the wake-up time come. */
    private fun assertRingsAfterItsLight(alarm: Alarm) {
        val now = Instant.now()
        start(alarm, ScheduledWake(now.plusSeconds(600), screenStartAt = now, ledStartAt = now.takeIf { alarm.ledLight.enabled }))
        waitUntil("the light") { store.activeRun.value?.phase == RunPhase.LIGHT }
        waitUntil("the use of the extra") { uses.get() > 0 }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(11))
        assertRings()
    }

    private fun assertRings() {
        waitUntil("ringing") { store.activeRun.value?.phase == RunPhase.RINGING }
        assertEquals(emptyList<Throwable>(), crashes.toList())
    }

    @Test
    @Config(shadows = [GoneCamera::class])
    fun `an LED that is gone while it should grow brighter`() =
        assertRingsAfterItsLight(alarm.copy(ledLight = LedLight(enabled = true, leadMinutes = 30, gradual = true)))

    @Test
    @Config(shadows = [GoneCamera::class])
    fun `an LED that is gone when it should turn on`() =
        assertRingsAfterItsLight(alarm.copy(ledLight = LedLight(enabled = true, leadMinutes = 30, gradual = false)))

    /** Robolectric has no light sensor, so the height of the sun decides, and looking up the place for that fails here. */
    @Test
    fun `an automatic light that fails`() {
        setZonePlaces(object : Map<String, SunPosition.Point> by emptyMap() {
            override fun get(key: String): SunPosition.Point? {
                uses.incrementAndGet()
                error("The place cannot be looked up")
            }
        })
        assertRingsAfterItsLight(alarm.copy(autoLight = AutoLight(enabled = true, fallback = AutoLightFallback.TIME_ZONE)))
    }

    private fun setZonePlaces(places: Map<String, SunPosition.Point>?) =
        AutoLightWatcher::class.java.getDeclaredField("places").apply { isAccessible = true }.set(null, places)

    @Test
    @Config(shadows = [BrokenVibrator::class])
    fun `a vibration that fails`() {
        start(alarm.copy(vibration = alarm.vibration.copy(enabled = true)), ScheduledWake(Instant.now()))
        waitUntil("the use of the vibration") { uses.get() > 0 }
        assertRings()
    }

    @Test
    @Config(shadows = [PlayerThatBreaksOnce::class])
    fun `a player that breaks at its start makes way for the next sound`() {
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(60_000, 0) }
        start(alarm, ScheduledWake(Instant.now()))
        waitUntil("the second sound") { uses.get() == 2 }
        assertRings()
        assertTrue("the second sound plays", PlayingSounds.newest() != null)
    }

    // The shadows extend those of Robolectric, as it keeps the link to a shadow for the tests after this one as well.
    @Implements(CameraManager::class)
    class GoneCamera : ShadowCameraManager() {
        @Implementation
        public override fun getCameraIdList(): Array<String> = arrayOf("0")

        /** Documented for an ID that is no camera any more. */
        @Suppress("UnusedParameter")
        @Implementation
        public override fun getCameraCharacteristics(id: String): CameraCharacteristics {
            uses.incrementAndGet()
            throw IllegalArgumentException("Unknown camera ID $id")
        }
    }

    @Implements(className = "android.os.SystemVibrator", isInAndroidSdk = false)
    class BrokenVibrator : ShadowSystemVibrator() {
        @Implementation
        public override fun hasAmplitudeControl(): Boolean {
            uses.incrementAndGet()
            error("The vibrator is gone")
        }
    }

    @Implements(MediaPlayer::class)
    class PlayerThatBreaksOnce : ShadowMediaPlayer() {
        @Implementation
        public override fun start() {
            check(uses.incrementAndGet() > 1) { "The player broke" }
            super.start()
        }
    }

    private companion object {
        const val STEP_MILLIS = 20L
        const val TIMEOUT_NANOS = 8_000_000_000L

        /** How often the broken extra was used, so that no test passes without it. */
        val uses = AtomicInteger()
    }
}
