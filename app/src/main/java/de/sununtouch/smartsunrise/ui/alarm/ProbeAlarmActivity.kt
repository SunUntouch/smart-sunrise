package de.sununtouch.smartsunrise.ui.alarm

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.alarm.ActiveRun
import de.sununtouch.smartsunrise.alarm.RunPhase
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.RunStatusKind
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseTimeline
import de.sununtouch.smartsunrise.ui.theme.SmartSunriseTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import java.time.Instant

/**
 * A silent rehearsal of the alarm screen, offered by the tour (smart-sunrise#36, A5 of #6): a short sunrise, then the
 * ringing screen, with the real [AlarmScreen] but without the service, a sound or any planned alarm.
 *
 * It hides the system bars like the real alarm screen, so that Android's one-time hint "full screen is on" shows up
 * here, while the user is awake, instead of over the very first real alarm.
 */
class ProbeAlarmActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        hideAlarmSystemBars()

        // The sunrise starts when the screen opens; a rebuilt screen (rotation) continues where it was.
        val startMillis = savedInstanceState?.getLong(STATE_START) ?: System.currentTimeMillis()
        intent.putExtra(STATE_START, startMillis)
        val start = Instant.ofEpochMilli(startMillis)
        val timeline = SunriseTimeline(ScreenLight(), start, start.plusMillis(LIGHT_MILLIS), brightnessSteps = BRIGHTNESS_STEPS)
        setAlarmScreenBrightness(timeline.frameAt(Instant.now()).brightness)

        val settingsRepository = (application as SmartSunriseApplication).container.settingsRepository
        setContent {
            var phase by rememberSaveable { mutableStateOf(RunPhase.LIGHT) }
            LaunchedEffect(Unit) {
                val remaining = startMillis + LIGHT_MILLIS - System.currentTimeMillis()
                if (remaining > 0) delay(remaining)
                phase = RunPhase.RINGING
            }
            val name = stringResource(R.string.probe_alarm_name)
            val run = remember(phase, name) {
                ActiveRun(PROBE_ALARM_ID, name, phase, canSnooze = true, timeline = timeline, dismissTask = DismissTask())
            }
            val statusText = stringResource(
                if (phase == RunPhase.LIGHT) R.string.probe_alarm_status_light else R.string.probe_alarm_status_ringing,
            )
            // The colour of the user's design, as on the real alarm screen.
            val themeColor by remember { settingsRepository.settings.map { it.themeColor } }.collectAsState(initial = null)
            SmartSunriseTheme(darkTheme = true, seedColor = themeColor) {
                AlarmScreen(
                    run = run,
                    statusText = statusText,
                    statusKind = if (phase == RunPhase.LIGHT) RunStatusKind.LIGHT else RunStatusKind.RINGING,
                    onBrightnessChange = ::setAlarmScreenBrightness,
                    isTaskShown = false,
                    task = run.dismissTask,
                    taskNotice = null,
                    themeColor = themeColor,
                    onStatusIconsDark = ::setAlarmBarIconsDark,
                    // Every button only ends the rehearsal, as there is no real alarm behind it.
                    onStop = ::finish,
                    onSnooze = ::finish,
                    onTaskSolved = ::finish,
                    onTaskBack = ::finish,
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(STATE_START, intent.getLongExtra(STATE_START, System.currentTimeMillis()))
    }

    companion object {
        /** No real alarm has this id, so nothing of the rehearsal can be mixed up with one. */
        private const val PROBE_ALARM_ID = -1L

        /** Long enough to see the light rise, short enough to wait for the ringing screen. */
        private const val LIGHT_MILLIS = 15_000L
        private const val BRIGHTNESS_STEPS = 100
        private const val STATE_START = "probe_start"

        /** Opens the rehearsal over the app. */
        fun start(context: Context) {
            context.startActivity(Intent(context, ProbeAlarmActivity::class.java))
        }
    }
}
