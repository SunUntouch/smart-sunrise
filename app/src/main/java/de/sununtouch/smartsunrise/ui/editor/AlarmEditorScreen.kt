package de.sununtouch.smartsunrise.ui.editor

import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TimePickerDialogDefaults
import androidx.compose.material3.TimePickerDisplayMode
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.alarm.BundledSound
import de.sununtouch.smartsunrise.alarm.TorchController
import de.sununtouch.smartsunrise.alarm.VibrationController
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmSound
import de.sununtouch.smartsunrise.domain.AlarmVibration
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.DismissTaskKind
import de.sununtouch.smartsunrise.domain.ExtendedEffects
import de.sununtouch.smartsunrise.domain.FractalQuality
import de.sununtouch.smartsunrise.domain.Landscape
import de.sununtouch.smartsunrise.domain.LandscapeStyle
import de.sununtouch.smartsunrise.domain.LeadSound
import de.sununtouch.smartsunrise.domain.LedLight
import de.sununtouch.smartsunrise.domain.LightPlayPulse
import de.sununtouch.smartsunrise.domain.LightPlayScale
import de.sununtouch.smartsunrise.domain.LightPlayStyle
import de.sununtouch.smartsunrise.domain.MandelbrotZoom
import de.sununtouch.smartsunrise.domain.RepeatPattern
import de.sununtouch.smartsunrise.domain.RingBehavior
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.ShaderTuning
import de.sununtouch.smartsunrise.domain.SliderMarks
import de.sununtouch.smartsunrise.domain.Steps
import de.sununtouch.smartsunrise.domain.SunDirection
import de.sununtouch.smartsunrise.domain.SunSizeMode
import de.sununtouch.smartsunrise.domain.SunStyle
import de.sununtouch.smartsunrise.domain.SunriseEffect
import de.sununtouch.smartsunrise.domain.SunriseVariation
import de.sununtouch.smartsunrise.domain.TimeEntry
import de.sununtouch.smartsunrise.domain.TutorialTarget
import de.sununtouch.smartsunrise.domain.TypeGrowth
import de.sununtouch.smartsunrise.ui.common.LabeledSlider
import de.sununtouch.smartsunrise.ui.common.LabeledSwitch
import de.sununtouch.smartsunrise.ui.common.SaveFailedDialog
import de.sununtouch.smartsunrise.ui.common.dayName
import de.sununtouch.smartsunrise.ui.common.formatMinutesSeconds
import de.sununtouch.smartsunrise.ui.common.formatTime
import de.sununtouch.smartsunrise.ui.common.fullDayName
import de.sununtouch.smartsunrise.ui.common.orderedWeekDays
import de.sununtouch.smartsunrise.ui.common.repeatSummary
import de.sununtouch.smartsunrise.ui.lightplay.LightPlaySupport
import de.sununtouch.smartsunrise.ui.theme.AppDimens
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import de.sununtouch.smartsunrise.ui.tutorial.LocalTutorial
import de.sununtouch.smartsunrise.ui.tutorial.tutorialTarget
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalTime
import kotlin.random.Random

private const val MAX_SNOOZE_MINUTES = 60
private const val MAX_RING_MINUTES = 30
private const val MAX_PAUSE_MINUTES = 30
private const val MAX_LEAD_MINUTES = 100
private const val MAX_FADE_IN_SECONDS = 300

// The ranges the sliders shade as recommended, which a line under each slider names in words.
private val RECOMMENDED_SNOOZE_MINUTES = 5..10
private val RECOMMENDED_PAUSE_MINUTES = 5..10
private val RECOMMENDED_LIGHT_LEAD_MINUTES = 20..40
private val RECOMMENDED_SOUND_LEAD_MINUTES = 5..15
private val RECOMMENDED_FADE_IN_SECONDS = 30..60

/** A new alarm, whose values the sliders mark as their defaults. */
private val DEFAULT_ALARM = Alarm(time = LocalTime.MIDNIGHT)
private const val VOLUME_PREVIEW_MILLIS = 3_000L
private const val LED_PREVIEW_MILLIS = 500L

/** From this width on, and below [TWO_COLUMNS_MAX_HEIGHT], the editor puts the time beside the sections (E8). */
private val TWO_COLUMNS_MIN_WIDTH = 600.dp

/** Only a low window, such as a phone in landscape, has the room beside rather than below; a tablet stays in one column. */
private val TWO_COLUMNS_MAX_HEIGHT = 480.dp

/** The width of the column with time, name and days in landscape, as in the draft. */
private val HEADER_COLUMN_WIDTH = 330.dp

/** The widest a weekday segment gets, so that the days do not grow with a wide screen (E2, K4). */
private val DAY_SEGMENT_MAX_WIDTH = 56.dp
private val DAY_SEGMENT_HEIGHT = 48.dp
private val DAY_SEGMENT_GAP = 2.dp
private const val DAY_LABEL_SP = 14f

/** Above this font scale, "Save" becomes a check mark, so that the title keeps some room (V4). */
private const val SAVE_ICON_FONT_SCALE = 1.3f

/**
 * The width of the dial of Material 3, which the typing mode of the time dialog keeps as well: the dialog is as wide as
 * its content, and the narrower typing fields cut off "OK" at 200 % (#93).
 */
private val TIME_DIALOG_CONTENT_MIN_WIDTH = 256.dp

/** Edits a copy of an alarm, which only becomes real when it is saved. Each card holds one topic. */
@Composable
fun AlarmEditorScreen(
    viewModel: AlarmEditorViewModel,
    settingsRepository: SettingsRepository,
    onClose: () -> Unit,
) {
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val isMissing by viewModel.isMissing.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // An empty editor of an alarm that does not exist could do nothing, so it goes back to the list with a word why.
    LaunchedEffect(isMissing) {
        if (isMissing) {
            Toast.makeText(context, R.string.editor_alarm_missing, Toast.LENGTH_SHORT).show()
            onClose()
        }
    }
    val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var showSaveDialog by rememberSaveable { mutableStateOf(false) }

    val closeOrAsk = {
        if (viewModel.hasUnsavedChanges) showDiscardDialog = true else onClose()
    }
    BackHandler(onBack = closeOrAsk)

    // The tour explains the time itself first, and a dialog would cover what it points at.
    val tourRuns = LocalTutorial.current?.isRunning == true
    val hasSaveFailed by viewModel.hasSaveFailed.collectAsStateWithLifecycle()
    if (hasSaveFailed) SaveFailedDialog(onDismiss = viewModel::saveFailureShown)

    AlarmEditorLayout(
        alarm = draft,
        title = stringResource(
            when {
                viewModel.isCopy -> R.string.alarm_copy_title
                viewModel.isNew -> R.string.alarm_add
                else -> R.string.editor_title_edit
            },
        ),
        simpleEditor = settings.simpleEditor,
        themeColor = settings.themeColor,
        opensTimePicker = viewModel.opensTimePickerAtStart && !tourRuns,
        onEdit = viewModel::edit,
        onBack = closeOrAsk,
        onDelete = if (!viewModel.isNew && draft?.canBeDeleted == true) {
            { showDeleteDialog = true }
        } else {
            null
        },
        onSave = { viewModel.saveOrAsk(settings.askOnSave, onAsk = { showSaveDialog = true }, onDone = onClose) },
    )

    if (showSaveDialog) {
        // An explicit choice, so that nobody ends up with an alarm in another state than expected.
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            text = { Text(stringResource(R.string.alarm_save_question)) },
            confirmButton = {
                TextButton(onClick = { showSaveDialog = false; viewModel.save(enabled = true, onClose) }) {
                    Text(stringResource(R.string.alarm_save_on))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false; viewModel.save(enabled = false, onClose) }) {
                    Text(stringResource(R.string.alarm_save_off))
                }
            },
        )
    }
    if (showDiscardDialog) {
        ConfirmDialog(
            text = stringResource(R.string.alarm_discard_question),
            confirmText = stringResource(R.string.action_discard),
            onConfirm = onClose,
            onDismiss = { showDiscardDialog = false },
        )
    }
    if (showDeleteDialog) {
        ConfirmDialog(
            text = stringResource(R.string.alarm_delete_question),
            confirmText = stringResource(R.string.action_delete),
            onConfirm = {
                showDeleteDialog = false
                viewModel.delete(onClose)
            },
            onDismiss = { showDeleteDialog = false },
        )
    }
}

/**
 * The editor without its view model, so that it can also be shown in a test. In a low, wide window (a phone in
 * landscape) the time, name and days stand in a column on the left and the settings on the right, each scrolling on
 * its own; otherwise everything is one column of at most [AppDimens.maxContentWidth], which also fits into a pane of a
 * two-pane layout.
 *
 * @param alarm The edited alarm, or null while it loads.
 * @param title The short title of the top bar.
 * @param simpleEditor Whether the simple editor is the setting; the user can still show all settings for this alarm.
 * @param opensTimePicker Opens the time picker once when the editor comes up.
 * @param onDelete Deletes the alarm, or null if it cannot be deleted.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AlarmEditorLayout(
    alarm: Alarm?,
    title: String,
    simpleEditor: Boolean,
    themeColor: Int?,
    opensTimePicker: Boolean,
    onEdit: ((Alarm) -> Alarm) -> Unit,
    onBack: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: () -> Unit,
) {
    // For this alarm only: the simple view stays the setting, and comes back the next time.
    var showsAllSettings by rememberSaveable { mutableStateOf(false) }
    // The display cutout counts as well, which in landscape lies at the side of the content.
    val cutout = WindowInsets.displayCutout
    Scaffold(
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(cutout),
        topBar = {
            TopAppBar(
                windowInsets = TopAppBarDefaults.windowInsets.union(
                    cutout.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
                ),
                // Back, delete and save leave little room, so a large font ends the title in "…" (F4). Copying is in
                // the menu of the alarm in the list, as the draft keeps this bar to these three.
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    // In the bar in both editors, so that it is found without scrolling, and asks before it deletes.
                    onDelete?.let {
                        IconButton(onClick = it) {
                            Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.action_delete))
                        }
                    }
                    SaveButton(onSave)
                },
            )
        },
    ) { padding ->
        if (alarm == null) return@Scaffold
        // Measured without the keyboard, so that typing the name does not switch between one and two columns.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
        ) {
            EditorColumns(
                twoColumns = maxWidth >= TWO_COLUMNS_MIN_WIDTH && maxHeight < TWO_COLUMNS_MAX_HEIGHT,
                modifier = Modifier.imePadding(),
                header = { HeaderSection(alarm, opensTimePicker, onEdit) },
                sections = {
                    if (simpleEditor && !showsAllSettings) {
                        SimpleSection(alarm, onEdit)
                        TextButton(onClick = { showsAllSettings = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.editor_show_all), textAlign = TextAlign.Center)
                        }
                    } else {
                        FullSections(alarm, themeColor, onEdit)
                    }
                },
            )
        }
    }
}

/** "Save" as a filled button at the end of the top bar (E3), and as a check mark with a large font (V4). */
@Composable
private fun SaveButton(onSave: () -> Unit) {
    val label = stringResource(R.string.action_save)
    val modifier = Modifier
        .padding(start = 4.dp, end = 8.dp)
        .tutorialTarget(TutorialTarget.SAVE_BUTTON)
    if (LocalDensity.current.fontScale > SAVE_ICON_FONT_SCALE) {
        FilledIconButton(onClick = onSave, modifier = modifier) {
            Icon(painterResource(R.drawable.ic_check), contentDescription = label)
        }
    } else {
        Button(onClick = onSave, contentPadding = PaddingValues(horizontal = 20.dp), modifier = modifier) {
            Text(label, maxLines = 1)
        }
    }
}

/**
 * Places [header] and [sections] in one scrolling column, or side by side in two columns that scroll on their own.
 * Both are always composed at the same place, whatever the arrangement, so that what is open or chosen in them survives
 * turning the phone.
 */
@Composable
private fun EditorColumns(
    twoColumns: Boolean,
    modifier: Modifier,
    header: @Composable ColumnScope.() -> Unit,
    sections: @Composable ColumnScope.() -> Unit,
) {
    val pageScroll = rememberScrollState()
    val headerScroll = rememberScrollState()
    val sectionScroll = rememberScrollState()
    val spacing = Arrangement.spacedBy(AppDimens.cardSpacing)
    val columnPadding = PaddingValues(top = COLUMN_PADDING_TOP, bottom = COLUMN_PADDING_BOTTOM)
    Layout(
        contents = listOf(
            {
                Column(
                    modifier = if (twoColumns) Modifier.verticalScroll(headerScroll).padding(columnPadding) else Modifier,
                    verticalArrangement = spacing,
                    content = header,
                )
            },
            {
                Column(
                    modifier = if (twoColumns) Modifier.verticalScroll(sectionScroll).padding(columnPadding) else Modifier,
                    verticalArrangement = spacing,
                    content = sections,
                )
            },
        ),
        modifier = modifier
            .fillMaxSize()
            .then(if (twoColumns) Modifier else Modifier.verticalScroll(pageScroll)),
    ) { (headerMeasurables, sectionMeasurables), constraints ->
        val margin = AppDimens.screenMargin.roundToPx()
        if (twoColumns) {
            val height = constraints.maxHeight
            val gap = COLUMN_GAP.roundToPx()
            val headerWidth = HEADER_COLUMN_WIDTH.roundToPx()
            val sectionWidth = (constraints.maxWidth - 2 * margin - gap - headerWidth).coerceAtLeast(0)
            val headerPlaceable = headerMeasurables.first().measure(Constraints.fixed(headerWidth, height))
            val sectionPlaceable = sectionMeasurables.first().measure(Constraints.fixed(sectionWidth, height))
            layout(constraints.maxWidth, height) {
                headerPlaceable.place(margin, 0)
                sectionPlaceable.place(margin + headerWidth + gap, 0)
            }
        } else {
            val width = minOf(constraints.maxWidth - 2 * margin, AppDimens.maxContentWidth.roundToPx()).coerceAtLeast(0)
            val left = (constraints.maxWidth - width) / 2
            val top = COLUMN_PADDING_TOP.roundToPx()
            val between = AppDimens.cardSpacing.roundToPx()
            val widthOnly = Constraints(minWidth = width, maxWidth = width)
            val headerPlaceable = headerMeasurables.first().measure(widthOnly)
            val sectionPlaceable = sectionMeasurables.first().measure(widthOnly)
            val height = top + headerPlaceable.height + between + sectionPlaceable.height + COLUMN_PADDING_BOTTOM.roundToPx()
            layout(constraints.maxWidth, maxOf(height, constraints.minHeight)) {
                headerPlaceable.place(left, top)
                sectionPlaceable.place(left, top + headerPlaceable.height + between)
            }
        }
    }
}

private val COLUMN_PADDING_TOP = 8.dp
private val COLUMN_PADDING_BOTTOM = 24.dp
private val COLUMN_GAP = 16.dp

/** The sections of the detailed editor, each a card that opens on a tap. */
@Composable
private fun FullSections(alarm: Alarm, themeColor: Int?, onEdit: ((Alarm) -> Alarm) -> Unit) {
    EditorCard(
        section = EditorSection.SUNRISE,
        icon = R.drawable.ic_sunrise,
        title = stringResource(R.string.editor_section_sunrise),
        summary = sunriseSummary(alarm),
        modifier = Modifier.tutorialTarget(TutorialTarget.LIGHT),
    ) {
        LightSection(alarm, onEdit)
    }
    EditorCard(
        section = EditorSection.SOUND,
        icon = R.drawable.ic_sound,
        title = stringResource(R.string.alarm_sound),
        summary = soundSummary(alarm),
    ) {
        SoundSection(alarm, onEdit)
    }
    EditorCard(
        section = EditorSection.LEAD_SOUND,
        icon = R.drawable.ic_sound_lead,
        title = stringResource(R.string.editor_section_lead_sound),
        summary = leadSoundSummary(alarm),
    ) {
        LeadSoundSection(alarm, onEdit)
    }
    EditorCard(
        section = EditorSection.RINGING,
        icon = R.drawable.ic_alarm,
        title = stringResource(R.string.editor_section_ringing),
        summary = ringingSummary(alarm),
    ) {
        RingingSection(alarm, onEdit)
    }
    EditorCard(
        section = EditorSection.DISMISS,
        icon = R.drawable.ic_task,
        title = stringResource(R.string.editor_section_dismiss),
        summary = dismissTaskSummary(alarm.dismissTask),
    ) {
        DismissTaskSection(alarm.dismissTask, themeColor) { task ->
            onEdit { it.copy(dismissTask = task) }
        }
    }
    EditorCard(
        section = EditorSection.SIGNALS,
        icon = R.drawable.ic_vibration,
        title = stringResource(R.string.editor_section_signals),
        summary = signalsSummary(alarm),
    ) {
        VibrationSection(alarm, onEdit)
        EditorDivider()
        LedSection(alarm, onEdit)
    }
    EditorSwitchCard(
        icon = R.drawable.ic_delete,
        title = stringResource(R.string.alarm_delete_after_ringing),
        // A repeating alarm is meant to come back, so this only applies to a one-time alarm.
        checked = alarm.deleteAfterRinging && alarm.repeatDays.isEmpty() && alarm.canBeDeleted,
        enabled = alarm.repeatDays.isEmpty() && alarm.canBeDeleted,
        hint = when {
            !alarm.canBeDeleted -> stringResource(R.string.alarm_delete_after_ringing_locked)
            alarm.repeatDays.isNotEmpty() -> stringResource(R.string.alarm_delete_after_ringing_repeating)
            else -> null
        },
        onCheckedChange = { delete -> onEdit { it.copy(deleteAfterRinging = delete) } },
    )
}

@Composable
private fun ConfirmDialog(
    text: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmText) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Between the parts of a summary, as in the draft: "Sun, 30 min before". */
private const val SUMMARY_SEPARATOR = ", "

/** For example "Sun, 30 min before, brightness 99 %": the same terms as the settings inside (EA3). */
@Composable
private fun sunriseSummary(alarm: Alarm): String {
    val light = alarm.screenLight
    if (!light.enabled) return stringResource(R.string.value_off)
    return listOf(
        light.effect.fullLabel(),
        stringResource(R.string.editor_summary_lead, light.leadMinutes),
        stringResource(R.string.editor_summary_brightness, light.brightnessPercent),
    ).joinToString(SUMMARY_SEPARATOR)
}

@Composable
private fun leadSoundSummary(alarm: Alarm): String {
    val lead = alarm.leadSound
    if (!lead.enabled) return stringResource(R.string.value_off)
    return listOf(
        rememberSoundTitle(AlarmSound(uri = lead.uri)),
        stringResource(R.string.value_minutes, lead.leadMinutes),
        if (lead.fades) {
            stringResource(R.string.value_percent, lead.startVolumePercent) + " → " +
                stringResource(R.string.value_percent, lead.endVolumePercent)
        } else {
            stringResource(R.string.value_percent, lead.endVolumePercent)
        },
    ).joinToString(SUMMARY_SEPARATOR)
}

@Composable
private fun soundSummary(alarm: Alarm): String {
    val sound = alarm.sound
    return listOfNotNull(
        rememberSoundTitle(sound),
        stringResource(R.string.value_percent, sound.volumePercent),
        if (sound.fadeInEnabled) {
            stringResource(R.string.editor_summary_fade_in, formatMinutesSeconds(sound.fadeInSeconds))
        } else {
            null
        },
    ).joinToString(SUMMARY_SEPARATOR)
}

@Composable
private fun signalsSummary(alarm: Alarm): String {
    val off = stringResource(R.string.value_off)
    val vibration = if (alarm.vibration.enabled) {
        stringResource(R.string.value_percent, alarm.vibration.strengthPercent)
    } else {
        off
    }
    val led = if (alarm.ledLight.enabled) {
        stringResource(R.string.value_minutes, alarm.ledLight.leadMinutes)
    } else {
        off
    }
    return listOf(
        "${stringResource(R.string.alarm_vibration)} ${vibration.lowercaseIfOff(off)}",
        "${stringResource(R.string.alarm_led)} ${led.lowercaseIfOff(off)}",
    ).joinToString(SUMMARY_SEPARATOR)
}

/** For example "Snooze 9 min, 3× allowed", as in the draft. */
@Composable
private fun ringingSummary(alarm: Alarm): String {
    val off = stringResource(R.string.value_off)
    if (alarm.snoozeMinutes == 0) {
        return stringResource(R.string.editor_summary_snooze, off.lowercaseIfOff(off))
    }
    return listOf(
        stringResource(R.string.editor_summary_snooze, stringResource(R.string.value_minutes, alarm.snoozeMinutes)),
        if (alarm.snoozeLimit == 0) {
            stringResource(R.string.editor_summary_snooze_unlimited)
        } else {
            stringResource(R.string.editor_summary_snooze_allowed, alarm.snoozeLimit)
        },
    ).joinToString(SUMMARY_SEPARATOR)
}

/** "Off" inside a summary line reads as "Vibration off", in small letters as in the draft. */
private fun String.lowercaseIfOff(off: String): String = if (this == off) lowercase() else this

/**
 * What defines an alarm and is changed most often: the time as a card that shows it can be tapped (E1), the name, and
 * the weekdays as a connected button group with a line that says what they mean (E2).
 *
 * @param opensTimePicker Opens the time picker once when the editor comes up, as a new alarm needs its time first.
 */
@Composable
private fun HeaderSection(alarm: Alarm, opensTimePicker: Boolean, onEdit: ((Alarm) -> Alarm) -> Unit) {
    // Saveable, so that turning the phone neither opens it a second time nor closes it.
    var showTimePicker by rememberSaveable { mutableStateOf(opensTimePicker) }

    Surface(
        shape = AppTheme.shapes.hero,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .tutorialTarget(TutorialTarget.ALARM_TIME),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .clickable(
                    onClickLabel = stringResource(R.string.alarm_change_time),
                    role = Role.Button,
                    onClick = { showTimePicker = true },
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Text(
                text = formatTime(alarm.time),
                style = AppTheme.type.timeEditor,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            // Tells that the time is a button. The click label covers a screen reader.
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .clearAndSetSemantics { },
            ) {
                Icon(
                    painterResource(R.drawable.ic_edit),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.editor_time_hint),
                    style = AppTheme.type.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
    OutlinedTextField(
        value = alarm.name,
        onValueChange = { name -> onEdit { it.copy(name = name) } },
        label = { Text(stringResource(R.string.alarm_name)) },
        singleLine = true,
        shape = AppTheme.shapes.field,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
    Column(modifier = Modifier.tutorialTarget(TutorialTarget.REPEAT_DAYS)) {
        Text(
            text = stringResource(R.string.editor_repeat_label),
            style = AppTheme.type.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        DayGroup(alarm.repeatDays) { day ->
            onEdit { it.copy(repeatDays = if (day in it.repeatDays) it.repeatDays - day else it.repeatDays + day) }
        }
        // Says in words what the days mean, above all that no day at all is a one-time alarm.
        Text(
            text = repeatHint(alarm.repeatDays),
            style = AppTheme.type.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp),
        )
    }

    if (showTimePicker) {
        AlarmTimeDialog(
            // A new alarm already holds the current time as its draft.
            initial = alarm.time,
            onConfirm = { time ->
                onEdit { it.copy(time = time) }
                showTimePicker = false
            },
            onDismiss = { showTimePicker = false },
        )
    }
}

/**
 * The weekdays as a connected button group (E2): segments with small inner and round outer corners, each at most
 * [DAY_SEGMENT_MAX_WIDTH] wide, so that they keep their size on a wide screen. The labels grow with the font only up to
 * 130 %, as they have a fixed width.
 */
@Composable
private fun DayGroup(selectedDays: Set<DayOfWeek>, onToggle: (DayOfWeek) -> Unit) {
    val days = orderedWeekDays()
    val density = LocalDensity.current
    val labelSize = with(density) {
        minOf((DAY_LABEL_SP * TypeGrowth.cappedFactor(density.fontScale)).dp, DAY_LABEL_SP.sp.toDp()).toSp()
    }
    val labelStyle = AppTheme.type.label.copy(fontSize = labelSize, lineHeight = labelSize * DAY_LABEL_LINE_HEIGHT)
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(DAY_SEGMENT_GAP), modifier = Modifier.fillMaxWidth()) {
        days.forEachIndexed { index, day ->
            val selected = day in selectedDays
            val description = fullDayName(day)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    // Not filled by the weight, so that the maximum holds; the share of the row caps it on a phone.
                    .weight(1f, fill = false)
                    .widthIn(max = DAY_SEGMENT_MAX_WIDTH)
                    .fillMaxWidth()
                    .height(DAY_SEGMENT_HEIGHT)
                    .clip(AppTheme.shapes.groupSegment(index, days.size))
                    .background(if (selected) colors.primary else colors.surfaceContainerHigh)
                    .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle(day) })
                    // A screen reader announces the full name instead of the abbreviation.
                    .semantics { contentDescription = description },
            ) {
                // Shrinks instead of being cut off in a narrow segment.
                Text(
                    text = dayName(day),
                    style = labelStyle,
                    color = if (selected) colors.onPrimary else colors.onSurface,
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = MIN_FITTING_FONT_SIZE, maxFontSize = labelSize),
                    modifier = Modifier
                        .padding(horizontal = 2.dp)
                        .clearAndSetSemantics { },
                )
            }
        }
    }
}

private const val DAY_LABEL_LINE_HEIGHT = 1.2f

/** The line under the weekdays, for example "Once", "Weekdays" or "Mo, We, Fr". */
@Composable
private fun repeatHint(days: Set<DayOfWeek>): String = when (RepeatPattern.of(days)) {
    RepeatPattern.ONCE -> stringResource(R.string.alarm_repeat_once)
    RepeatPattern.WEEKDAYS -> stringResource(R.string.alarm_repeat_weekdays)
    RepeatPattern.WEEKENDS -> stringResource(R.string.alarm_repeat_weekends)
    RepeatPattern.DAILY -> stringResource(R.string.alarm_repeat_daily)
    RepeatPattern.CUSTOM -> repeatSummary(days)
}

/** Explains the shaded range of a slider, which looks like a drawing error without words (E9). */
@Composable
private fun RecommendedHint(range: IntRange, seconds: Boolean = false) {
    Text(
        text = pluralStringResource(
            if (seconds) R.plurals.editor_recommended_seconds else R.plurals.editor_recommended_minutes,
            range.last,
            range.first,
            range.last,
        ),
        style = AppTheme.type.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * The simple editor as one card (draft): whether the sun rises, the sound with its volume, the snooze, the vibration and
 * which task stops it, with the level of a template or the default. All other settings keep their values, also those of
 * a template, and the full editor shows them again.
 */
@Composable
private fun SimpleSection(alarm: Alarm, onEdit: ((Alarm) -> Alarm) -> Unit) {
    val sound = alarm.sound
    val light = alarm.screenLight
    val preview = rememberSoundPreview()
    EditorSurface {
        Column(
            modifier = Modifier.padding(CARD_PADDING_HORIZONTAL, CARD_PADDING_VERTICAL),
            verticalArrangement = Arrangement.spacedBy(CARD_CONTENT_SPACING),
        ) {
            // One target for the tour, as switch, hint and colors belong together.
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.tutorialTarget(TutorialTarget.LIGHT),
            ) {
                TitleSwitch(
                    label = stringResource(R.string.editor_simple_light),
                    checked = light.enabled,
                    onCheckedChange = { enabled -> onEdit { it.copy(screenLight = it.screenLight.copy(enabled = enabled)) } },
                )
                Text(
                    text = pluralStringResource(R.plurals.editor_simple_light_hint, light.leadMinutes, light.leadMinutes),
                    style = AppTheme.type.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SunriseColorBar(light.startColor, light.endColor.takeIf { light.fadeBetweenColors })
            }
            EditorDivider()
            SoundRow(
                sound = sound,
                preview = preview,
                onUriChange = { uri -> onEdit { it.copy(sound = it.sound.copy(uri = uri, startOffsetSeconds = 0)) } },
            )
            LabeledSlider(
                label = stringResource(R.string.alarm_volume),
                value = sound.volumePercent,
                range = 0..100,
                marks = SliderMarks.of(AlarmSound().volumePercent, minor = SliderMarks.PERCENT_QUARTERS),
                valueText = stringResource(R.string.value_percent, sound.volumePercent),
                onValueChange = { percent ->
                    preview.adjustVolume(sound, percent)
                    onEdit { it.copy(sound = it.sound.copy(volumePercent = percent)) }
                },
                onValueChangeFinished = { preview.stopAfter(VOLUME_PREVIEW_MILLIS) },
            )
            EditorDivider()
            SnoozeSlider(alarm, onEdit)
            EditorDivider()
            VibrationSection(alarm, onEdit, asTitle = true)
            ChoiceDropdown(
                label = stringResource(R.string.dismiss_task),
                options = DismissTaskKind.entries,
                selected = alarm.dismissTask.kind,
                optionLabel = { stringResource(it.labelRes()) },
                onSelect = { kind -> onEdit { it.copy(dismissTask = it.dismissTask.copy(kind = kind)) } },
            )
        }
    }
}

/** The snooze length, the same in both editors, with its recommended range in words. */
@Composable
private fun SnoozeSlider(alarm: Alarm, onEdit: ((Alarm) -> Alarm) -> Unit) {
    Column {
        LabeledSlider(
            label = stringResource(R.string.alarm_snooze_duration),
            value = alarm.snoozeMinutes,
            range = 0..MAX_SNOOZE_MINUTES,
            marks = SliderMarks.of(
                DEFAULT_ALARM.snoozeMinutes,
                minor = SliderMarks.every(15, 0..MAX_SNOOZE_MINUTES),
                recommended = RECOMMENDED_SNOOZE_MINUTES,
            ),
            valueText = if (alarm.snoozeMinutes == 0) {
                stringResource(R.string.value_off)
            } else {
                stringResource(R.string.value_minutes, alarm.snoozeMinutes)
            },
            onValueChange = { minutes -> onEdit { it.copy(snoozeMinutes = minutes) } },
        )
        RecommendedHint(RECOMMENDED_SNOOZE_MINUTES)
    }
}

/**
 * Snoozing first, then what happens when nobody reacts. The small counts are steppers (E5), the durations sliders.
 */
@Composable
private fun RingingSection(alarm: Alarm, onEdit: ((Alarm) -> Alarm) -> Unit) {
    SnoozeSlider(alarm, onEdit)
    if (alarm.snoozeMinutes > 0) {
        val limit = alarm.snoozeLimit
        StepperRow(
            label = stringResource(R.string.alarm_snooze_limit),
            valueText = if (limit == 0) {
                stringResource(R.string.alarm_snooze_no_limit)
            } else {
                stringResource(R.string.alarm_repeats_count, limit)
            },
            onDecrease = Steps.SNOOZE_LIMIT.takeIf { it.canDecrease(limit) }?.let { steps ->
                { onEdit { it.copy(snoozeLimit = steps.decrease(limit)) } }
            },
            onIncrease = Steps.SNOOZE_LIMIT.takeIf { it.canIncrease(limit) }?.let { steps ->
                { onEdit { it.copy(snoozeLimit = steps.increase(limit)) } }
            },
        )
        LabeledSwitch(
            label = stringResource(R.string.alarm_snooze_keeps_light),
            checked = alarm.snoozeKeepsLight,
            onCheckedChange = { keeps -> onEdit { it.copy(snoozeKeepsLight = keeps) } },
        )
    }
    EditorDivider()
    RingBehaviorControls(alarm.ringing) { ringing -> onEdit { it.copy(ringing = ringing) } }
}

@Composable
private fun RingBehaviorControls(ringing: RingBehavior, onChange: (RingBehavior) -> Unit) {
    LabeledSlider(
        label = stringResource(R.string.alarm_ring_duration),
        value = ringing.ringMinutes,
        range = 1..MAX_RING_MINUTES,
        marks = SliderMarks.of(RingBehavior().ringMinutes, minor = listOf(20)),
        valueText = stringResource(R.string.value_minutes, ringing.ringMinutes),
        onValueChange = { minutes -> onChange(ringing.copy(ringMinutes = minutes)) },
    )

    val count = ringing.repeatCount
    StepperRow(
        label = stringResource(R.string.alarm_repeats),
        valueText = when (count) {
            RingBehavior.UNTIL_STOPPED -> stringResource(R.string.alarm_repeats_until_stopped)
            0 -> stringResource(R.string.value_off)
            else -> stringResource(R.string.alarm_repeats_count, count)
        },
        onDecrease = Steps.REPEATS.takeIf { it.canDecrease(count) }?.let { steps ->
            { onChange(ringing.copy(repeatCount = steps.decrease(count))) }
        },
        onIncrease = Steps.REPEATS.takeIf { it.canIncrease(count) }?.let { steps ->
            { onChange(ringing.copy(repeatCount = steps.increase(count))) }
        },
    )
    if (count == RingBehavior.UNTIL_STOPPED) {
        Text(
            text = stringResource(R.string.alarm_repeats_until_stopped_warning),
            style = AppTheme.type.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (count != 0) {
        Column {
            LabeledSlider(
                label = stringResource(R.string.alarm_repeat_pause),
                value = ringing.pauseMinutes,
                range = 1..MAX_PAUSE_MINUTES,
                marks = SliderMarks.of(
                    RingBehavior().pauseMinutes,
                    minor = listOf(20),
                    recommended = RECOMMENDED_PAUSE_MINUTES,
                ),
                valueText = stringResource(R.string.value_minutes, ringing.pauseMinutes),
                onValueChange = { minutes -> onChange(ringing.copy(pauseMinutes = minutes)) },
            )
            RecommendedHint(RECOMMENDED_PAUSE_MINUTES)
        }
    }
}

/**
 * Chooses the time on the dial or, after the switch at the bottom left, by typing it. The dialog of Material 3 is wider
 * than a plain one, which keeps the dial whole in landscape. From 150 % font on it starts with typing, as the numbers of
 * the 24-hour dial overlap there (#93).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmTimeDialog(initial: LocalTime, onConfirm: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(
        initialHour = initial.hour,
        initialMinute = initial.minute,
        is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current),
    )
    val startsTyped = TimeEntry.startsTyped(LocalDensity.current.fontScale)
    var typesTime by rememberSaveable { mutableStateOf(startsTyped) }
    val displayMode = if (typesTime) TimePickerDisplayMode.Input else TimePickerDisplayMode.Picker
    TimePickerDialog(
        onDismissRequest = onDismiss,
        title = { TimePickerDialogDefaults.Title(displayMode = displayMode) },
        modeToggleButton = {
            TimePickerDialogDefaults.DisplayModeToggle(onDisplayModeChange = { typesTime = !typesTime }, displayMode = displayMode)
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(LocalTime.of(state.hour, state.minute)) }) {
                // The switch beside the buttons leaves too little room for labels at 200 %.
                Text(stringResource(R.string.action_ok), style = AppTheme.type.labelLimited, maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), style = AppTheme.type.labelLimited, maxLines = 1, softWrap = false)
            }
        },
    ) {
        if (typesTime) {
            Box(Modifier.widthIn(min = TIME_DIALOG_CONTENT_MIN_WIDTH), contentAlignment = Alignment.Center) {
                TimeInput(state = state)
            }
        } else {
            TimePicker(state = state)
        }
    }
}

/** @param asTitle Shows the switch as a title, as the simple editor does with its main switches. */
@Composable
private fun VibrationSection(alarm: Alarm, onEdit: ((Alarm) -> Alarm) -> Unit, asTitle: Boolean = false) {
    val context = LocalContext.current
    val vibration = remember { VibrationController(context) }
    val onCheckedChange = { enabled: Boolean ->
        if (enabled) vibration.preview(alarm.vibration.strengthPercent)
        onEdit { it.copy(vibration = it.vibration.copy(enabled = enabled)) }
    }
    if (asTitle) {
        TitleSwitch(stringResource(R.string.alarm_vibration), alarm.vibration.enabled, onCheckedChange)
    } else {
        LabeledSwitch(stringResource(R.string.alarm_vibration), alarm.vibration.enabled, onCheckedChange)
    }
    if (alarm.vibration.enabled) {
        LabeledSlider(
            label = stringResource(R.string.alarm_vibration_strength),
            value = alarm.vibration.strengthPercent,
            range = 0..100,
            marks = SliderMarks.of(AlarmVibration().strengthPercent, minor = SliderMarks.PERCENT_QUARTERS),
            valueText = stringResource(R.string.value_percent, alarm.vibration.strengthPercent),
            onValueChange = { strength ->
                vibration.tick(strength)
                onEdit { it.copy(vibration = it.vibration.copy(strengthPercent = strength)) }
            },
            onValueChangeFinished = { vibration.preview(alarm.vibration.strengthPercent) },
        )
    }
}

@Composable
private fun LightSection(alarm: Alarm, onEdit: ((Alarm) -> Alarm) -> Unit) {
    val light = alarm.screenLight
    val window = LocalActivity.current?.window
    var showTimeLapse by rememberSaveable { mutableStateOf(false) }

    // The screen shows the chosen brightness only while its slider is held.
    val setWindowBrightness = { brightness: Float ->
        window?.let { it.attributes = it.attributes.apply { screenBrightness = brightness } }
    }
    val resetWindowBrightness = {
        setWindowBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
    }
    DisposableEffect(Unit) { onDispose { resetWindowBrightness() } }

    // The same words as in the simple editor (EA3).
    LabeledSwitch(
        label = stringResource(R.string.editor_simple_light),
        checked = light.enabled,
        onCheckedChange = { enabled -> onEdit { it.copy(screenLight = it.screenLight.copy(enabled = enabled)) } },
    )
    if (light.enabled) {
        val changeLight = { changed: ScreenLight -> onEdit { it.copy(screenLight = changed) } }
        // Named colors (E7), which a tap changes; a day that picks its colors by chance has none to show.
        if (!light.hasRandomColors) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StartColorChoice(light, changeLight)
                EndColorChoice(light, changeLight)
            }
            SunriseColorBar(light.startColor, light.endColor.takeIf { light.fadeBetweenColors })
        }
        LabeledSlider(
            label = stringResource(R.string.alarm_brightness),
            value = light.brightnessPercent,
            range = 1..100,
            marks = SliderMarks.of(ScreenLight().brightnessPercent, minor = SliderMarks.PERCENT_QUARTERS),
            valueText = stringResource(R.string.value_percent, light.brightnessPercent),
            onValueChange = { percent ->
                setWindowBrightness(percent / 100f)
                onEdit { it.copy(screenLight = it.screenLight.copy(brightnessPercent = percent)) }
            },
            onValueChangeFinished = { resetWindowBrightness() },
        )
        Column {
            LabeledSlider(
                label = stringResource(R.string.alarm_lead_time),
                value = light.leadMinutes,
                range = 0..MAX_LEAD_MINUTES,
                marks = SliderMarks.of(
                    ScreenLight().leadMinutes,
                    minor = SliderMarks.every(15, 0..MAX_LEAD_MINUTES),
                    recommended = RECOMMENDED_LIGHT_LEAD_MINUTES,
                ),
                valueText = stringResource(R.string.value_minutes, light.leadMinutes),
                onValueChange = { minutes -> onEdit { it.copy(screenLight = it.screenLight.copy(leadMinutes = minutes)) } },
            )
            RecommendedHint(RECOMMENDED_LIGHT_LEAD_MINUTES)
        }
        OutlinedButton(onClick = { showTimeLapse = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.sunrise_time_lapse))
        }
        if (alarm.repeatDays.isNotEmpty()) {
            EditorDivider()
            VariationControls(light) { changed -> onEdit { it.copy(screenLight = changed) } }
        }
    }
    // Also for the LED alone, as it is light as well.
    if (light.enabled || alarm.ledLight.enabled) {
        EditorDivider()
        AutoLightControls(alarm.autoLight) { changed -> onEdit { it.copy(autoLight = changed) } }
    }
    if (showTimeLapse) {
        SunriseTimeLapseDialog(
            light = light,
            onChange = { changed -> onEdit { it.copy(screenLight = changed) } },
            days = if (light.variation == SunriseVariation.PER_DAY) alarm.repeatDays.sorted() else emptyList(),
            onDismiss = { showTimeLapse = false },
        )
    }
}

/**
 * How a repeating alarm changes its look from day to day, which only matters for those. The preview keeps
 * showing the set look, as the one of a certain day is only decided when that day comes. It is a dropdown, as it is
 * changed rarely and its names are too long to stand side by side.
 */
@Composable
private fun VariationControls(light: ScreenLight, onChange: (ScreenLight) -> Unit) {
    ChoiceDropdown(
        label = stringResource(R.string.sunrise_variation),
        options = SunriseVariation.entries,
        selected = light.variation,
        optionLabel = { stringResource(it.labelRes) },
        onSelect = { variation ->
            // Starts with the effects the app may pick by itself, as an empty choice would look as if nothing
            // happened; the extended effects join only when chosen.
            val effects = if (variation == SunriseVariation.ROTATE_EFFECTS && light.rotationEffects.isEmpty()) {
                SunriseEffect.AUTOMATIC.toSet()
            } else {
                light.rotationEffects
            }
            // Switching the mode also rolls new dice for the random looks.
            onChange(light.copy(variation = variation, rotationEffects = effects, randomSeed = Random.nextInt()))
        },
    )
    when (light.variation) {
        SunriseVariation.NONE -> Unit
        SunriseVariation.PER_DAY -> Text(
            text = stringResource(R.string.sunrise_variation_per_day_hint),
            style = MaterialTheme.typography.bodyMedium,
        )
        SunriseVariation.ROTATE_EFFECTS -> Column {
            RotationChips(R.string.sunrise_variant_simple, SunriseEffect.SIMPLE, light, onChange)
            RotationChips(R.string.sunrise_variant_extended, SunriseEffect.EXTENDED, light, onChange)
        }
        SunriseVariation.RANDOM -> LabeledSwitch(
            label = stringResource(R.string.sunrise_random_colors),
            checked = light.randomColors,
            onCheckedChange = { onChange(light.copy(randomColors = it)) },
        )
    }
}

/** One group of effects to rotate through, with its name above. */
@Composable
private fun RotationChips(
    @StringRes title: Int,
    effects: List<SunriseEffect>,
    light: ScreenLight,
    onChange: (ScreenLight) -> Unit,
) {
    Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        effects.forEach { effect ->
            val isChosen = effect in light.rotationEffects
            val name = effect.fullLabel()
            FilterChip(
                selected = isChosen,
                onClick = {
                    val chosen = if (isChosen) light.rotationEffects - effect else light.rotationEffects + effect
                    onChange(light.copy(rotationEffects = chosen))
                },
                // Read aloud, a chip stands without the name of its group.
                label = { Text(stringResource(effect.labelRes), Modifier.semantics { contentDescription = name }) },
            )
        }
    }
}

/**
 * The look of the sunrise except for its colors, for the floating panel of the time-lapse: simple or extended first, then
 * the effect, then what can be set for it (smart-sunrise#114, draft A).
 */
@Composable
internal fun SunriseControls(light: ScreenLight, onChange: (ScreenLight) -> Unit) {
    ChoiceRow(
        options = listOf(false, true),
        selected = light.effect.isExtended,
        label = { stringResource(if (it) R.string.sunrise_variant_extended else R.string.sunrise_variant_simple) },
        onSelect = { onChange(light.withVariant(isExtended = it)) },
    )
    if (light.effect.isExtended) {
        Text(stringResource(R.string.sunrise_variant_extended_hint), style = MaterialTheme.typography.bodyMedium)
    }
    ChoiceDropdown(
        label = stringResource(R.string.sunrise_effect),
        options = if (light.effect.isExtended) SunriseEffect.EXTENDED else SunriseEffect.SIMPLE,
        selected = light.effect,
        optionLabel = { stringResource(it.labelRes) },
        onSelect = { onChange(light.withEffect(it)) },
    )
    when (light.effect) {
        SunriseEffect.GRADIENT -> Unit
        SunriseEffect.RISING_SUN -> {
            SunControls(light, onChange)
            LandscapeControls(light, onChange)
        }
        SunriseEffect.PLASMA -> PlasmaControls(light, onChange)
        SunriseEffect.MANDELBROT -> FractalControls(light, onChange)
        SunriseEffect.LIGHT_PLAY -> LightPlayControls(light, onChange)
        SunriseEffect.PLASMA_EXTENDED -> ExtendedPlasmaControls(light, onChange)
        SunriseEffect.RISING_SUN_EXTENDED -> ExtendedSunControls(light, onChange)
        SunriseEffect.MANDELBROT_EXTENDED -> ExtendedFractalControls(light, onChange)
        SunriseEffect.GRADIENT_EXTENDED -> ExtendedGradientControls(light, onChange)
    }
    if (light.effect.isExtended) SharedExtendedControls(light, onChange)
    EditorDivider()
    LabeledSwitch(
        label = stringResource(R.string.alarm_color_fade),
        checked = light.fadeBetweenColors,
        onCheckedChange = { onChange(light.copy(fadeBetweenColors = it)) },
    )
}

@Composable
private fun LedSection(alarm: Alarm, onEdit: ((Alarm) -> Alarm) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val torch = remember { TorchController(context) }
    val canDimLed = remember { torch.canDim() }
    val led = alarm.ledLight
    LabeledSwitch(
        label = stringResource(R.string.alarm_led),
        checked = led.enabled,
        onCheckedChange = { enabled ->
            if (enabled) {
                scope.launch {
                    torch.turnOn()
                    delay(LED_PREVIEW_MILLIS)
                    torch.turnOff()
                }
            }
            onEdit { it.copy(ledLight = it.ledLight.copy(enabled = enabled)) }
        },
    )
    if (led.enabled) {
        LabeledSlider(
            label = stringResource(R.string.alarm_lead_time),
            value = led.leadMinutes,
            range = 0..MAX_LEAD_MINUTES,
            marks = SliderMarks.of(LedLight().leadMinutes, minor = SliderMarks.every(15, 0..MAX_LEAD_MINUTES)),
            valueText = stringResource(R.string.value_minutes, led.leadMinutes),
            onValueChange = { minutes -> onEdit { it.copy(ledLight = it.ledLight.copy(leadMinutes = minutes)) } },
        )
        if (canDimLed) {
            LabeledSwitch(
                label = stringResource(R.string.alarm_led_gradual),
                checked = led.gradual,
                onCheckedChange = { gradual -> onEdit { it.copy(ledLight = it.ledLight.copy(gradual = gradual)) } },
            )
        }
    }
}

@Composable
private fun PlasmaControls(light: ScreenLight, onChange: (ScreenLight) -> Unit) {
    LabeledSlider(
        label = stringResource(R.string.sunrise_plasma_size),
        value = light.plasmaSizePercent,
        range = PLASMA_RANGE,
        marks = SliderMarks.of(ScreenLight().plasmaSizePercent, minor = listOf(150)),
        valueText = stringResource(R.string.value_percent, light.plasmaSizePercent),
        onValueChange = { onChange(light.copy(plasmaSizePercent = it)) },
    )
    LabeledSlider(
        label = stringResource(R.string.sunrise_plasma_speed),
        value = light.plasmaSpeedPercent,
        range = PLASMA_RANGE,
        marks = SliderMarks.of(ScreenLight().plasmaSpeedPercent, minor = listOf(150)),
        valueText = stringResource(R.string.value_percent, light.plasmaSpeedPercent),
        onValueChange = { onChange(light.copy(plasmaSpeedPercent = it)) },
    )
}

/** The settings of the simple plasma, which both variants share, and the swirl. */
@Composable
private fun ExtendedPlasmaControls(light: ScreenLight, onChange: (ScreenLight) -> Unit) {
    PlasmaControls(light, onChange)
    val effects = light.extendedEffects
    LabeledSlider(
        label = stringResource(R.string.sunrise_plasma_swirl),
        value = effects.plasmaSwirlPercent,
        range = ExtendedEffects.PERCENT_RANGE,
        marks = SliderMarks.of(ExtendedEffects().plasmaSwirlPercent, minor = SliderMarks.PERCENT_QUARTERS),
        valueText = stringResource(R.string.value_percent, effects.plasmaSwirlPercent),
        onValueChange = { onChange(light.copy(extendedEffects = effects.copy(plasmaSwirlPercent = it))) },
    )
}

/** The settings of the simple sun, which both variants share, and the rays, the shimmer and the glow. */
@Composable
private fun ExtendedSunControls(light: ScreenLight, onChange: (ScreenLight) -> Unit) {
    SunControls(light, onChange)
    val effects = light.extendedEffects
    val defaults = ExtendedEffects()

    @Composable
    fun PercentSlider(label: Int, value: Int, default: Int, changed: (Int) -> ExtendedEffects) = LabeledSlider(
        label = stringResource(label),
        value = value,
        range = ExtendedEffects.PERCENT_RANGE,
        marks = SliderMarks.of(default, minor = SliderMarks.PERCENT_QUARTERS),
        valueText = stringResource(R.string.value_percent, value),
        onValueChange = { onChange(light.copy(extendedEffects = changed(it))) },
    )
    PercentSlider(R.string.sunrise_sun_rays, effects.sunRaysPercent, defaults.sunRaysPercent) { effects.copy(sunRaysPercent = it) }
    PercentSlider(R.string.sunrise_sun_shimmer, effects.sunShimmerPercent, defaults.sunShimmerPercent) {
        effects.copy(sunShimmerPercent = it)
    }
    PercentSlider(R.string.sunrise_sun_glow, effects.sunGlowPercent, defaults.sunGlowPercent) { effects.copy(sunGlowPercent = it) }
    LandscapeControls(light, onChange)
}

/** The landscape in front of the sun, which both variants share; only the extended sun moves it. */
@Composable
private fun LandscapeControls(light: ScreenLight, onChange: (ScreenLight) -> Unit) {
    val effects = light.extendedEffects
    val defaults = ExtendedEffects()
    fun change(changed: ExtendedEffects) = onChange(light.copy(extendedEffects = changed))
    ChoiceDropdown(
        label = stringResource(R.string.sunrise_landscape),
        options = Landscape.AVAILABLE,
        selected = effects.sunLandscape,
        optionLabel = { stringResource(it.labelRes) },
        onSelect = { change(effects.copy(sunLandscape = it)) },
    )
    if (effects.sunLandscape == Landscape.NONE) return
    ChoiceRow(
        options = LandscapeStyle.entries,
        selected = effects.sunLandscapeStyle,
        label = { stringResource(it.labelRes) },
        onSelect = { change(effects.copy(sunLandscapeStyle = it)) },
    )
    if (light.effect.isExtended) {
        LabeledSlider(
            label = stringResource(R.string.sunrise_landscape_motion),
            value = effects.sunLandscapeMotionPercent,
            range = ExtendedEffects.PERCENT_RANGE,
            marks = SliderMarks.of(defaults.sunLandscapeMotionPercent, minor = SliderMarks.PERCENT_QUARTERS),
            valueText = stringResource(R.string.value_percent, effects.sunLandscapeMotionPercent),
            onValueChange = { change(effects.copy(sunLandscapeMotionPercent = it)) },
        )
    }
    LabeledSlider(
        label = stringResource(R.string.sunrise_landscape_height),
        value = effects.sunLandscapeHeightPercent,
        range = ExtendedEffects.LANDSCAPE_HEIGHT_RANGE,
        marks = SliderMarks.of(defaults.sunLandscapeHeightPercent, minor = listOf(20, 40)),
        valueText = stringResource(R.string.value_percent, effects.sunLandscapeHeightPercent),
        onValueChange = { change(effects.copy(sunLandscapeHeightPercent = it)) },
    )
    LabeledSlider(
        label = stringResource(R.string.sunrise_landscape_haze),
        value = effects.sunLandscapeHazePercent,
        range = ExtendedEffects.PERCENT_RANGE,
        marks = SliderMarks.of(defaults.sunLandscapeHazePercent, minor = SliderMarks.PERCENT_QUARTERS),
        valueText = stringResource(R.string.value_percent, effects.sunLandscapeHazePercent),
        onValueChange = { change(effects.copy(sunLandscapeHazePercent = it)) },
    )
}

/** The settings of the simple fractal, which both variants share, and the depth. */
@Composable
private fun ExtendedFractalControls(light: ScreenLight, onChange: (ScreenLight) -> Unit) {
    FractalZoomControls(light, onChange)
    val effects = light.extendedEffects
    LabeledSlider(
        label = stringResource(R.string.sunrise_fractal_depth),
        value = effects.fractalDepthPercent,
        range = ExtendedEffects.PERCENT_RANGE,
        marks = SliderMarks.of(ExtendedEffects().fractalDepthPercent, minor = SliderMarks.PERCENT_QUARTERS),
        valueText = stringResource(R.string.value_percent, effects.fractalDepthPercent),
        onValueChange = { onChange(light.copy(extendedEffects = effects.copy(fractalDepthPercent = it))) },
    )
    FractalQualityAndRotation(light, onChange)
}

/** The clouds of the extended gradient; the simple one has no settings to share. */
@Composable
private fun ExtendedGradientControls(light: ScreenLight, onChange: (ScreenLight) -> Unit) {
    val effects = light.extendedEffects
    LabeledSlider(
        label = stringResource(R.string.sunrise_gradient_clouds),
        value = effects.gradientCloudsPercent,
        range = ExtendedEffects.PERCENT_RANGE,
        marks = SliderMarks.of(ExtendedEffects().gradientCloudsPercent, minor = SliderMarks.PERCENT_QUARTERS),
        valueText = stringResource(R.string.value_percent, effects.gradientCloudsPercent),
        onValueChange = { onChange(light.copy(extendedEffects = effects.copy(gradientCloudsPercent = it))) },
    )
    LabeledSlider(
        label = stringResource(R.string.sunrise_gradient_cloud_speed),
        value = effects.gradientCloudSpeedPercent,
        range = ExtendedEffects.GRADIENT_CLOUD_SPEED_RANGE,
        marks = SliderMarks.of(ExtendedEffects().gradientCloudSpeedPercent, minor = listOf(150)),
        valueText = stringResource(R.string.value_percent, effects.gradientCloudSpeedPercent),
        onValueChange = { onChange(light.copy(extendedEffects = effects.copy(gradientCloudSpeedPercent = it))) },
    )
}

/** The style of the light play, a dropdown, as five names do not fit side by side. */
@Composable
private fun LightPlayControls(light: ScreenLight, onChange: (ScreenLight) -> Unit) {
    ChoiceDropdown(
        label = stringResource(R.string.sunrise_light_play_style),
        options = LightPlayStyle.entries,
        selected = light.lightPlayStyle,
        optionLabel = { stringResource(it.labelRes) },
        onSelect = { onChange(light.copy(lightPlayStyle = it)) },
    )
}

/**
 * What all extended effects share: the pulse with the sound (off by default), and the size (not for the fractal)
 * and rate of the pictures. At the end a note if this device cannot draw the chosen effect.
 */
@Composable
private fun SharedExtendedControls(light: ScreenLight, onChange: (ScreenLight) -> Unit) {
    Text(stringResource(R.string.sunrise_light_play_pulse), style = MaterialTheme.typography.bodyLarge)
    ChoiceRow(
        options = LightPlayPulse.entries,
        selected = light.lightPlayPulse,
        label = { stringResource(it.labelRes) },
        onSelect = { onChange(light.copy(lightPlayPulse = it)) },
    )
    // The fractal has its quality instead.
    if (ShaderTuning.fixedShortSide(light) == null) {
        Text(stringResource(R.string.sunrise_light_play_scale), style = MaterialTheme.typography.bodyLarge)
        ChoiceRow(
            options = LightPlayScale.entries,
            selected = light.lightPlayScale,
            label = { stringResource(it.labelRes) },
            onSelect = { onChange(light.copy(lightPlayScale = it)) },
        )
    }
    Text(stringResource(R.string.sunrise_light_play_frame_rate), style = MaterialTheme.typography.bodyLarge)
    ChoiceRow(
        options = ShaderTuning.FRAME_RATES,
        selected = light.lightPlayFramesPerSecond,
        label = { stringResource(R.string.value_frames_per_second, it) },
        onSelect = { onChange(light.copy(lightPlayFramesPerSecond = it)) },
    )
    if (!LightPlaySupport.isAvailable(LocalContext.current, light.effect)) {
        val shown = stringResource(light.effect.fallback.labelRes)
        Text(stringResource(R.string.sunrise_extended_unavailable, shown), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun FractalControls(light: ScreenLight, onChange: (ScreenLight) -> Unit) {
    FractalZoomControls(light, onChange)
    FractalQualityAndRotation(light, onChange)
}

@Composable
private fun FractalQualityAndRotation(light: ScreenLight, onChange: (ScreenLight) -> Unit) {
    Text(stringResource(R.string.sunrise_fractal_quality), style = MaterialTheme.typography.bodyLarge)
    ChoiceRow(
        options = FractalQuality.entries,
        selected = light.fractalQuality,
        label = { stringResource(it.labelRes) },
        onSelect = { onChange(light.copy(fractalQuality = it)) },
    )
    LabeledSwitch(
        label = stringResource(R.string.sunrise_fractal_rotation),
        checked = light.fractalRotation,
        onCheckedChange = { onChange(light.copy(fractalRotation = it)) },
    )
}

/** Rings, speed, start depth and jumps, which both variants of the fractal share. */
@Composable
private fun FractalZoomControls(light: ScreenLight, onChange: (ScreenLight) -> Unit) {
    LabeledSlider(
        label = stringResource(R.string.sunrise_fractal_rings),
        value = light.fractalRingsPercent,
        range = FRACTAL_RINGS_RANGE,
        marks = SliderMarks.of(ScreenLight().fractalRingsPercent, minor = listOf(150)),
        valueText = stringResource(R.string.value_percent, light.fractalRingsPercent),
        onValueChange = { onChange(light.copy(fractalRingsPercent = it)) },
    )
    LabeledSlider(
        label = stringResource(R.string.sunrise_plasma_speed),
        value = light.fractalSpeedPercent,
        range = FRACTAL_SPEED_RANGE,
        marks = SliderMarks.of(ScreenLight().fractalSpeedPercent, minor = listOf(200, 300, 400)),
        valueText = stringResource(R.string.value_percent, light.fractalSpeedPercent),
        onValueChange = { onChange(light.copy(fractalSpeedPercent = it)) },
    )
    // Small whole numbers, so steppers (E5).
    val levels = Steps(min = 0, max = MandelbrotZoom.MAX_FIRST_LEVEL)
    val level = light.fractalStartLevel
    StepperRow(
        label = stringResource(R.string.sunrise_fractal_start_level),
        valueText = level.toString(),
        onDecrease = if (levels.canDecrease(level)) ({ onChange(light.copy(fractalStartLevel = levels.decrease(level))) }) else null,
        onIncrease = if (levels.canIncrease(level)) ({ onChange(light.copy(fractalStartLevel = levels.increase(level))) }) else null,
    )
    val jumps = Steps(min = 2, max = MandelbrotZoom.MAX_LEVELS_PER_TARGET)
    val jump = light.fractalJumps
    StepperRow(
        label = stringResource(R.string.sunrise_fractal_jumps),
        valueText = jump.toString(),
        onDecrease = if (jumps.canDecrease(jump)) ({ onChange(light.copy(fractalJumps = jumps.decrease(jump))) }) else null,
        onIncrease = if (jumps.canIncrease(jump)) ({ onChange(light.copy(fractalJumps = jumps.increase(jump))) }) else null,
    )
}

@Composable
private fun SunControls(light: ScreenLight, onChange: (ScreenLight) -> Unit) {
    ChoiceRow(
        options = SunStyle.entries,
        selected = light.sunStyle,
        label = { stringResource(it.labelRes) },
        onSelect = { onChange(light.copy(sunStyle = it)) },
    )
    ChoiceRow(
        options = SunDirection.entries,
        selected = light.sunDirection,
        label = { stringResource(it.labelRes) },
        onSelect = { onChange(light.copy(sunDirection = it)) },
    )
    ChoiceRow(
        options = SunSizeMode.entries,
        selected = light.sunSizeMode,
        label = { stringResource(it.labelRes) },
        onSelect = { onChange(light.copy(sunSizeMode = it)) },
    )
    LabeledSlider(
        label = stringResource(R.string.sunrise_glow),
        value = light.glowPercent,
        range = 0..100,
        marks = SliderMarks.of(ScreenLight().glowPercent, minor = SliderMarks.PERCENT_QUARTERS),
        valueText = stringResource(R.string.value_percent, light.glowPercent),
        onValueChange = { onChange(light.copy(glowPercent = it)) },
    )
    SunSizeSliders(light, onChange)
}

/** Lets the user choose one of a few [options] side by side. */
@Composable
internal fun <T> ChoiceRow(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = selected == option,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                // With many options, the room of the check mark is needed for the text.
                icon = { if (options.size <= MAX_CHOICES_WITH_ICON) SegmentedButtonDefaults.Icon(selected == option) },
                // Shrinks instead of being cut off with a very large system font.
                label = {
                    Text(
                        text = label(option),
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = MIN_FITTING_FONT_SIZE,
                            maxFontSize = MaterialTheme.typography.labelLarge.fontSize,
                        ),
                    )
                },
            )
        }
    }
}

/**
 * The large size always comes first, so that the values stay in place when the mode changes. Only the
 * labels change, as they name when each size applies.
 */
@Composable
private fun SunSizeSliders(light: ScreenLight, onChange: (ScreenLight) -> Unit) {
    // Dragging one size past the other one takes it along, so the small one never exceeds the large one.
    val large = @Composable { label: Int ->
        LabeledSlider(
            label = stringResource(label),
            value = light.sunSizePercent,
            range = SUN_SIZE_RANGE,
            marks = SliderMarks.of(ScreenLight().sunSizePercent, minor = SliderMarks.PERCENT_QUARTERS),
            valueText = stringResource(R.string.value_percent, light.sunSizePercent),
            onValueChange = {
                onChange(light.copy(sunSizePercent = it, sunSmallSizePercent = minOf(light.sunSmallSizePercent, it)))
            },
        )
    }
    val small = @Composable { label: Int ->
        LabeledSlider(
            label = stringResource(label),
            value = light.sunSmallSizePercent,
            range = SUN_SIZE_RANGE,
            marks = SliderMarks.of(ScreenLight().sunSmallSizePercent, minor = SliderMarks.PERCENT_QUARTERS),
            valueText = stringResource(R.string.value_percent, light.sunSmallSizePercent),
            onValueChange = {
                onChange(light.copy(sunSmallSizePercent = it, sunSizePercent = maxOf(light.sunSizePercent, it)))
            },
        )
    }
    when (light.sunSizeMode) {
        SunSizeMode.CONSTANT -> large(R.string.sunrise_sun_size)
        SunSizeMode.GROWING -> {
            large(R.string.sunrise_sun_size_end)
            small(R.string.sunrise_sun_size_start)
        }
        SunSizeMode.SHRINKING -> {
            large(R.string.sunrise_sun_size_start)
            small(R.string.sunrise_sun_size_end)
        }
    }
}

private val SUN_SIZE_RANGE = 10..100
private val PLASMA_RANGE = 50..200
private val FRACTAL_RINGS_RANGE = 50..200
private val FRACTAL_SPEED_RANGE = 50..500
private const val MAX_CHOICES_WITH_ICON = 3
private val MIN_FITTING_FONT_SIZE = 8.sp

/** The name of the effect where it stands alone: "Plasma (extended)", as both variants have the same [labelRes]. */
@Composable
internal fun SunriseEffect.fullLabel(): String {
    val name = stringResource(labelRes)
    return if (isExtended && simpleVariant != null) stringResource(R.string.sunrise_effect_extended_name, name) else name
}

/** The name of the effect beside "Simple" or "Extended"; see [fullLabel] for a name on its own. */
internal val SunriseEffect.labelRes: Int
    get() = when (this) {
        SunriseEffect.GRADIENT, SunriseEffect.GRADIENT_EXTENDED -> R.string.sunrise_effect_gradient
        SunriseEffect.RISING_SUN, SunriseEffect.RISING_SUN_EXTENDED -> R.string.sunrise_effect_sun
        SunriseEffect.PLASMA, SunriseEffect.PLASMA_EXTENDED -> R.string.sunrise_effect_plasma
        SunriseEffect.MANDELBROT, SunriseEffect.MANDELBROT_EXTENDED -> R.string.sunrise_effect_fractal
        SunriseEffect.LIGHT_PLAY -> R.string.sunrise_effect_light_play
    }

internal val LightPlayStyle.labelRes: Int
    get() = when (this) {
        LightPlayStyle.RAYS -> R.string.sunrise_light_play_rays
        LightPlayStyle.AURORA -> R.string.sunrise_light_play_aurora
        LightPlayStyle.CLOUDS -> R.string.sunrise_light_play_clouds
        LightPlayStyle.JOURNEY -> R.string.sunrise_light_play_journey
        LightPlayStyle.LAYERED -> R.string.sunrise_light_play_layered
    }

internal val LightPlayPulse.labelRes: Int
    get() = when (this) {
        LightPlayPulse.OFF -> R.string.sunrise_light_play_pulse_off
        LightPlayPulse.GENTLE -> R.string.sunrise_light_play_pulse_gentle
        LightPlayPulse.MEDIUM -> R.string.sunrise_light_play_pulse_medium
        LightPlayPulse.STRONG -> R.string.sunrise_light_play_pulse_strong
    }

internal val LightPlayScale.labelRes: Int
    get() = when (this) {
        LightPlayScale.EIGHTH -> R.string.sunrise_light_play_scale_eighth
        LightPlayScale.QUARTER -> R.string.sunrise_light_play_scale_quarter
        LightPlayScale.HALF -> R.string.sunrise_light_play_scale_half
    }

internal val SunriseVariation.labelRes: Int
    get() = when (this) {
        SunriseVariation.NONE -> R.string.sunrise_variation_none
        SunriseVariation.ROTATE_EFFECTS -> R.string.sunrise_variation_rotate
        SunriseVariation.RANDOM -> R.string.sunrise_variation_random
        SunriseVariation.PER_DAY -> R.string.sunrise_variation_per_day
    }

private val FractalQuality.labelRes: Int
    get() = when (this) {
        FractalQuality.LOW -> R.string.sunrise_quality_low
        FractalQuality.MEDIUM -> R.string.sunrise_quality_medium
        FractalQuality.HIGH -> R.string.sunrise_quality_high
    }

private val SunStyle.labelRes: Int
    get() = when (this) {
        SunStyle.NATURAL -> R.string.sunrise_style_natural
        SunStyle.CLASSIC -> R.string.sunrise_style_classic
    }

private val Landscape.labelRes: Int
    get() = when (this) {
        Landscape.NONE -> R.string.sunrise_landscape_none
        Landscape.SEA -> R.string.sunrise_landscape_sea
        Landscape.LOW_MOUNTAINS -> R.string.sunrise_landscape_low_mountains
        Landscape.HIGH_MOUNTAINS -> R.string.sunrise_landscape_high_mountains
        Landscape.DESERT -> R.string.sunrise_landscape_desert
        Landscape.FOREST -> R.string.sunrise_landscape_forest
        Landscape.LAKE -> R.string.sunrise_landscape_lake
        Landscape.CITY -> R.string.sunrise_landscape_city
    }

private val LandscapeStyle.labelRes: Int
    get() = when (this) {
        LandscapeStyle.SILHOUETTE -> R.string.sunrise_landscape_silhouette
        LandscapeStyle.HAZE -> R.string.sunrise_landscape_hazy
    }

private val SunDirection.labelRes: Int
    get() = when (this) {
        SunDirection.FROM_BOTTOM -> R.string.sunrise_direction_bottom
        SunDirection.FROM_TOP -> R.string.sunrise_direction_top
    }

private val SunSizeMode.labelRes: Int
    get() = when (this) {
        SunSizeMode.CONSTANT -> R.string.sunrise_size_constant
        SunSizeMode.GROWING -> R.string.sunrise_size_growing
        SunSizeMode.SHRINKING -> R.string.sunrise_size_shrinking
    }

/** A round sample of a color. */
@Composable
internal fun ColorSwatch(color: Int, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(36.dp)
            .background(Color(color), CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
    )
}

@Composable
private fun LeadSoundSection(alarm: Alarm, onEdit: ((Alarm) -> Alarm) -> Unit) {
    val context = LocalContext.current
    val lead = alarm.leadSound
    val preview = rememberSoundPreview()
    val sound = AlarmSound(uri = lead.uri, volumePercent = lead.endVolumePercent, blendRepeats = lead.blendRepeats)
    fun change(update: (LeadSound) -> LeadSound) = onEdit { it.copy(leadSound = update(it.leadSound)) }

    LabeledSwitch(
        label = stringResource(R.string.alarm_lead_sound),
        checked = lead.enabled,
        onCheckedChange = { enabled ->
            preview.stop()
            change { current ->
                // Birds are the point of this, so they come first instead of a quiet system alarm sound.
                current.copy(enabled = enabled, uri = current.uri ?: BundledSound.FOREST.uri(context))
            }
        },
    )
    if (!lead.enabled) return

    EditorDivider()
    val changeUri = { uri: String? -> change { it.copy(uri = uri) } }
    SoundChoiceList(sound, preview, changeUri)
    GeneratedVoiceControls(sound, preview, changeUri)
    LabeledSwitch(
        label = stringResource(R.string.alarm_sound_blend),
        checked = lead.blendRepeats,
        onCheckedChange = { blends -> change { it.copy(blendRepeats = blends) } },
    )
    EditorDivider()
    Column {
        LabeledSlider(
            label = stringResource(R.string.alarm_lead_time),
            value = lead.leadMinutes,
            range = 1..MAX_LEAD_MINUTES,
            marks = SliderMarks.of(
                LeadSound().leadMinutes,
                minor = SliderMarks.every(15, 1..MAX_LEAD_MINUTES),
                recommended = RECOMMENDED_SOUND_LEAD_MINUTES,
            ),
            valueText = stringResource(R.string.value_minutes, lead.leadMinutes),
            onValueChange = { minutes -> change { it.copy(leadMinutes = minutes) } },
        )
        RecommendedHint(RECOMMENDED_SOUND_LEAD_MINUTES)
    }
    EditorDivider()
    LabeledSwitch(
        label = stringResource(R.string.alarm_lead_sound_fades),
        checked = lead.fades,
        onCheckedChange = { fades -> change { it.copy(fades = fades) } },
    )
    if (lead.fades) {
        LabeledSlider(
            label = stringResource(R.string.alarm_lead_sound_start_volume),
            value = lead.startVolumePercent,
            range = 0..100,
            marks = SliderMarks.of(LeadSound().startVolumePercent, minor = SliderMarks.PERCENT_QUARTERS),
            valueText = stringResource(R.string.value_percent, lead.startVolumePercent),
            onValueChange = { percent ->
                preview.adjustVolume(sound, percent)
                change { it.copy(startVolumePercent = percent) }
            },
            onValueChangeFinished = { preview.stopAfter(VOLUME_PREVIEW_MILLIS) },
        )
    }
    LabeledSlider(
        label = stringResource(if (lead.fades) R.string.alarm_lead_sound_end_volume else R.string.alarm_volume),
        value = lead.endVolumePercent,
        range = 0..100,
        marks = SliderMarks.of(LeadSound().endVolumePercent, minor = SliderMarks.PERCENT_QUARTERS),
        valueText = stringResource(R.string.value_percent, lead.endVolumePercent),
        onValueChange = { percent ->
            preview.adjustVolume(sound, percent)
            change { it.copy(endVolumePercent = percent) }
        },
        onValueChangeFinished = { preview.stopAfter(VOLUME_PREVIEW_MILLIS) },
    )
}

@Composable
private fun SoundSection(alarm: Alarm, onEdit: ((Alarm) -> Alarm) -> Unit) {
    val sound = alarm.sound
    val preview = rememberSoundPreview()
    val changeUri = { uri: String? -> onEdit { it.copy(sound = it.sound.copy(uri = uri, startOffsetSeconds = 0)) } }
    // A radio list with a play button for each sound (E4).
    SoundChoiceList(sound, preview, changeUri)
    GeneratedVoiceControls(sound, preview, changeUri)
    SoundStartSlider(
        sound = sound,
        preview = preview,
        onOffsetChange = { seconds -> onEdit { it.copy(sound = it.sound.copy(startOffsetSeconds = seconds)) } },
    )
    LabeledSwitch(
        label = stringResource(R.string.alarm_sound_blend),
        checked = sound.blendRepeats,
        onCheckedChange = { blends -> onEdit { it.copy(sound = it.sound.copy(blendRepeats = blends)) } },
    )
    EditorDivider()
    LabeledSlider(
        label = stringResource(R.string.alarm_volume),
        value = sound.volumePercent,
        range = 0..100,
        marks = SliderMarks.of(AlarmSound().volumePercent, minor = SliderMarks.PERCENT_QUARTERS),
        valueText = stringResource(R.string.value_percent, sound.volumePercent),
        onValueChange = { percent ->
            preview.adjustVolume(sound, percent)
            onEdit { it.copy(sound = it.sound.copy(volumePercent = percent)) }
        },
        onValueChangeFinished = { preview.stopAfter(VOLUME_PREVIEW_MILLIS) },
    )
    EditorDivider()
    LabeledSwitch(
        label = stringResource(R.string.alarm_fade_in),
        checked = sound.fadeInEnabled,
        onCheckedChange = { enabled -> onEdit { it.copy(sound = it.sound.copy(fadeInEnabled = enabled)) } },
    )
    if (sound.fadeInEnabled) {
        Column {
            LabeledSlider(
                label = stringResource(R.string.alarm_fade_in_duration),
                value = sound.fadeInSeconds,
                range = 0..MAX_FADE_IN_SECONDS,
                marks = SliderMarks.of(
                    AlarmSound().fadeInSeconds,
                    minor = SliderMarks.every(60, 0..MAX_FADE_IN_SECONDS),
                    recommended = RECOMMENDED_FADE_IN_SECONDS,
                ),
                valueText = formatMinutesSeconds(sound.fadeInSeconds),
                onValueChange = { seconds -> onEdit { it.copy(sound = it.sound.copy(fadeInSeconds = seconds)) } },
            )
            RecommendedHint(RECOMMENDED_FADE_IN_SECONDS, seconds = true)
        }
    }
}
