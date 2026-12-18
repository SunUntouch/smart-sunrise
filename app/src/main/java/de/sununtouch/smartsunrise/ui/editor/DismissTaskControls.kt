package de.sununtouch.smartsunrise.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.DismissTask
import de.sununtouch.smartsunrise.domain.DismissTaskKind
import de.sununtouch.smartsunrise.domain.DismissTaskLevel
import de.sununtouch.smartsunrise.ui.alarm.DismissTaskPanel
import de.sununtouch.smartsunrise.domain.SliderMarks
import de.sununtouch.smartsunrise.ui.common.LabeledSlider
import de.sununtouch.smartsunrise.ui.common.LabeledSwitch

/** The task that stopping the alarm needs: the kind, how hard it is, and a way to try it out right here. */
@Composable
internal fun DismissTaskSection(task: DismissTask, themeColor: Int?, onChange: (DismissTask) -> Unit) {
    var isTrying by rememberSaveable { mutableStateOf(false) }
    var wasSolved by rememberSaveable { mutableStateOf(false) }

    ChoiceDropdown(
        label = stringResource(R.string.dismiss_task),
        options = DismissTaskKind.entries,
        selected = task.kind,
        optionLabel = { stringResource(it.labelRes()) },
        onSelect = { kind ->
            wasSolved = false
            onChange(task.copy(kind = kind))
        },
    )
    Text(stringResource(R.string.dismiss_task_hint), style = MaterialTheme.typography.bodySmall)
    if (!task.isEnabled) return

    Text(stringResource(R.string.dismiss_task_level), style = MaterialTheme.typography.bodyLarge)
    ChoiceRow(
        options = DismissTaskLevel.entries,
        selected = task.level,
        label = { stringResource(it.labelRes()) },
        onSelect = { level -> onChange(task.copy(level = level)) },
    )
    if (task.kind == DismissTaskKind.MATH) {
        Text(stringResource(R.string.dismiss_task_count), style = MaterialTheme.typography.bodyLarge)
        ChoiceRow(
            options = DismissTask.COUNT_RANGE.toList(),
            selected = task.count,
            label = { it.toString() },
            onSelect = { count -> onChange(task.copy(count = count)) },
        )
    }
    if (task.kind == DismissTaskKind.MEMORY) {
        LabeledSwitch(
            label = stringResource(R.string.dismiss_task_sounds),
            checked = task.sounds,
            onCheckedChange = { sounds -> onChange(task.copy(sounds = sounds)) },
        )
        if (task.sounds) {
            LabeledSlider(
                label = stringResource(R.string.dismiss_task_sound_volume),
                value = task.soundVolumePercent,
                range = DismissTask.SOUND_VOLUME_RANGE,
                marks = SliderMarks.of(DismissTask.DEFAULT_SOUND_VOLUME),
                valueText = stringResource(R.string.value_percent, task.soundVolumePercent),
                onValueChange = { percent -> onChange(task.copy(soundVolumePercent = percent)) },
            )
        }
    }
    OutlinedButton(onClick = { isTrying = true }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(if (wasSolved) R.string.dismiss_task_tried else R.string.dismiss_task_try))
    }

    if (isTrying) {
        Dialog(
            onDismissRequest = { isTrying = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            // Dark like the alarm screen, where the task is seen for real.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                DismissTaskPanel(
                    task = task,
                    themeColor = themeColor,
                    onSolved = {
                        wasSolved = true
                        isTrying = false
                    },
                    onBack = { isTrying = false },
                    modifier = Modifier.widthIn(max = 480.dp),
                )
            }
        }
    }
}

@Composable
internal fun dismissTaskSummary(task: DismissTask): String =
    if (task.isEnabled) {
        "${stringResource(task.kind.labelRes())} · ${stringResource(task.level.labelRes())}"
    } else {
        stringResource(R.string.dismiss_task_none)
    }

internal fun DismissTaskKind.labelRes(): Int = when (this) {
    DismissTaskKind.NONE -> R.string.dismiss_task_none
    DismissTaskKind.MATH -> R.string.dismiss_task_math
    DismissTaskKind.SUN_DRAG -> R.string.dismiss_task_sun
    DismissTaskKind.MEMORY -> R.string.dismiss_task_memory
    DismissTaskKind.SHAKE -> R.string.dismiss_task_shake
}

private fun DismissTaskLevel.labelRes(): Int = when (this) {
    DismissTaskLevel.EASY -> R.string.dismiss_task_easy
    DismissTaskLevel.MEDIUM -> R.string.dismiss_task_medium
    DismissTaskLevel.HARD -> R.string.dismiss_task_hard
}
