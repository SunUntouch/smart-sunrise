package de.sununtouch.smartsunrise.ui.alarm

import android.content.Intent
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.alarm.ActiveRun
import de.sununtouch.smartsunrise.alarm.AlarmRunStore
import de.sununtouch.smartsunrise.alarm.RunPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** When the alarm screen closes, and when it waits for a run instead (smart-sunrise#62, smart-sunrise#71). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class AlarmActivityRunTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val store: AlarmRunStore
        get() = ApplicationProvider.getApplicationContext<SmartSunriseApplication>().container.alarmRunStore

    private fun active(id: Long) = ActiveRun(id, "Alarm $id", RunPhase.RINGING, canSnooze = true, timeline = null)

    private fun withScreen(block: (AlarmActivity) -> Unit) {
        ActivityScenario.launch(AlarmActivity::class.java).use { scenario ->
            lateinit var activity: AlarmActivity
            scenario.onActivity { activity = it }
            block(activity)
        }
    }

    @Test
    fun `the screen stays open when the next alarm takes over`() {
        store.publish(active(1))
        withScreen { activity ->
            compose.onNodeWithText("Alarm 1").assertIsDisplayed()
            activity.window.attributes = activity.window.attributes.apply { screenBrightness = 0.01f }

            store.publish(null, isNextComing = true)
            compose.waitForIdle()
            assertFalse(activity.isFinishing)
            compose.onNodeWithText("Alarm 1").assertIsDisplayed()

            store.publish(active(2))
            compose.waitForIdle()
            assertFalse(activity.isFinishing)
            compose.onNodeWithText("Alarm 2").assertIsDisplayed()
            // Nothing of the light of the alarm before is left, or the buttons could be too dark to see.
            assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, activity.window.attributes.screenBrightness)
        }
    }

    @Test
    fun `the screen closes at once when no alarm follows`() {
        store.publish(active(1))
        withScreen { activity ->
            compose.waitForIdle()
            store.publish(null)
            compose.waitForIdle()
            assertTrue(activity.isFinishing)
        }
    }

    @Test
    fun `the screen closes when the announced alarm does not come after all`() {
        store.publish(active(1))
        withScreen { activity ->
            compose.waitForIdle()
            store.publish(null, isNextComing = true)
            compose.waitForIdle()
            store.expectRun(false)
            compose.waitForIdle()
            assertTrue(activity.isFinishing)
        }
    }

    @Test
    fun `after a restart of the app the screen waits for the service`() {
        withScreen { activity ->
            compose.mainClock.autoAdvance = false
            compose.mainClock.advanceTimeBy(1_000)
            assertFalse(activity.isFinishing)

            store.publish(active(1))
            compose.mainClock.autoAdvance = true
            compose.onNodeWithText("Alarm 1").assertIsDisplayed()
            assertFalse(activity.isFinishing)
        }
    }

    private val darkStart: Intent
        get() = Intent(ApplicationProvider.getApplicationContext(), AlarmActivity::class.java)
            .putExtra(AlarmActivity.EXTRA_KEEPS_DISPLAY_OFF, true)

    /** The second step of a dark start and the alert after a failed one both come without the extra (smart-sunrise#132). */
    @Test
    fun `a screen that started dark turns the display on with the next intent`() {
        store.publish(active(1))
        ActivityScenario.launch<AlarmActivity>(darkStart).use { scenario ->
            scenario.onActivity { activity ->
                assertFalse(shadowOf(activity).turnScreenOn)
                InstrumentationRegistry.getInstrumentation()
                    .callActivityOnNewIntent(activity, Intent(activity, AlarmActivity::class.java))
                assertTrue(shadowOf(activity).turnScreenOn)
            }
        }
    }

    @Test
    fun `a screen that started dark and gets rebuilt turns the display on`() {
        store.publish(active(1))
        ActivityScenario.launch<AlarmActivity>(darkStart).use { scenario ->
            scenario.recreate()
            scenario.onActivity { assertTrue(shadowOf(it).turnScreenOn) }
        }
    }

    @Test
    fun `without any run the screen closes after a moment`() {
        withScreen { activity ->
            compose.mainClock.advanceTimeBy(6_000)
            compose.waitForIdle()
            assertTrue(activity.isFinishing)
        }
    }
}
