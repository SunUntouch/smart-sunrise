package de.sununtouch.smartsunrise.ui.clock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.alarm.HyperOsFocus
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.AlarmSound
import de.sununtouch.smartsunrise.domain.SliderMarks
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.CountdownTimer
import de.sununtouch.smartsunrise.ui.common.LabeledSlider
import de.sununtouch.smartsunrise.ui.common.LabeledSwitch
import de.sununtouch.smartsunrise.ui.common.TopBarTitle
import de.sununtouch.smartsunrise.ui.editor.SoundPicker
import de.sununtouch.smartsunrise.ui.editor.SoundPreviewButton
import de.sununtouch.smartsunrise.ui.editor.rememberSoundPreview
import kotlinx.coroutines.launch

private const val VOLUME_PREVIEW_MILLIS = 2_000L
private const val MILLIS_PER_SECOND = 1_000L

/** The add button works in steps of this many seconds, as a slider of single seconds would be too fine to hit. */
private const val ADD_STEP_SECONDS = 10

/** Everything about timers in one place, apart from the settings of the app. Each change is saved right away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimerSettingsScreen(repository: SettingsRepository, onClose: () -> Unit) {
    val settings by repository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val scope = rememberCoroutineScope()
    val preview = rememberSoundPreview()
    val sound = AlarmSound(uri = settings.timerSoundUri, volumePercent = settings.timerVolumePercent)
    BackHandler(onBack = onClose)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { TopBarTitle(stringResource(R.string.timer_settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TimerSettingsCard(stringResource(R.string.timer_settings_ringing)) {
                SoundPicker(
                    sound = sound,
                    preview = preview,
                    onUriChange = { uri -> scope.launch { repository.setTimerSound(uri) } },
                )
                SoundPreviewButton(sound, preview)
                HorizontalDivider()
                LabeledSlider(
                    label = stringResource(R.string.alarm_volume),
                    value = settings.timerVolumePercent,
                    range = 0..100,
                    marks = SliderMarks.of(AppSettings.DEFAULT_TIMER_VOLUME, minor = SliderMarks.PERCENT_QUARTERS),
                    valueText = stringResource(R.string.value_percent, settings.timerVolumePercent),
                    onValueChange = { percent ->
                        preview.adjustVolume(sound, percent)
                        scope.launch { repository.setTimerVolume(percent) }
                    },
                    onValueChangeFinished = { preview.stopAfter(VOLUME_PREVIEW_MILLIS) },
                )
                HorizontalDivider()
                LabeledSwitch(
                    label = stringResource(R.string.timer_settings_vibrate),
                    checked = settings.timerVibrates,
                    onCheckedChange = { vibrates -> scope.launch { repository.setTimerVibrates(vibrates) } },
                )
                LabeledSlider(
                    label = stringResource(R.string.settings_timer_ring_minutes),
                    value = settings.timerRingMinutes,
                    range = AppSettings.TIMER_RING_MINUTES_RANGE,
                    marks = SliderMarks.of(AppSettings.DEFAULT_TIMER_RING_MINUTES, minor = SliderMarks.every(5, AppSettings.TIMER_RING_MINUTES_RANGE)),
                    valueText = stringResource(R.string.value_minutes, settings.timerRingMinutes),
                    onValueChange = { minutes -> scope.launch { repository.setTimerRingMinutes(minutes) } },
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                TimerSettingsCard(stringResource(R.string.settings_notification)) {
                    LabeledSwitch(
                        label = stringResource(R.string.settings_live_update),
                        checked = settings.timerLiveUpdate,
                        onCheckedChange = { isLive -> scope.launch { repository.setTimerLiveUpdate(isLive) } },
                    )
                    // Only HyperOS has the island, so other phones get the plain text (T5).
                    // The same check as the notifications use, so the hint and the behaviour cannot disagree.
                    val context = LocalContext.current
                    val hasIsland = remember(context) { HyperOsFocus.isAvailable(context) }
                    val hint = if (hasIsland) R.string.timer_live_update_hint else R.string.timer_live_update_hint_plain
                    Text(stringResource(hint), style = MaterialTheme.typography.bodySmall)
                }
            }
            TimerSettingsCard(stringResource(R.string.timer_settings_times)) {
                LabeledSlider(
                    label = stringResource(R.string.timer_settings_add),
                    value = settings.timerAddSeconds / ADD_STEP_SECONDS,
                    range = AppSettings.TIMER_ADD_SECONDS_RANGE.first / ADD_STEP_SECONDS..
                        AppSettings.TIMER_ADD_SECONDS_RANGE.last / ADD_STEP_SECONDS,
                    marks = SliderMarks.of(AppSettings.DEFAULT_TIMER_ADD_SECONDS / ADD_STEP_SECONDS, minor = listOf(30, 120, 300).map { it / ADD_STEP_SECONDS }),
                    valueText = CountdownTimer.format(settings.timerAddSeconds * MILLIS_PER_SECOND),
                    onValueChange = { steps -> scope.launch { repository.setTimerAddSeconds(steps * ADD_STEP_SECONDS) } },
                )
                HorizontalDivider()
                settings.timerPresetMinutes.forEachIndexed { index, minutes ->
                    LabeledSlider(
                        label = stringResource(R.string.timer_settings_preset, index + 1),
                        value = minutes,
                        range = AppSettings.TIMER_PRESET_MINUTES_RANGE,
                        marks = SliderMarks.of(AppSettings.DEFAULT_TIMER_PRESETS.getOrElse(index) { 1 }, minor = listOf(15, 30, 60, 90)),
                        valueText = stringResource(R.string.value_minutes, minutes),
                        onValueChange = { value ->
                            val changed = settings.timerPresetMinutes.toMutableList().also { it[index] = value }
                            scope.launch { repository.setTimerPresetMinutes(changed) }
                        },
                    )
                }
                HorizontalDivider()
                OutlinedButton(
                    onClick = { scope.launch { repository.setTimerRecents(emptyList()) } },
                    enabled = settings.timerRecents.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.timer_settings_clear_recents))
                }
            }
        }
    }
}

@Composable
private fun TimerSettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
}
