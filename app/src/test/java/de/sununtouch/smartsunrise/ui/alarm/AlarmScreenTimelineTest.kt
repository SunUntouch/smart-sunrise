package de.sununtouch.smartsunrise.ui.alarm

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import de.sununtouch.smartsunrise.alarm.ActiveRun
import de.sununtouch.smartsunrise.alarm.RunPhase
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.RunStatusKind
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseEffect
import de.sununtouch.smartsunrise.domain.SunriseTimeline
import de.sununtouch.smartsunrise.ui.theme.SmartSunriseTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * A new timeline in the same alarm screen, as after a snooze, brings a new progress state. The colors of the texts and
 * buttons, reported here through the status bar icons, must follow it and not the progress of the old timeline
 * (smart-sunrise#15, fixed in 6748efa).
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AlarmScreenTimelineTest(private val effect: SunriseEffect) {

    @get:Rule
    val compose = createComposeRule()

    private val now = ZonedDateTime.of(2026, 12, 19, 6, 30, 0, 0, ZoneId.of("Europe/Berlin"))
    private val light = ScreenLight(effect = effect)

    /** A sunrise that starts now, so the screen is at its darkest. */
    private val starting = run(SunriseTimeline(light, now.toInstant(), now.plusMinutes(30).toInstant(), 100))

    /** A sunrise that is over, so the screen is at its brightest. */
    private val over = run(SunriseTimeline(light, now.minusMinutes(60).toInstant(), now.minusMinutes(30).toInstant(), 100))

    private fun run(timeline: SunriseTimeline) =
        ActiveRun(1, "Arbeit", RunPhase.RINGING, canSnooze = true, timeline = timeline, dismissTask = DismissTask())

    @Test
    fun `the colors follow a new timeline`() {
        val shown = mutableStateOf(over)
        var darkIcons: Boolean? = null
        compose.setContent {
            SmartSunriseTheme(darkTheme = true) {
                AlarmScreen(
                    run = shown.value,
                    statusText = null,
                    statusKind = RunStatusKind.RINGING,
                    onBrightnessChange = {},
                    isTaskShown = false,
                    task = DismissTask(),
                    taskNotice = null,
                    themeColor = null,
                    onStatusIconsDark = { darkIcons = it },
                    onStop = {},
                    onSnooze = {},
                    onTaskSolved = {},
                    onTaskBack = {},
                    now = now,
                )
            }
        }
        compose.waitForIdle()
        val whenOver = darkIcons

        shown.value = starting
        compose.waitForIdle()
        val whenStarting = darkIcons
        // Without a difference between dark and bright the test would prove nothing.
        assertNotEquals(whenOver, whenStarting)

        shown.value = over
        compose.waitForIdle()
        assertEquals(whenOver, darkIcons)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun effects() = listOf(SunriseEffect.RISING_SUN, SunriseEffect.PLASMA)
    }
}
