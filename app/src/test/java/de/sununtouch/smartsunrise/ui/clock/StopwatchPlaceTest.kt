package de.sununtouch.smartsunrise.ui.clock

import android.app.Application
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.Stopwatch
import de.sununtouch.smartsunrise.ui.theme.SmartSunriseTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Where the time and the buttons of the stopwatch stand on an upright phone (smart-sunrise#182). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h780dp-port")
class StopwatchPlaceTest {
    @get:Rule
    val compose = createComposeRule()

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

    @After
    fun tearDown() {
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
    }

    private fun show(watch: Stopwatch) = runBlocking { repository.setStopwatch(watch) }

    /** The bounds of the element with [description], once the stored state has reached the screen. */
    private fun boundsOf(description: String): Rect {
        compose.waitUntilAtLeastOneExists(hasContentDescription(description), TIMEOUT)
        compose.waitForIdle()
        return compose.onNodeWithContentDescription(description).fetchSemanticsNode().boundsInRoot
    }

    @Test
    fun timeLeavesTheMiddleWithTheFirstLapWhileTheButtonsStay() {
        show(Stopwatch(storedMillis = FIRST))
        compose.setContent { SmartSunriseTheme { StopwatchScreen(repository, onOpenSettings = {}) } }
        val height = compose.onRoot().fetchSemanticsNode().size.height
        val time = boundsOf(Stopwatch.format(FIRST))
        val button = boundsOf(RESUME)
        // The middle below the title bar is a little below the middle of the window.
        assertEquals(0.5f, time.center.y / height, 0.06f)
        assertTrue("buttons at ${button.center.y} of $height", button.center.y > height * 0.85f)

        show(Stopwatch(storedMillis = SECOND, laps = listOf(FIRST, SECOND)))
        val movedTime = boundsOf(Stopwatch.format(SECOND))
        assertTrue("time at ${movedTime.center.y} of $height", movedTime.center.y < height * 0.25f)
        assertEquals(button, boundsOf(RESUME))
    }

    private companion object {
        const val FIRST = 36_090L
        const val SECOND = 71_110L
        const val RESUME = "Resume"
        const val TIMEOUT = 5_000L
    }
}
