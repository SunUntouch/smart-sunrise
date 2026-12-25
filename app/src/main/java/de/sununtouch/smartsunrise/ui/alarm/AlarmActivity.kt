package de.sununtouch.smartsunrise.ui.alarm

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.lifecycleScope
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.alarm.ActiveRun
import de.sununtouch.smartsunrise.alarm.NextRun
import de.sununtouch.smartsunrise.alarm.SunriseService
import de.sununtouch.smartsunrise.alarm.runStatusText
import de.sununtouch.smartsunrise.alarm.volumeKeyCommand
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.VolumeKeyAction
import de.sununtouch.smartsunrise.domain.forScreenReader
import de.sununtouch.smartsunrise.ui.theme.SmartSunriseTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

/** Shows the sunrise of the active run. Sound, light timing and all decisions stay in the service. */
class AlarmActivity : ComponentActivity() {

    private var volumeKeyAction = AppSettings().volumeKeyAction
    private val themeColor = mutableStateOf<Int?>(null)

    /** Whether the task that stopping needs is on the screen, instead of the buttons. Kept when the screen is rebuilt. */
    private val isTaskShown = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        // The sunrise reaches every edge, as a brighter system bar would glare in a dark room.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        val isRebuilt = savedInstanceState != null
        // A rebuilt screen still has its first intent, but the dark start is long over then.
        showOverLockScreen(turnsDisplayOn = isRebuilt || !intent.getBooleanExtra(EXTRA_KEEPS_DISPLAY_OFF, false))
        hideAlarmSystemBars()
        isTaskShown.value = if (isRebuilt) {
            savedInstanceState.getBoolean(STATE_TASK_SHOWN)
        } else {
            intent.getBooleanExtra(EXTRA_SHOW_TASK, false)
        }

        val runStore = (application as SmartSunriseApplication).container.alarmRunStore
        // Unreadable settings leave the defaults in place, as the alarm screen has to show up anyway.
        lifecycleScope.launch {
            try {
                (application as SmartSunriseApplication).container.settingsRepository.settings
                    .collect {
                        volumeKeyAction = it.volumeKeyAction
                        themeColor.value = it.themeColor
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e(TAG, "The alarm screen stopped following the settings", e)
            }
        }

        // Task and brightness belong to one run: once that run is over or another one takes over, they are gone, so that
        // nothing of an earlier ring can stop or hold up a later one, or leave it too dark to see its buttons. This runs
        // for the first time before the first frame, or the screen flashes at the system brightness.
        lifecycleScope.launch {
            var shownRunId: Long? = null
            runStore.activeRun.collect { run ->
                // The last picture stays until the next run is there, so its task must not give way to the buttons.
                if (run == null && runStore.nextRun.value == NextRun.COMING) return@collect
                val runId = run?.alarmId
                if (runId == shownRunId) return@collect
                if (shownRunId != null) isTaskShown.value = false
                if (run != null) {
                    val frame = run.timeline?.frameAt(Instant.now())
                    setAlarmScreenBrightness(frame?.brightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
                }
                shownRunId = runId
            }
        }

        // After an ended light there is nothing to show yet, so the service has to bring the run back for its task.
        // A screen rebuilt by the system has asked for that already.
        var isAwaitingRun = intent.getBooleanExtra(EXTRA_SHOW_TASK, false) &&
            runStore.activeRun.value == null &&
            runStore.runningAlarmId.value != null
        if (isAwaitingRun && !isRebuilt) SunriseService.requestTaskFromScreen(this)

        setContent {
            val run by runStore.activeRun.collectAsState()
            val nextRun by runStore.nextRun.collectAsState()
            var lastRun by remember { mutableStateOf<ActiveRun?>(null) }
            val runningAlarmId by runStore.runningAlarmId.collectAsState()
            val runningAlarm by runStore.runningAlarm.collectAsState()
            val isTaskRequested by runStore.isTaskRequested.collectAsState()
            val isSounding by runStore.isAlarmSounding.collectAsState()
            val isScreenReaderOn = rememberIsScreenReaderOn()
            BackHandler { /* Only the buttons end an alarm, so it cannot be stopped by accident. */ }
            // A stop from a notification, another app or the watch asks for the task here.
            LaunchedEffect(isTaskRequested) {
                if (isTaskRequested) {
                    isTaskShown.value = true
                    runStore.taskShown()
                }
            }

            if (run == null && (!isAwaitingRun || runningAlarmId == null)) {
                LaunchedEffect(nextRun) {
                    if (nextRun != NextRun.NONE) {
                        AppLog.i(TAG, "No active run, the alarm screen waits for the next one ($nextRun)")
                        delay(RUN_WAIT_MILLIS)
                    }
                    if (runStore.activeRun.value != null) return@LaunchedEffect
                    AppLog.i(
                        TAG,
                        "No active run (awaiting: $isAwaitingRun, running: $runningAlarmId, next: $nextRun), the alarm screen closes",
                    )
                    finish()
                }
            }
            // Between two alarms the last picture stays, as a dark screen in between would flicker. Its buttons do
            // nothing then, as they name the alarm that has ended.
            val current = run ?: lastRun.takeIf { nextRun == NextRun.COMING }
            if (current != null) {
                SideEffect { lastRun = current }
                isAwaitingRun = false
                // The status of this run in the words of its notification (AL4).
                val status = runningAlarm?.takeIf { it.alarmId == current.alarmId }?.status
                val statusText = status?.let { runStatusText(this, it) }
                val task = remember(current.dismissTask, isScreenReaderOn) {
                    current.dismissTask.forScreenReader(isScreenReaderOn)
                }
                SmartSunriseTheme(darkTheme = true, seedColor = themeColor.value) {
                    key(current.alarmId) {
                        AlarmScreen(
                            run = current,
                            statusText = statusText,
                            statusKind = status?.kind,
                            onBrightnessChange = ::setAlarmScreenBrightness,
                            isTaskShown = isTaskShown.value && current.dismissTask.isEnabled,
                            task = task,
                            taskNotice = if (task.kind != current.dismissTask.kind) {
                                stringResource(R.string.task_screen_reader_notice)
                            } else {
                                null
                            },
                            themeColor = themeColor.value,
                            onStatusIconsDark = ::setAlarmBarIconsDark,
                            onStop = {
                                if (current.dismissTask.isEnabled) {
                                    AppLog.i(TAG, "Stop pressed, the task of alarm ${current.alarmId} is shown")
                                    isTaskShown.value = true
                                } else {
                                    SunriseService.stop(this, current.alarmId)
                                }
                            },
                            onSnooze = {
                                isTaskShown.value = false
                                SunriseService.snooze(this, current.alarmId)
                            },
                            onTaskSolved = { SunriseService.stopAfterTask(this, current.alarmId) },
                            onTaskBack = {
                                isTaskShown.value = false
                                // A screen that only came up for the task closes then, instead of staying on in the dark.
                                SunriseService.sendAction(this, SunriseService.ACTION_TASK_CANCELLED)
                            },
                            isSounding = isSounding,
                        )
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_TASK_SHOWN, isTaskShown.value)
    }

    /** The Stop button of the notification, for an alarm whose stop needs its task. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The second step of a dark start, or the alert after one that failed, has to turn the display on.
        showOverLockScreen(turnsDisplayOn = !intent.getBooleanExtra(EXTRA_KEEPS_DISPLAY_OFF, false))
        if (intent.getBooleanExtra(EXTRA_SHOW_TASK, false)) isTaskShown.value = true
    }

    /** With an action set, the keys only do that and leave the volume alone, so the alarm cannot get quieter. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val run = (application as SmartSunriseApplication).container.alarmRunStore.activeRun.value
        if (!event.isVolumeKey() || volumeKeyAction == VolumeKeyAction.NONE || run == null) {
            return super.onKeyDown(keyCode, event)
        }
        if (event.repeatCount == 0) {
            when (val command = volumeKeyCommand(volumeKeyAction, run.phase, run.canSnooze)) {
                null -> Unit
                // The keys must not get around the task, so they show it instead.
                SunriseService.ACTION_STOP if run.dismissTask.isEnabled -> isTaskShown.value = true
                SunriseService.ACTION_SNOOZE -> SunriseService.snooze(this, run.alarmId)
                SunriseService.ACTION_STOP -> SunriseService.stop(this, run.alarmId)
                else -> SunriseService.sendAction(this, command)
            }
        }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (event.isVolumeKey() && volumeKeyAction != VolumeKeyAction.NONE) return true
        return super.onKeyUp(keyCode, event)
    }

    private fun KeyEvent.isVolumeKey() =
        keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN

    override fun onStart() {
        super.onStart()
        (application as SmartSunriseApplication).container.alarmRunStore.setAlarmScreenVisible(true)
    }

    override fun onStop() {
        (application as SmartSunriseApplication).container.alarmRunStore.setAlarmScreenVisible(false)
        super.onStop()
    }

    private fun showOverLockScreen(turnsDisplayOn: Boolean) {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(turnsDisplayOn)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            @Suppress("DEPRECATION")
            if (turnsDisplayOn) window.addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
    }

    companion object {
        const val EXTRA_SHOW_TASK = "show_task"

        /** Opens the screen behind a dark display, for [de.sununtouch.smartsunrise.alarm.DarkStart]. */
        const val EXTRA_KEEPS_DISPLAY_OFF = "keeps_display_off"
        private const val STATE_TASK_SHOWN = "task_shown"

        /**
         * How long the screen waits without a run. Setting one up takes a fraction of a second, and after a restart of
         * the app Android starts the service right after the screen. If it takes longer, the service opens the screen again.
         */
        private const val RUN_WAIT_MILLIS = 5_000L
        private const val TAG = "AlarmActivity"
    }
}
