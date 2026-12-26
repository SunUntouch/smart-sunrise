package de.sununtouch.smartsunrise.backup

import de.sununtouch.smartsunrise.BuildConfig
import de.sununtouch.smartsunrise.alarm.AlarmController
import de.sununtouch.smartsunrise.alarm.shielded
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.data.TemplateRepository
import de.sununtouch.smartsunrise.domain.Alarm
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** How a backup is taken over, as the user chose it after seeing the [BackupPreview]. */
enum class ImportMode {
    /** Adds the alarms with new IDs and the templates. Settings, scores and records stay as they are. */
    ADD,

    /**
     * Adds the templates that are not there yet, after a loss of only these (smart-sunrise#187). Nothing else is touched.
     * Offered only for a file with templates.
     */
    TEMPLATES,

    /** Replaces all alarms, locked ones too, templates, settings, scores and records with those of the file. */
    REPLACE,
}

/** The outcome of an import. */
sealed interface ImportResult {
    data class Done(val alarms: Int, val templates: Int) : ImportResult

    /**
     * The outcome of [ImportMode.TEMPLATES].
     *
     * @property added How many templates are new.
     * @property known How many of the file were there already.
     */
    data class TemplatesDone(val added: Int, val known: Int) : ImportResult

    /** An alarm rings, shows its light or snoozes. Nothing was changed, as the run must not lose its alarm. */
    data object RunActive : ImportResult
}

/** A written backup and how many alarms it holds. */
class WrittenBackup(val bytes: ByteArray, val alarmCount: Int)

/**
 * Writes and takes over backup files. Reading a file is [BackupJson.read], which checks it completely, so that a file that
 * cannot be imported changes nothing.
 *
 * Only one export or import runs at a time, so that a backup holds the state before or after an import and never a mix
 * (smart-sunrise#175).
 *
 * @param isRunActive Whether an alarm is running at the moment, including its light phase.
 * @param appVersion The version name that goes into the file.
 * @param appPackage The package of this app, `Context.packageName`, where the sounds that come with the app live. An import
 * points those of the file there, as a debug build has a package of its own.
 * @param restoreMark Remembers an import until it has ended.
 * @param onAlarmsImported Called after an import that brought alarms, which settles a loss of the alarms.
 * @param onTemplatesImported The same for templates.
 */
class BackupManager(
    private val alarmRepository: AlarmRepository,
    private val templateRepository: TemplateRepository,
    private val settingsRepository: SettingsRepository,
    private val alarmController: AlarmController,
    private val restoreMark: RestoreMark,
    private val appVersion: String?,
    private val isRunActive: () -> Boolean,
    private val appPackage: String = BuildConfig.APPLICATION_ID,
    private val onAlarmsImported: () -> Unit = {},
    private val onTemplatesImported: () -> Unit = {},
    private val now: () -> Instant = Instant::now,
) {
    private val oneAtATime = Mutex()

    /**
     * The whole backup file. The bytes are complete before the caller opens the target, so that a crash cannot leave an
     * empty file behind. Waits for an import in progress.
     */
    suspend fun export(): WrittenBackup = oneAtATime.withLock {
        val values = settingsRepository.readBackupValues()
        val writtenAt = now()
        val backup = BackupFile(
            createdAt = writtenAt,
            appVersion = appVersion,
            alarms = alarmRepository.alarms.first(),
            templates = templateRepository.templates.first(),
            settings = values.filterKeys { it in SettingsRepository.BackupKeys.settings },
            games = values.filterKeys { it in SettingsRepository.BackupKeys.games },
        ).withBegunAlarmsOff(writtenAt.atZone(ZoneId.systemDefault()))
        AppLog.i(TAG, "Export of ${backup.alarms.size} alarms and ${backup.templates.size} templates")
        WrittenBackup(BackupJson.encode(backup).toByteArray(Charsets.UTF_8), backup.alarms.size)
    }

    /** How many alarms this device has now. */
    suspend fun alarmCount(): Int = alarmRepository.alarms.first().size

    /** [file] as an import would take it over now, for the choice that the user makes before. */
    fun prepare(file: BackupFile): BackupFile = file.withPassedAlarmsOff(now().atZone(ZoneId.systemDefault()))

    /**
     * Takes over [file] as chosen by [mode]. Every imported alarm gets a new ID and is planned like a new one.
     *
     * If anything fails or an alarm begins to run meanwhile, everything stays as it was. Templates and settings lie in files
     * of their own, so they come first and are put back then. The alarms come last, in one step that leaves none of them
     * without its system alarm, see [AlarmController.import]. If the process ends in between, [RestoreMark] tells the next
     * start.
     *
     * [ImportMode.TEMPLATES] is allowed during a run and a snooze as well: a run reads its alarm and the settings, never
     * the templates, so there is nothing that it could lose.
     *
     * An import that has begun goes on to its end even if its caller is cancelled.
     */
    suspend fun import(file: BackupFile, mode: ImportMode): ImportResult = oneAtATime.withLock {
        withContext(NonCancellable) {
            // Prepared once more, as the time of a one-time alarm may have passed while the user was choosing.
            val backup = prepare(file).forPackage(appPackage)
            when {
                mode == ImportMode.TEMPLATES -> addTemplates(backup.templates)
                // Asked again when the alarms are exchanged. Here it only spares changing the rest for nothing.
                isAnyActive(alarmRepository.alarms.first()) -> refused()
                else -> takeOver(backup, mode)
            }
        }
    }

    private fun refused(): ImportResult {
        AppLog.i(TAG, "Import refused, an alarm is running or snoozing")
        return ImportResult.RunActive
    }

    private suspend fun addTemplates(templates: List<Alarm>): ImportResult {
        restoreMark.begin()
        val added = try {
            // One transaction, so there is nothing to put back after a failure.
            templateRepository.addMissing(templates)
        } finally {
            // Never everything, so an interruption from before stays open: alarms or settings may be missing since.
            restoreMark.end(isComplete = false)
        }
        AppLog.i(TAG, "Import of templates only, $added of ${templates.size} were missing")
        if (templates.isNotEmpty()) onTemplatesImported()
        return ImportResult.TemplatesDone(added = added, known = templates.size - added)
    }

    private suspend fun takeOver(backup: BackupFile, mode: ImportMode): ImportResult {
        AppLog.i(
            TAG,
            "Import $mode of ${backup.alarms.size} alarms and ${backup.templates.size} templates, switched off: " +
                "${backup.unreadableAlarms} unreadable, ${backup.passedAlarms} passed; ${backup.lostEntries} entries lost",
        )
        val replaces = mode == ImportMode.REPLACE
        // How to put back what was changed, the last change first.
        val undo = ArrayDeque<suspend () -> Unit>()
        var isComplete = false
        restoreMark.begin()
        try {
            replaceTemplates(backup, replaces, undo)
            if (replaces) replaceSettings(backup, undo)
            isComplete = alarmController.import(backup.alarms, replaces, ::isAnyActive)
        } finally {
            if (!isComplete) undo.forEach { putBack -> shielded(TAG, "Could not put back what the import had changed") { putBack() } }
            restoreMark.end(isComplete)
        }
        if (!isComplete) return refused()
        if (backup.alarms.isNotEmpty()) onAlarmsImported()
        if (backup.templates.isNotEmpty()) onTemplatesImported()
        return ImportResult.Done(alarms = backup.alarms.size, templates = backup.templates.size)
    }

    private suspend fun replaceTemplates(backup: BackupFile, replaces: Boolean, undo: ArrayDeque<suspend () -> Unit>) {
        val old = if (replaces) templateRepository.templates.first() else emptyList()
        val addedIds = templateRepository.replace(old, backup.templates)
        undo.addFirst { templateRepository.takeBack(old, addedIds) }
    }

    private suspend fun replaceSettings(backup: BackupFile, undo: ArrayDeque<suspend () -> Unit>) {
        val old = settingsRepository.readBackupValues()
        settingsRepository.replaceBackupValues(backup.settings + backup.games)
        undo.addFirst { settingsRepository.replaceBackupValues(old) }
    }

    /** Whether an alarm runs, or one of [alarms] snoozes. */
    private fun isAnyActive(alarms: List<Alarm>): Boolean = isRunActive() || alarms.any { isSnoozing(it) }

    /**
     * Whether its snooze is still ahead, or ended so recently that the run may not have started yet: a system alarm
     * fires a few seconds late, and in that gap no run is active. A snooze long past, which only data changed by hand
     * can leave, no longer blocks the import (smart-sunrise#95).
     */
    private fun isSnoozing(alarm: Alarm): Boolean =
        alarm.snoozedUntil?.isAfter(now().minus(SNOOZE_GRACE)) == true

    private companion object {
        const val TAG = "Backup"
        val SNOOZE_GRACE: Duration = Duration.ofMinutes(2)
    }
}
