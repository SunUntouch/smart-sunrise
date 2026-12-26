package de.sununtouch.smartsunrise.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.backup.BackupOutcome
import de.sununtouch.smartsunrise.backup.BackupPreview
import de.sununtouch.smartsunrise.backup.BackupReadError
import de.sununtouch.smartsunrise.backup.BackupState
import de.sununtouch.smartsunrise.backup.BackupWork
import de.sununtouch.smartsunrise.backup.ImportMode
import de.sununtouch.smartsunrise.domain.AutoExport
import de.sununtouch.smartsunrise.ui.common.formatDayAndDate
import de.sununtouch.smartsunrise.ui.common.formatTime
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The backup for the settings to show and to act on. The defaults do nothing, for a screenshot test.
 *
 * @property onExport Writes a backup into the file the user created.
 * @property onOpen Reads the file the user chose.
 * @property onImport Takes over the file that was read.
 * @property onClose Closes the dialog with the choice or with the outcome.
 * @property onChooseAutoFolder Turns the daily backup on with the folder the user chose, or changes the folder.
 * @property onTurnAutoOff Turns the daily backup off.
 */
internal class BackupActions(
    val state: BackupState = BackupState.Idle,
    val onExport: (Uri) -> Unit = {},
    val onOpen: (Uri) -> Unit = {},
    val onImport: (ImportMode) -> Unit = {},
    val onClose: () -> Unit = {},
    val onChooseAutoFolder: (Uri) -> Unit = {},
    val onTurnAutoOff: () -> Unit = {},
)

/** The pickers of the backup for a file or a folder, each as a function that opens it. */
internal class BackupPickers(val save: () -> Unit, val restore: () -> Unit, val autoFolder: () -> Unit)

/** Like [rememberLogExport], this must be called at a place of the composition that a rotation does not change. */
@Composable
internal fun rememberBackupPickers(actions: BackupActions): BackupPickers {
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME_TYPE)) { uri ->
        if (uri != null) actions.onExport(uri)
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) actions.onOpen(uri)
    }
    val autoFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) actions.onChooseAutoFolder(uri)
    }
    return BackupPickers(
        save = { save.launch("smart-sunrise-backup-${LocalDate.now()}.json") },
        // Any type, as clouds and messengers often forget that a file is JSON, and the picker would then grey it out.
        restore = { restore.launch(arrayOf("*/*")) },
        autoFolder = { autoFolder.launch(null) },
    )
}

/** What a backup holds, and the two ways. While one runs, its row tells so and neither can be started. */
@Composable
internal fun BackupPage(actions: BackupActions, pickers: BackupPickers, autoExport: AutoExport) {
    val work = (actions.state as? BackupState.Working)?.work
    SettingsHint(stringResource(R.string.backup_hint))
    SettingsGroup {
        SettingsRow(
            title = stringResource(R.string.backup_export),
            summary = stringResource(
                if (work == BackupWork.EXPORTING) R.string.backup_exporting else R.string.backup_export_summary,
            ),
            onClick = pickers.save,
            isEnabled = work == null,
        )
        SettingsRow(
            title = stringResource(R.string.backup_import),
            summary = stringResource(
                when (work) {
                    BackupWork.READING -> R.string.backup_reading
                    BackupWork.IMPORTING -> R.string.backup_importing
                    BackupWork.EXPORTING, null -> R.string.backup_import_summary
                },
            ),
            onClick = pickers.restore,
            isEnabled = work == null,
        )
    }
    AutoExportGroup(autoExport, onChooseFolder = pickers.autoFolder, onTurnOff = actions.onTurnAutoOff)
    SettingsHint(stringResource(R.string.backup_not_encrypted))
}

/** The daily backup. Switching it on asks for the folder, and it stays off if the user chooses none. */
@Composable
private fun AutoExportGroup(autoExport: AutoExport, onChooseFolder: () -> Unit, onTurnOff: () -> Unit) {
    SettingsSection(stringResource(R.string.auto_export_section))
    SettingsGroup {
        SettingsSwitchRow(
            title = stringResource(R.string.auto_export),
            checked = autoExport.isOn,
            onCheckedChange = { isOn -> if (isOn) onChooseFolder() else onTurnOff() },
            summary = stringResource(R.string.auto_export_summary),
        )
        if (autoExport.isOn) {
            SettingsRow(
                title = stringResource(R.string.auto_export_folder),
                summary = autoExport.folderName.ifEmpty { stringResource(R.string.auto_export_folder_unnamed) },
                onClick = onChooseFolder,
            )
        }
    }
    if (autoExport.isOn) {
        if (autoExport.hasFailed) WarningLine(stringResource(R.string.auto_export_failed))
        SettingsHint(lastAutoExportText(autoExport))
    }
    SettingsHint(stringResource(R.string.auto_export_hint))
}

@Composable
private fun lastAutoExportText(autoExport: AutoExport): String {
    val last = autoExport.lastSavedAt?.atZone(ZoneId.systemDefault())
        ?: return stringResource(if (autoExport.hasFailed) R.string.auto_export_none else R.string.auto_export_first)
    return stringResource(R.string.auto_export_last, formatDayAndDate(last.toLocalDate()), formatTime(last.toLocalTime()))
}

/** The choice for a file that was read, or the outcome, over whatever page is open by then. */
@Composable
internal fun BackupDialogs(actions: BackupActions) {
    when (val state = actions.state) {
        BackupState.Idle, is BackupState.Working -> Unit
        is BackupState.Choosing ->
            ImportDialog(state.backup.preview, state.ownAlarmCount, state.suggestedMode, onImport = actions.onImport, onDismiss = actions.onClose)
        is BackupState.Finished -> OutcomeDialog(state.outcome, onDismiss = actions.onClose)
    }
}

/** Shows what the file holds and asks how to take it over, starting with [suggestedMode], which never deletes anything. */
@Composable
private fun ImportDialog(
    preview: BackupPreview,
    ownAlarmCount: Int,
    suggestedMode: ImportMode,
    onImport: (ImportMode) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by rememberSaveable { mutableStateOf(suggestedMode) }
    val takesAlarms = mode != ImportMode.TEMPLATES
    val options = ImportMode.entries.filter { it != ImportMode.TEMPLATES || preview.templateCount > 0 }
    val isReplacing = mode == ImportMode.REPLACE
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_import_question)) },
        text = {
            ScrollingColumn {
                Column {
                    Text(createdText(preview.createdAt))
                    Text(contentText(preview.alarmCount, preview.templateCount), style = AppTheme.type.titleMedium)
                }
                DamageAndPassedHints(preview, takesAlarms)
                Column(modifier = Modifier.selectableGroup()) {
                    options.forEach { option ->
                        ImportModeChoice(option, isSelected = option == mode, onSelect = { mode = option })
                    }
                }
                if (isReplacing && preview.alarmCount == 0 && ownAlarmCount > 0) NoAlarmsWarning(ownAlarmCount)
                if (takesAlarms && preview.alarmsWithOwnSound > 0) {
                    DialogHint(
                        pluralStringResource(
                            R.plurals.backup_own_sounds,
                            preview.alarmsWithOwnSound,
                            preview.alarmsWithOwnSound,
                        ),
                    )
                }
                // Adding leaves the settings alone, and with them the sound of the timer.
                if (isReplacing && preview.hasOwnTimerSound) DialogHint(stringResource(R.string.backup_own_timer_sound))
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onImport(mode) },
                colors = if (isReplacing && ownAlarmCount > 0) {
                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.textButtonColors()
                },
            ) {
                Text(
                    stringResource(
                        when (mode) {
                            ImportMode.ADD -> R.string.backup_add
                            ImportMode.TEMPLATES -> R.string.backup_templates_only
                            ImportMode.REPLACE -> R.string.backup_replace_confirm
                        },
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** The content of a dialog that may not fit. While something is left below, a line at the end tells so. */
@Composable
private fun ScrollingColumn(content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    Column {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(scroll),
            content = content,
        )
        if (scroll.canScrollForward) HorizontalDivider()
    }
}

/** What does not come in as it was, before the choice, as it holds for adding and replacing. */
@Composable
private fun DamageAndPassedHints(preview: BackupPreview, takesAlarms: Boolean) {
    val unreadable = preview.unreadableAlarms
    if (takesAlarms && unreadable > 0) WarningLine(pluralStringResource(R.plurals.backup_unreadable_alarms, unreadable, unreadable))
    val lost = preview.lostEntries
    if (lost > 0) WarningLine(pluralStringResource(R.plurals.backup_lost_entries, lost, lost))
    val passed = preview.passedAlarms
    if (takesAlarms && passed > 0) DialogHint(pluralStringResource(R.plurals.backup_passed_alarms, passed, passed))
}

@Composable
private fun ImportModeChoice(mode: ImportMode, isSelected: Boolean, onSelect: () -> Unit) {
    val (title, text) = when (mode) {
        ImportMode.ADD -> R.string.backup_add to R.string.backup_add_text
        ImportMode.TEMPLATES -> R.string.backup_templates_only to R.string.backup_templates_only_text
        ImportMode.REPLACE -> R.string.backup_replace to R.string.backup_replace_text
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 8.dp),
    ) {
        RadioButton(selected = isSelected, onClick = null)
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(title), style = AppTheme.type.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(stringResource(text), style = AppTheme.type.bodySmall)
        }
    }
}

/**
 * Replacing with such a file would leave a phone that wakes nobody. The warning scrolls itself into view, as it would start
 * out of sight on a low window or with a large font, and a screen reader says it at once too.
 */
@Composable
private fun NoAlarmsWarning(ownAlarmCount: Int) {
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(bringIntoView) { bringIntoView.bringIntoView() }
    WarningLine(
        text = pluralStringResource(R.plurals.backup_no_alarms_warning, ownAlarmCount, ownAlarmCount),
        modifier = Modifier.bringIntoViewRequester(bringIntoView),
    )
}

/** A warning in the error color, which a screen reader also says by itself when it appears. */
@Composable
private fun WarningLine(text: String, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Icon(
            painterResource(R.drawable.ic_warning),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
        )
        Text(text, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun DialogHint(text: String) {
    Text(text, style = AppTheme.type.bodySmall)
}

@Composable
private fun OutcomeDialog(outcome: BackupOutcome, onDismiss: () -> Unit) {
    val title = when (outcome) {
        BackupOutcome.Exported -> R.string.backup_exported
        BackupOutcome.ExportFailed -> R.string.backup_export_failed
        is BackupOutcome.Imported -> R.string.backup_imported
        is BackupOutcome.TemplatesImported -> if (outcome.added > 0) R.string.backup_imported else R.string.backup_not_imported
        is BackupOutcome.NotReadable, BackupOutcome.RunActive -> R.string.backup_not_imported
        BackupOutcome.ImportFailed -> R.string.backup_import_failed
    }
    val text = when (outcome) {
        BackupOutcome.Exported -> stringResource(R.string.backup_exported_text)
        BackupOutcome.ExportFailed -> stringResource(R.string.backup_export_failed_text)
        is BackupOutcome.Imported -> contentText(outcome.alarms, outcome.templates)
        is BackupOutcome.TemplatesImported -> addedTemplatesText(outcome.added, outcome.known)
        is BackupOutcome.NotReadable -> stringResource(outcome.error.textRes)
        BackupOutcome.RunActive -> stringResource(R.string.backup_error_run_active)
        BackupOutcome.ImportFailed -> stringResource(R.string.backup_import_failed_text)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(text, modifier = Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) }
        },
    )
}

private val BackupReadError.textRes: Int
    get() = when (this) {
        BackupReadError.UNREADABLE -> R.string.backup_error_unreadable
        BackupReadError.TOO_LARGE -> R.string.backup_error_too_large
        BackupReadError.NOT_JSON -> R.string.backup_error_broken
        BackupReadError.NOT_A_BACKUP -> R.string.backup_error_other_file
        BackupReadError.NEWER_VERSION -> R.string.backup_error_newer
    }

/** Such as "3 alarms, 1 template". */
@Composable
private fun contentText(alarms: Int, templates: Int): String =
    pluralStringResource(R.plurals.backup_alarms, alarms, alarms) + ", " +
        pluralStringResource(R.plurals.backup_templates, templates, templates)

/** Such as "2 templates added. You already have the others in this file." */
@Composable
@ReadOnlyComposable
private fun addedTemplatesText(added: Int, known: Int): String {
    if (added == 0) return stringResource(R.string.backup_templates_all_known)
    val text = pluralStringResource(R.plurals.backup_templates_added, added, added)
    return if (known == 0) text else text + " " + stringResource(R.string.backup_templates_rest_known)
}

@Composable
private fun createdText(createdAt: Instant?): String {
    val created = createdAt?.atZone(ZoneId.systemDefault()) ?: return stringResource(R.string.backup_created_unknown)
    return stringResource(R.string.backup_created, formatDayAndDate(created.toLocalDate()), formatTime(created.toLocalTime()))
}

private const val BACKUP_MIME_TYPE = "application/json"
