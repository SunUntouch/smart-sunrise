package de.sununtouch.smartsunrise.ui.alarm

import android.app.Application
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.alarm.ActiveRun
import de.sununtouch.smartsunrise.alarm.RunPhase
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.DismissTaskKind
import de.sununtouch.smartsunrise.domain.DismissTaskLevel
import de.sununtouch.smartsunrise.domain.RunStatusKind
import de.sununtouch.smartsunrise.ui.theme.SmartSunriseTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSensor
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Every task of the alarm screen on a low phone in landscape, at 100 and 200 % font size: all of its controls are on the
 * screen without scrolling and large enough to hit, as an alarm that cannot be stopped is the worst thing the app can do
 * (smart-sunrise#55).
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w800dp-h360dp-land")
class TaskInLandscapeTest(private val fontScale: Float) {

    @get:Rule
    val compose = createComposeRule()

    private fun show(task: DismissTask, notice: String? = null) {
        val run = ActiveRun(1, "Arbeit", RunPhase.RINGING, canSnooze = true, timeline = null, dismissTask = task)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                SmartSunriseTheme(darkTheme = true) {
                    AlarmScreen(
                        run = run,
                        statusText = null,
                        statusKind = RunStatusKind.RINGING,
                        onBrightnessChange = {},
                        isTaskShown = true,
                        task = task,
                        taskNotice = notice,
                        themeColor = null,
                        onStatusIconsDark = {},
                        onStop = {},
                        onSnooze = {},
                        onTaskSolved = {},
                        onTaskBack = {},
                        now = ZonedDateTime.of(2026, 12, 15, 6, 30, 0, 0, ZoneId.of("Europe/Berlin")),
                    )
                }
            }
        }
    }

    /** Displayed as a whole inside the screen, at least [minHeight] high. */
    private fun SemanticsNodeInteraction.assertInView(minHeight: Dp = 48.dp) {
        assertIsDisplayed()
        assertHeightIsAtLeast(minHeight)
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val bounds = fetchSemanticsNode().boundsInRoot
        assertTrue("$bounds lies outside of $screen at $fontScale", screen.contains(bounds.topLeft) && screen.contains(bounds.bottomRight.copy(x = bounds.right - 1, y = bounds.bottom - 1)))
    }

    private fun assertPadInView() {
        compose.onNodeWithText("= ?", substring = true).assertInView(minHeight = 0.dp)
        compose.onNodeWithText("OK").assertInView()
        compose.onNodeWithText("0").assertInView()
        compose.onNodeWithText("7").assertInView()
        compose.onNodeWithContentDescription("Delete").assertInView()
        compose.onNodeWithText("Back").assertInView()
    }

    @Test
    fun `the sums show OK, 0 and delete`() {
        show(DismissTask(DismissTaskKind.MATH, DismissTaskLevel.HARD, count = 3))
        assertPadInView()
    }

    @Test
    fun `the sum for a screen reader shows its pad below the notice`() {
        show(
            DismissTask(DismissTaskKind.MATH, DismissTaskLevel.MEDIUM, count = 1),
            notice = "A screen reader is on, so a sum stands in for the chosen task.",
        )
        assertPadInView()
    }

    @Test
    fun `the sum that stands in for shaking without a sensor shows its pad`() {
        show(DismissTask(DismissTaskKind.SHAKE, DismissTaskLevel.HARD))
        assertPadInView()
    }

    @Test
    fun `shaking shows its count`() {
        val sensors = ApplicationProvider.getApplicationContext<Application>().getSystemService(SensorManager::class.java)
        Shadows.shadowOf(sensors).addSensor(ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER))
        show(DismissTask(DismissTaskKind.SHAKE, DismissTaskLevel.HARD))
        compose.onNodeWithText("0 of", substring = true).assertInView(minHeight = 0.dp)
        compose.onNodeWithText("Back").assertInView()
    }

    @Test
    fun `the sun task shows its whole field`() {
        show(DismissTask(DismissTaskKind.SUN_DRAG, DismissTaskLevel.HARD))
        compose.onNodeWithTag(SUN_FIELD_TAG).assertInView(minHeight = 150.dp)
        compose.onNodeWithText("Back").assertInView()
    }

    @Test
    fun `the memory task shows all of its tiles`() {
        show(DismissTask(DismissTaskKind.MEMORY, DismissTaskLevel.HARD))
        for (tile in 1..9) compose.onNodeWithContentDescription("Tile $tile").assertInView()
        compose.onNodeWithText("Back").assertInView()
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun scales(): List<Array<Any>> = listOf(arrayOf<Any>(1f), arrayOf<Any>(2f))
    }
}
