package de.sununtouch.smartsunrise.backup

import android.net.Uri
import de.sununtouch.smartsunrise.data.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** What [BackupTransfer] does at the moment, for the settings to show. */
sealed interface BackupState {
    data object Idle : BackupState

    /** Busy, so nothing else can be started. */
    data class Working(val work: BackupWork) : BackupState

    /**
     * A file was read, and the user chooses how to take it over.
     *
     * @property ownAlarmCount How many alarms this device has, which replacing would delete.
     * @property suggestedMode The choice that is marked at first.
     */
    data class Choosing(
        val backup: BackupFile,
        val ownAlarmCount: Int,
        val suggestedMode: ImportMode = ImportMode.ADD,
    ) : BackupState

    /** Done or failed, until the user has seen it. */
    data class Finished(val outcome: BackupOutcome) : BackupState
}

enum class BackupWork { EXPORTING, READING, IMPORTING }

/** How an export or import ended. */
sealed interface BackupOutcome {
    data object Exported : BackupOutcome

    /** The file may be missing, empty or cut off. */
    data object ExportFailed : BackupOutcome

    /** The chosen file is no usable backup. Nothing was changed. */
    data class NotReadable(val error: BackupReadError) : BackupOutcome

    data class Imported(val alarms: Int, val templates: Int) : BackupOutcome

    /** Only the templates were taken over, see [ImportResult.TemplatesDone]. */
    data class TemplatesImported(val added: Int, val known: Int) : BackupOutcome

    /** An alarm rings, shows its light or snoozes, maybe only since the import began. Nothing was changed. */
    data object RunActive : BackupOutcome

    /** Storing failed. The alarms are as they were, and templates and settings as well unless putting them back failed too. */
    data object ImportFailed : BackupOutcome
}

/**
 * Runs exports and imports apart from the screen that started them, as an import must not end with its screen. The screen only shows [state], so it can also be left, turned and
 * opened again in the meantime.
 *
 * @param scope Lives as long as the app and works in the background, as files are read and written in it.
 * @param openInput Opens a file the user chose, or gives null if its provider has nothing to read.
 * @param openOutput Opens the file the user created for the export, emptied, or gives null like [openInput].
 * @param suggestedMode The choice to mark at first for a file that was read. Without templates in the file, it is always
 * [ImportMode.ADD] instead of [ImportMode.TEMPLATES].
 */
class BackupTransfer(
    private val manager: BackupManager,
    private val scope: CoroutineScope,
    private val openInput: (Uri) -> InputStream?,
    private val openOutput: (Uri) -> OutputStream?,
    private val suggestedMode: () -> ImportMode = { ImportMode.ADD },
) {
    private val mutableState = MutableStateFlow<BackupState>(BackupState.Idle)
    val state: StateFlow<BackupState> = mutableState.asStateFlow()

    /** Writes a backup of everything into [target]. */
    fun export(target: Uri) = start(BackupWork.EXPORTING, onError = BackupOutcome.ExportFailed) {
        // Complete before the file is opened, so that a failure up to here leaves it alone.
        val bytes = manager.export().bytes
        val output = openOutput(target) ?: throw IOException("The provider opened no file")
        output.use { it.write(bytes) }
        BackupState.Finished(BackupOutcome.Exported)
    }

    /** Reads [source] and then asks how to take it over, through [BackupState.Choosing]. Changes nothing yet. */
    fun open(source: Uri) = start(BackupWork.READING, onError = BackupOutcome.NotReadable(BackupReadError.UNREADABLE)) {
        val input = openInput(source) ?: throw IOException("The provider opened no file")
        when (val result = input.use(BackupJson::read)) {
            is BackupReadResult.Success -> {
                val mode = suggestedMode().takeIf { it != ImportMode.TEMPLATES || result.backup.templates.isNotEmpty() }
                BackupState.Choosing(manager.prepare(result.backup), manager.alarmCount(), mode ?: ImportMode.ADD)
            }
            is BackupReadResult.Failure -> {
                AppLog.i(TAG, "The file is no usable backup: ${result.error}")
                BackupState.Finished(BackupOutcome.NotReadable(result.error))
            }
        }
    }

    /** Takes over the file waiting in [BackupState.Choosing]. Does nothing without one, such as on a second tap. */
    fun import(mode: ImportMode) {
        val choosing = state.value as? BackupState.Choosing ?: return
        start(BackupWork.IMPORTING, onError = BackupOutcome.ImportFailed) {
            BackupState.Finished(
                when (val result = manager.import(choosing.backup, mode)) {
                    is ImportResult.Done -> BackupOutcome.Imported(result.alarms, result.templates)
                    is ImportResult.TemplatesDone -> BackupOutcome.TemplatesImported(result.added, result.known)
                    ImportResult.RunActive -> BackupOutcome.RunActive
                },
            )
        }
    }

    /** The user has seen the outcome, or does not want to import the file after all. Work in progress goes on. */
    fun close() {
        val current = state.value
        if (current !is BackupState.Working) mutableState.compareAndSet(current, BackupState.Idle)
    }

    /**
     * Does one [work] at a time and ignores any other that is asked for meanwhile. A file provider or the database may
     * throw nearly anything, which must not take down an app that has alarms to ring.
     */
    private fun start(work: BackupWork, onError: BackupOutcome, block: suspend () -> BackupState) {
        val current = state.value
        if (current is BackupState.Working || !mutableState.compareAndSet(current, BackupState.Working(work))) return
        scope.launch {
            mutableState.value = try {
                block()
            } catch (e: IOException) {
                failed(work, e, onError)
            } catch (e: RuntimeException) {
                failed(work, e, onError)
            }
        }
    }

    private fun failed(work: BackupWork, error: Exception, outcome: BackupOutcome): BackupState {
        AppLog.w(TAG, "$work failed", error)
        return BackupState.Finished(outcome)
    }

    private companion object {
        const val TAG = "BackupTransfer"
    }
}
