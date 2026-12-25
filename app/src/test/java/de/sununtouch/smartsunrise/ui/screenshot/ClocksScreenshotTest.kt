package de.sununtouch.smartsunrise.ui.screenshot

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.CountdownTimer
import de.sununtouch.smartsunrise.domain.Stopwatch
import de.sununtouch.smartsunrise.domain.WorldClockDial
import de.sununtouch.smartsunrise.domain.WorldClockLayout
import de.sununtouch.smartsunrise.ui.clock.StopwatchScreen
import de.sununtouch.smartsunrise.ui.clock.TimerScreen
import de.sununtouch.smartsunrise.ui.clock.WorldClockScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * World clock, timer and stopwatch of the redesign (#57) in the screenshot matrix, in German like the draft. The
 * screens read a real settings store in a temporary folder. Menus open in popups, which the capture does not include;
 * they are checked on the emulator.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClocksScreenshotTest(variant: ScreenshotVariant) {

    @get:Rule
    val rule = ScreenshotRule(variant, locale = "de")

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + Job())

    private val repository by lazy {
        SettingsRepository(
            PreferenceDataStoreFactory.create(scope = scope) {
                folder.newFile("settings.preferences_pb").also { it.delete() }
            },
        )
    }

    private val clocks = listOf("Asia/Tokyo", "America/New_York", "Atlantic/Reykjavik", "Pacific/Auckland")

    @After
    fun tearDown() {
        // Waits for the work in the scope to end, so that none of it fails on the files the test leaves behind (smart-sunrise#77).
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
    }

    private fun worldClock(layout: WorldClockLayout, name: String) {
        runBlocking {
            repository.setWorldClocks(clocks)
            repository.setWorldClockLayout(layout)
            repository.setWorldClockDial("Pacific/Auckland", WorldClockDial.MARKS)
        }
        rule.capture(name, settleMillis = SETTLE) { WorldClockScreen(repository, onOpenSettings = {}) }
    }

    @Test
    fun worldClockList() = worldClock(WorldClockLayout.LIST, "worldclock-list")

    @Test
    fun worldClockTiles() = worldClock(WorldClockLayout.TILES, "worldclock-tiles")

    @Test
    fun worldClockMap() = worldClock(WorldClockLayout.MAP, "worldclock-map")

    @Test
    fun timerSetup() {
        runBlocking {
            repository.setTimerDuration(5 * MINUTE)
            repository.setTimerRecents(listOf(7 * MINUTE + 30_000, 25 * MINUTE))
        }
        rule.capture("timer-setup", settleMillis = SETTLE) { TimerScreen(repository, onOpenSettings = {}) }
    }

    @Test
    fun timerPaused() {
        val now = System.currentTimeMillis()
        runBlocking {
            repository.setTimers(listOf(CountdownTimer.start(1, 5 * MINUTE, now).pausedAt(now + 1_000)))
        }
        rule.capture("timer-paused", settleMillis = SETTLE) { TimerScreen(repository, onOpenSettings = {}) }
    }

    @Test
    fun stopwatchWithLaps() {
        runBlocking {
            repository.setStopwatch(Stopwatch(storedMillis = 83_450, laps = listOf(36_090, 71_110, 83_450)))
        }
        rule.capture("stopwatch-laps", settleMillis = SETTLE) { StopwatchScreen(repository, onOpenSettings = {}) }
    }

    @Test
    fun stopwatchWithoutLaps() {
        runBlocking { repository.setStopwatch(Stopwatch(storedMillis = 83_450)) }
        rule.capture("stopwatch-paused", settleMillis = SETTLE) { StopwatchScreen(repository, onOpenSettings = {}) }
    }

    companion object {
        private const val SETTLE = 1_500L
        private const val MINUTE = 60_000L

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = ScreenshotVariant.matrix()
    }
}
