package de.sununtouch.smartsunrise.ui.list

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.alarm.SunriseService
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AppSettings
import de.sununtouch.smartsunrise.domain.BuiltInTemplate
import de.sununtouch.smartsunrise.domain.RemainingTime
import de.sununtouch.smartsunrise.domain.TutorialScreen
import de.sununtouch.smartsunrise.domain.heroAlarm
import de.sununtouch.smartsunrise.ui.common.formatDayAndDate
import de.sununtouch.smartsunrise.ui.common.isNavigationRail
import de.sununtouch.smartsunrise.ui.common.offerUndo
import de.sununtouch.smartsunrise.ui.common.remainingText
import de.sununtouch.smartsunrise.ui.editor.AlarmEditorViewModel
import de.sununtouch.smartsunrise.ui.editor.SavedAlarmNotice
import de.sununtouch.smartsunrise.ui.readiness.SettingsResetCard
import de.sununtouch.smartsunrise.ui.readiness.SetupCard
import de.sununtouch.smartsunrise.ui.theme.AppDimens
import de.sununtouch.smartsunrise.ui.common.SaveFailedDialog
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import de.sununtouch.smartsunrise.ui.tutorial.LocalTutorial
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/**
 * What the editor is to open: an alarm, a copy of it, or a new alarm, empty or from a template.
 *
 * @property alarmId The alarm to edit or copy, or [AlarmEditorViewModel.NEW_ALARM].
 * @property isCopy Starts a new alarm from the alarm with [alarmId].
 * @property templateId An own template to start from, or [AlarmEditorViewModel.NO_TEMPLATE].
 * @property builtIn A template of the app to start from.
 */
@Immutable
data class EditorRequest(
    val alarmId: Long,
    val isCopy: Boolean = false,
    val templateId: Long = AlarmEditorViewModel.NO_TEMPLATE,
    val builtIn: BuiltInTemplate? = null,
) {
    companion object {
        /** An empty new alarm. */
        val NEW: EditorRequest = EditorRequest(AlarmEditorViewModel.NEW_ALARM)
    }
}

/**
 * The start of the app (#53): the horizon band with the next alarm, the running alarm and the setup steps, and all
 * alarms as cards. On a tablet the editor opens beside the list instead of in place of it (Ü9).
 *
 * The editor beside the list keeps its draft in [EditorPaneViewModel]. Editing happens in one place at a time: before
 * the pane shows something else, or before a card changes the alarm that is open in it, unsaved changes are asked
 * about and the pane closes, so that saving never writes an old draft over a change made on the card.
 *
 * @param addMenu Whether the menu for a new alarm is open; the button of the navigation rail opens it as well.
 * @param paneStatus Tells the frame of the app whether the editor of the list is open.
 * @param onOpenEditor Opens the editor as a screen of its own.
 * @param editorPane The editor for [EditorRequest] in the pane; it hands its unsaved-changes check to the first
 *   function and calls the second one when it closes.
 * @param onOpenBackup Opens the backup page of the settings, for the card about reset settings.
 * @param dataCards The cards about alarms or templates lost with a damaged database and about a backup restored only in
 *   part, which show nothing without such an event. Each of them gets the given modifier.
 */
@Composable
fun AlarmListScreen(
    viewModel: AlarmListViewModel,
    settingsRepository: SettingsRepository,
    addMenu: AddMenuState,
    paneStatus: EditorPaneStatus,
    onOpenEditor: (EditorRequest) -> Unit,
    editorPane: @Composable (EditorRequest, onUnsavedCheck: (() -> Boolean) -> Unit, onClose: () -> Unit) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBackup: () -> Unit,
    dataCards: @Composable (Modifier) -> Unit,
) {
    val alarms by viewModel.alarms.collectAsStateWithLifecycle()
    val runningAlarm by viewModel.runningAlarm.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    var alarmToSwitchOff by remember { mutableStateOf<Alarm?>(null) }
    // Null until the settings are read, so that the question at the first start does not flash up for everybody.
    val editorModeChosen by produceState<Boolean?>(null) { settingsRepository.settings.collect { value = it.editorModeChosen } }
    val sortedAlarms = remember(alarms, settings.alarmSort) { alarms?.let(settings.alarmSort::sort) }
    val newestAlarmId = remember(alarms) { alarms?.maxOfOrNull(Alarm::id) }
    val hero = remember(alarms, runningAlarm) { alarms?.let { heroAlarm(it, runningAlarm) } }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val layout = rememberOverviewLayout()
    val tutorial = LocalTutorial.current

    val pane = viewModel { EditorPaneViewModel(createSavedStateHandle()) }
    val paneRequest = pane.request
    // A window too small for both shows the open editor in place of the list, with its draft, instead of losing it.
    val isFullScreenEditor = paneRequest != null && layout != OverviewLayout.TWO_PANE
    SideEffect {
        paneStatus.isOpen = paneRequest != null
        paneStatus.isFullScreen = isFullScreenEditor
    }
    DisposableEffect(paneStatus) {
        onDispose {
            paneStatus.isOpen = false
            paneStatus.isFullScreen = false
        }
    }
    // The pane is no screen of its own, so the tour is told when the editor in it opens and closes.
    LaunchedEffect(paneRequest != null) {
        tutorial?.onScreen(if (paneRequest != null) TutorialScreen.EDITOR else TutorialScreen.LIST)
    }

    // What waits for the answer to "Discard changes?" before it changes what the pane shows.
    var afterDiscard by remember { mutableStateOf<(() -> Unit)?>(null) }
    val leavePaneThen = { action: () -> Unit ->
        if (paneRequest != null && pane.hasUnsavedChanges()) {
            afterDiscard = action
        } else {
            action()
        }
    }
    afterDiscard?.let { action ->
        AlertDialog(
            onDismissRequest = { afterDiscard = null },
            text = { Text(stringResource(R.string.alarm_discard_question)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        afterDiscard = null
                        action()
                    },
                ) { Text(stringResource(R.string.action_discard)) }
            },
            dismissButton = { TextButton(onClick = { afterDiscard = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    val openEditor = { request: EditorRequest ->
        when {
            layout != OverviewLayout.TWO_PANE -> onOpenEditor(request)
            request != paneRequest -> leavePaneThen { pane.show(request) }
        }
    }
    // A change on the card of the alarm in the pane closes the pane first, so that its draft cannot undo the change.
    val changeAlarm = { alarm: Alarm, change: () -> Unit ->
        if (alarm.id == pane.editedAlarmId) {
            leavePaneThen {
                pane.show(null)
                change()
            }
        } else {
            change()
        }
    }

    val hasSaveFailed by viewModel.hasSaveFailed.collectAsStateWithLifecycle()
    if (hasSaveFailed) SaveFailedDialog(onDismiss = viewModel::saveFailureShown)

    alarmToSwitchOff?.let { alarm ->
        SwitchOffDialog(
            alarm = alarm,
            onSkip = { viewModel.skipNextRun(alarm.id) },
            onCancelSkip = { viewModel.cancelSkip(alarm.id) },
            onSwitchOff = { viewModel.setEnabled(alarm.id, false) },
            onDismiss = { alarmToSwitchOff = null },
        )
    }
    // The tour asks this on its own pages, and a dialog would cover it.
    val isTutorialRunning = tutorial?.isRunning == true
    if (editorModeChosen == false && !isTutorialRunning) {
        EditorModeDialog { simple -> scope.launch { settingsRepository.setSimpleEditor(simple) } }
    }

    // The editor closes on saving, so it hands over when the saved alarm rings, and the list says so once. The pane
    // closes without the list being built anew, so it looks again then.
    var savedWakeAt by remember { mutableStateOf(SavedAlarmNotice.take()) }
    savedWakeAt?.let { wakeAt ->
        val savedMessage = stringResource(R.string.alarm_saved_rings_in, remainingText(RemainingTime.between(Instant.now(), wakeAt)))
        LaunchedEffect(wakeAt) {
            snackbarHostState.showSnackbar(savedMessage)
            savedWakeAt = null
        }
    }
    val paneEditor: @Composable () -> Unit = {
        val request = paneRequest
        if (request == null) {
            ChooseAlarmHint()
        } else {
            key(pane.owner) {
                CompositionLocalProvider(LocalViewModelStoreOwner provides pane.owner) {
                    editorPane(request, { check -> pane.hasUnsavedChanges = check }) {
                        pane.show(null)
                        savedWakeAt = SavedAlarmNotice.take()
                    }
                }
            }
        }
    }
    if (isFullScreenEditor) {
        paneEditor()
        return
    }

    val templateSavedMessage = stringResource(R.string.template_saved)
    val templateDeletedMessage = stringResource(R.string.template_deleted)
    val deletedMessage = stringResource(R.string.alarm_deleted)
    val undoLabel = stringResource(R.string.action_undo)
    val lockedMessage = stringResource(R.string.alarm_locked_hint)
    val actions = OverviewActions(
        onOpenAlarm = { alarm ->
            if (alarm.canBeEdited) {
                openEditor(EditorRequest(alarm.id))
            } else {
                scope.launch { snackbarHostState.showSnackbar(lockedMessage) }
            }
        },
        onEnabledChange = { alarm, enabled ->
            changeAlarm(alarm) {
                if (!enabled && alarm.repeatDays.isNotEmpty() && settings.confirmSwitchOff) {
                    alarmToSwitchOff = alarm
                } else {
                    viewModel.setEnabled(alarm.id, enabled)
                }
            }
        },
        onLockChange = { alarm, lock -> changeAlarm(alarm) { viewModel.setLock(alarm.id, lock) } },
        onDuplicate = { alarm -> openEditor(EditorRequest(alarm.id, isCopy = true)) },
        onSaveTemplate = { alarm ->
            viewModel.saveTemplate(alarm) { scope.launch { snackbarHostState.showSnackbar(templateSavedMessage) } }
        },
        // A locked alarm stays, so offering to undo its deletion would only bring back a copy of it.
        onDelete = { alarm ->
            if (alarm.canBeDeleted) {
                changeAlarm(alarm) {
                    viewModel.delete(alarm.id) {
                        scope.launch {
                            if (snackbarHostState.offerUndo(deletedMessage, undoLabel, settings.undoSeconds)) viewModel.restore(alarm)
                        }
                    }
                }
            }
        },
        onAddEmpty = { openEditor(EditorRequest.NEW) },
        onAddFromTemplate = { id -> openEditor(EditorRequest(AlarmEditorViewModel.NEW_ALARM, templateId = id)) },
        onAddFromBuiltIn = { template -> openEditor(EditorRequest(AlarmEditorViewModel.NEW_ALARM, builtIn = template)) },
        onDeleteTemplate = { template ->
            viewModel.deleteTemplate(template.id) {
                scope.launch {
                    if (snackbarHostState.offerUndo(templateDeletedMessage, undoLabel, settings.undoSeconds)) {
                        viewModel.restoreTemplate(template)
                    }
                }
            }
        },
        onSortChange = { sort -> scope.launch { settingsRepository.setAlarmSort(sort) } },
        onOpenSettings = onOpenSettings,
    )

    AlarmOverview(
        alarms = sortedAlarms,
        hero = hero,
        templates = templates,
        sort = settings.alarmSort,
        layout = layout,
        isRail = isNavigationRail(),
        newestAlarmId = newestAlarmId,
        editedAlarmId = pane.editedAlarmId.takeIf { layout == OverviewLayout.TWO_PANE },
        addMenu = addMenu,
        snackbarHostState = snackbarHostState,
        actions = actions,
        banners = {
            runningAlarm?.let { running ->
                RunningAlarmBanner(
                    running = running,
                    onStop = { SunriseService.stopFromApp(context, running.alarmId, running.needsTask) },
                    onSnooze = { SunriseService.snooze(context, running.alarmId) },
                    onEndLight = { SunriseService.sendAction(context, SunriseService.ACTION_END_LIGHT) },
                    modifier = Modifier.padding(bottom = AppDimens.cardSpacing),
                )
            }
            dataCards(Modifier.padding(bottom = AppDimens.cardSpacing))
            SettingsResetCard(settingsRepository, onOpenBackup, Modifier.padding(bottom = AppDimens.cardSpacing))
            SetupCard(settingsRepository, Modifier.padding(bottom = AppDimens.cardSpacing))
        },
        editorPane = paneEditor,
    )
}

/** The name of a built-in template, also given to an alarm made from it. */
internal val BuiltInTemplate.label: Int
    get() = when (this) {
        BuiltInTemplate.NORMAL -> R.string.template_normal
        BuiltInTemplate.GENTLE_SUNRISE -> R.string.template_gentle_sunrise
        BuiltInTemplate.HARD_TO_WAKE -> R.string.template_hard_to_wake
    }

/**
 * Asked once, at the first start: whether the editor shows only the most important settings. Both answers can be
 * changed in the settings later, which the dialog says, so that nobody feels locked out of the rest.
 */
@Composable
private fun EditorModeDialog(onChoose: (simple: Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.editor_mode_question)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.editor_mode_hint))
                // Detailed first and set off, as it is what the app is made for. Cards with fixed corners instead of
                // round buttons, which turn into ovals around two lines of text and cut them off with a large font (F10).
                EditorModeChoice(R.string.editor_mode_full, R.string.editor_mode_full_text, filled = true) { onChoose(false) }
                EditorModeChoice(R.string.editor_mode_simple, R.string.editor_mode_simple_text, filled = false) { onChoose(true) }
            }
        },
        confirmButton = {},
    )
}

/** One answer of [EditorModeDialog]: a card with a title and a line about it, tonal when [filled], else outlined. */
@Composable
private fun EditorModeChoice(@StringRes title: Int, @StringRes text: Int, filled: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = AppTheme.shapes.field,
        colors = if (filled) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        } else {
            CardDefaults.outlinedCardColors()
        },
        border = if (filled) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(stringResource(title), style = AppTheme.type.titleMedium)
            Text(stringResource(text), style = AppTheme.type.bodySmall)
        }
    }
}

/**
 * Asks how a repeating alarm should go off, as most of the time only the next run is meant, and an alarm
 * switched off for good is easily forgotten. With a skip already set, it offers to take that back instead.
 */
@Composable
private fun SwitchOffDialog(
    alarm: Alarm,
    onSkip: () -> Unit,
    onCancelSkip: () -> Unit,
    onSwitchOff: () -> Unit,
    onDismiss: () -> Unit,
) {
    val skip = alarm.upcomingSkip()
    val wakeAt = alarm.plannedWakeAt?.atZone(ZoneId.systemDefault())?.toLocalDate()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.alarm_switch_off_question)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // The gentler choice stands out, as it is what is meant most of the time.
                if (skip != null) {
                    FilledTonalButton(onClick = { onCancelSkip(); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.alarm_cancel_skip, formatDayAndDate(skip)))
                    }
                } else if (wakeAt != null) {
                    FilledTonalButton(onClick = { onSkip(); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.alarm_skip_once, formatDayAndDate(wakeAt)))
                    }
                }
                OutlinedButton(onClick = { onSwitchOff(); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.alarm_switch_off))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
