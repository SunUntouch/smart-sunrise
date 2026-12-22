package de.sununtouch.smartsunrise.ui.screenshot

import android.app.Application
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.alarm.ActiveRun
import de.sununtouch.smartsunrise.alarm.RunPhase
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.DismissTaskKind
import de.sununtouch.smartsunrise.domain.DismissTaskLevel
import de.sununtouch.smartsunrise.domain.ExtendedEffects
import de.sununtouch.smartsunrise.domain.Landscape
import de.sununtouch.smartsunrise.domain.LandscapeStyle
import de.sununtouch.smartsunrise.domain.RunStatusKind
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseTimeline
import de.sununtouch.smartsunrise.domain.forScreenReader
import de.sununtouch.smartsunrise.ui.alarm.AlarmScreen
import de.sununtouch.smartsunrise.ui.theme.SmartSunriseTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSensor
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

/** The alarm screen (#55) in its phases light, ringing, snoozed and task, portrait and landscape, at 100 and 200 %. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AlarmScreenScreenshotTest(variant: ScreenshotVariant) {

    @get:Rule
    val rule = ScreenshotRule(variant, locale = "de")

    private val now = ZonedDateTime.of(2026, 12, 15, 6, 30, 0, 0, ZoneId.of("Europe/Berlin"))
    private val lead = Duration.ofMinutes(30)

    /** A run whose light has reached [percent] of its lead at [now]. */
    private fun run(
        percent: Int,
        phase: RunPhase,
        canSnooze: Boolean,
        task: DismissTask = DismissTask(),
        name: String = "Arbeit",
        light: ScreenLight = ScreenLight(),
    ): ActiveRun {
        val start = now.toInstant().minusMillis(lead.toMillis() * percent / 100)
        val timeline = SunriseTimeline(light, start, start.plus(lead), brightnessSteps = 100)
        return ActiveRun(1, name, phase, canSnooze, timeline, task)
    }

    private fun capture(
        name: String,
        run: ActiveRun,
        statusKind: RunStatusKind?,
        isTaskShown: Boolean = false,
        isScreenReaderOn: Boolean = false,
        settleMillis: Long = 0,
        statusText: @Composable () -> String? = { null },
    ) {
        rule.capture(name, themed = false, settleMillis = settleMillis) {
            SmartSunriseTheme(darkTheme = true, seedColor = ScreenshotRule.DEFAULT_SEED) {
                val task = run.dismissTask.forScreenReader(isScreenReaderOn)
                AlarmScreen(
                    run = run,
                    statusText = statusText(),
                    statusKind = statusKind,
                    onBrightnessChange = {},
                    isTaskShown = isTaskShown,
                    task = task,
                    taskNotice = if (task.kind != run.dismissTask.kind) stringResource(R.string.task_screen_reader_notice) else null,
                    themeColor = ScreenshotRule.DEFAULT_SEED,
                    onStatusIconsDark = {},
                    onStop = {},
                    onSnooze = {},
                    onTaskSolved = {},
                    onTaskBack = {},
                    now = now,
                )
            }
        }
    }

    @Test
    fun lightAtNight() {
        capture("alarm-light-10", run(10, RunPhase.LIGHT, canSnooze = false), RunStatusKind.LIGHT) {
            stringResource(R.string.notification_run_light, "06:30")
        }
    }

    /** The sun disc rises right through the outlined Stop here (review of #55). */
    @Test
    fun lightWithTheSunBehindStop() {
        capture("alarm-light-30", run(30, RunPhase.LIGHT, canSnooze = false), RunStatusKind.LIGHT) {
            stringResource(R.string.notification_run_light, "06:30")
        }
    }

    @Test
    fun lightWithTheSunBehindStopLater() {
        capture("alarm-light-45", run(45, RunPhase.LIGHT, canSnooze = false), RunStatusKind.LIGHT) {
            stringResource(R.string.notification_run_light, "06:30")
        }
    }

    /** A long name that takes two lines, for the buttons that must stay in view on a small screen. */
    @Test
    fun ringingWithALongName() {
        val run = run(100, RunPhase.RINGING, canSnooze = true, name = "Arbeit am Montag, früher Dienst im Lager")
        capture("alarm-ringing-long-name", run, RunStatusKind.RINGING) {
            stringResource(R.string.notification_run_ringing)
        }
    }

    @Test
    fun light() {
        capture("alarm-light-60", run(60, RunPhase.LIGHT, canSnooze = false), RunStatusKind.LIGHT) {
            stringResource(R.string.notification_run_light, "06:30")
        }
    }

    @Test
    fun ringing() {
        capture("alarm-ringing", run(100, RunPhase.RINGING, canSnooze = true), RunStatusKind.RINGING) {
            stringResource(R.string.notification_run_ringing)
        }
    }

    /** The simple sun with its still landscape, whose picture is computed in the background (smart-sunrise#127). */
    @Test
    fun silhouetteOfTheSea() = captureSea("alarm-sea-silhouette-70", 70, RunPhase.LIGHT, LandscapeStyle.SILHOUETTE)

    @Test
    fun hazeOverTheSea() = captureSea("alarm-sea-haze-ringing", 100, RunPhase.RINGING, LandscapeStyle.HAZE)

    private fun captureSea(name: String, percent: Int, phase: RunPhase, style: LandscapeStyle) {
        val light = ScreenLight(extendedEffects = ExtendedEffects(sunLandscape = Landscape.SEA, sunLandscapeStyle = style))
        val status = if (phase == RunPhase.RINGING) RunStatusKind.RINGING else RunStatusKind.LIGHT
        capture(name, run(percent, phase, canSnooze = phase == RunPhase.RINGING, light = light), status, settleMillis = 1_500)
    }

    @Test
    fun snoozed() {
        capture("alarm-snoozed", run(100, RunPhase.LIGHT, canSnooze = false), RunStatusKind.SNOOZED_WITH_LIGHT) {
            stringResource(R.string.notification_run_snoozed, "06:40")
        }
    }

    @Test
    fun task() {
        val task = DismissTask(DismissTaskKind.MATH, DismissTaskLevel.MEDIUM, count = 3)
        capture("alarm-task", run(100, RunPhase.RINGING, canSnooze = true, task), RunStatusKind.RINGING, isTaskShown = true)
    }

    @Test
    fun shakeTask() {
        val sensors = ApplicationProvider.getApplicationContext<Application>().getSystemService(SensorManager::class.java)
        Shadows.shadowOf(sensors).addSensor(ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER))
        val task = DismissTask(DismissTaskKind.SHAKE, DismissTaskLevel.HARD)
        capture("alarm-task-shake", run(100, RunPhase.RINGING, canSnooze = true, task), RunStatusKind.RINGING, isTaskShown = true)
    }

    @Test
    fun sunDragTask() {
        val task = DismissTask(DismissTaskKind.SUN_DRAG, DismissTaskLevel.MEDIUM)
        capture("alarm-task-sun", run(100, RunPhase.RINGING, canSnooze = true, task), RunStatusKind.RINGING, isTaskShown = true)
    }

    @Test
    fun memoryTask() {
        val task = DismissTask(DismissTaskKind.MEMORY, DismissTaskLevel.MEDIUM)
        capture("alarm-task-memory", run(100, RunPhase.RINGING, canSnooze = true, task), RunStatusKind.RINGING, isTaskShown = true)
    }

    @Test
    fun screenReaderTask() {
        val task = DismissTask(DismissTaskKind.SUN_DRAG, DismissTaskLevel.EASY)
        capture(
            "alarm-task-screen-reader",
            run(100, RunPhase.RINGING, canSnooze = true, task),
            RunStatusKind.RINGING,
            isTaskShown = true,
            isScreenReaderOn = true,
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants(): List<Array<Any>> = ScreenshotVariant.matrix(
            devices = listOf(ScreenshotDevice.PHONE_PORTRAIT, ScreenshotDevice.PHONE_LANDSCAPE, ScreenshotDevice.PHONE_SMALL),
            darkThemes = listOf(true),
        )
    }
}
