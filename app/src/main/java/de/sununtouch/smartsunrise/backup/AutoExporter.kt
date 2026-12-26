package de.sununtouch.smartsunrise.backup

import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.AutoExport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.Instant
import java.time.ZoneId

/**
 * Writes the daily backup into the folder of the user and keeps the last [AutoExport.KEPT_FILES] files.
 *
 * It only ever deletes files that it remembers to have written itself. The files of another phone in the same folder, or
 * those from before the app was installed again, therefore stay.
 *
 * All of this is an extra on top of the alarms, so a failure stays in here. It shows in the settings, and after some days
 * as a notification.
 *
 * @param scope Lives as long as the app and works in the background, as files are written in it.
 * @param showFailure Shows the notification about the failures, or takes it away with false.
 * @param isPaused Whether the alarms or the templates were lost, or restoring a backup was cut off, and the user has not
 * answered that yet. The folder then stays as it is, so that no backup without what was lost takes the place of a good one
 * (smart-sunrise#172, smart-sunrise#187), and none holds a mix of two states (smart-sunrise#175).
 */
class AutoExporter(
    private val manager: BackupManager,
    private val settingsRepository: SettingsRepository,
    private val folders: ExportFolders,
    private val scope: CoroutineScope,
    private val showFailure: (isShown: Boolean) -> Unit,
    private val now: () -> Instant = Instant::now,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val isPaused: () -> Boolean = { false },
) {
    /** One at a time, as choosing a folder and the job of the system may both want to write the same backup. */
    private val exporting = Mutex()

    /** Turns the daily backup on with [folder], as given by the folder picker, and writes the first one right away. */
    fun choose(folder: String) {
        scope.launch {
            attempt("Choosing a folder") {
                val previous = currentFolder()
                // Kept first, as the access from the picker ends with the app.
                val isKept = attempt("Keeping the access to the folder") { folders.keepAccess(folder) }
                settingsRepository.setAutoExportFolder(folder, folders.nameOf(folder))
                if (previous != null && previous != folder) folders.releaseAccess(previous)
                if (isKept) exportIfDue() else settingsRepository.setAutoExportFailed(folder, now())
                report()
            }
        }
    }

    /** Turns the daily backup off and gives the access to the folder back. The files in it stay. */
    fun turnOff() {
        scope.launch {
            attempt("Turning off") {
                val folder = currentFolder()
                settingsRepository.clearAutoExportFolder()
                report()
                if (folder != null) folders.releaseAccess(folder)
            }
        }
    }

    /** Writes a backup unless it is turned off or today already has one. A failure is stored, and the next call tries again. */
    suspend fun exportIfDue() {
        exporting.withLock {
            attempt("The daily backup") {
                val autoExport = settingsRepository.settings.first().autoExport
                val folder = autoExport.folder
                if (folder != null && !isPaused() && autoExport.isDue(now(), zone())) {
                    val isSaved = attempt("Writing the daily backup") { export(folder) }
                    if (!isSaved) settingsRepository.setAutoExportFailed(folder, now())
                }
                report()
            }
        }
    }

    /** Like [exportIfDue] for the job of the system, which is told through [onFinished] in any case. */
    fun runJob(onFinished: () -> Unit) {
        scope.launch {
            try {
                exportIfDue()
            } finally {
                onFinished()
            }
        }
    }

    /** The newest backup in the chosen folder that holds alarms, to restore after a loss, or null if there is none. */
    suspend fun lastWithAlarms(): String? =
        AutoExport.lastWithAlarms(filesInFolder(), settingsRepository.autoExportFilesWithoutAlarms())

    /**
     * The newest backup in the chosen folder, or null if there is none. After a loss of the templates it is the one from
     * right before, as none is written until the user has answered.
     */
    suspend fun last(): String? = filesInFolder().lastOrNull()

    /** The backups in the chosen folder from the oldest to the newest, or none while the daily backup is off. */
    private suspend fun filesInFolder(): List<String> {
        val folder = currentFolder() ?: return emptyList()
        return settingsRepository.autoExportFiles().filter { folders.isIn(folder, it) }
    }

    /** Deletes old files only after the new one is complete, so that a failure never costs a good backup. */
    private suspend fun export(folder: String) {
        deleteUnfinished()
        val backup = manager.export()
        // Reading the alarms or the templates may be what finds the damaged database.
        if (isPaused()) return
        val savedAt = now()
        val file = write(folder, AutoExport.fileName(savedAt, zone()), backup.bytes)

        // After a change of the folder, the files in the one before are left alone.
        val files = settingsRepository.autoExportFiles().filter { folders.isIn(folder, it) } + file
        val withoutAlarms = settingsRepository.autoExportFilesWithoutAlarms() + setOfNotNull(file.takeIf { backup.alarmCount == 0 })
        val outdated = AutoExport.outdated(files, withoutAlarms)
        settingsRepository.setAutoExportSaved(folder, savedAt, files - outdated.toSet(), withoutAlarms)
        AppLog.i(TAG, "Daily backup written, ${outdated.size} old files to delete")

        // One that cannot be deleted, mostly as the user did so already, is not tried again.
        outdated.forEach { attempt("Deleting an old backup") { folders.delete(it) } }
    }

    /**
     * Writes a new file and gives its address. The address is stored before the content is written, so that the next
     * backup can delete the file if the process ends in between (smart-sunrise#181). Writing under another name and
     * renaming would not do, as a cloud app may upload the content under the old name.
     */
    private suspend fun write(folder: String, name: String, bytes: ByteArray): String {
        val file = folders.create(folder, name)
        settingsRepository.setAutoExportUnfinished(file)
        var isComplete = false
        try {
            folders.write(file, bytes)
            isComplete = true
        } finally {
            if (!isComplete) deleteUnfinished()
        }
        return file
    }

    /** Tries it once only, as the user may have deleted the file, or its folder may be out of reach for good. */
    private suspend fun deleteUnfinished() {
        val file = settingsRepository.autoExportUnfinished() ?: return
        attempt("Deleting an unfinished backup") { folders.delete(file) }
        settingsRepository.setAutoExportUnfinished(null)
    }

    /** Lets the notification follow the stored state. */
    private suspend fun report() {
        val autoExport = settingsRepository.settings.first().autoExport
        if (!autoExport.hasFailed) {
            showFailure(false)
        } else if (autoExport.needsReport(now())) {
            showFailure(true)
            settingsRepository.setAutoExportReported()
        }
    }

    private suspend fun currentFolder(): String? = settingsRepository.settings.first().autoExport.folder

    /**
     * Runs [block] and logs a failure. A file provider may throw nearly anything, which must not take down an app that has
     * alarms to ring.
     *
     * @return Whether it went well.
     */
    private inline fun attempt(what: String, block: () -> Unit): Boolean = try {
        block()
        true
    } catch (e: IOException) {
        AppLog.w(TAG, "$what failed", e)
        false
    } catch (e: RuntimeException) {
        AppLog.w(TAG, "$what failed", e)
        false
    }

    private companion object {
        const val TAG = "AutoExporter"
    }
}
