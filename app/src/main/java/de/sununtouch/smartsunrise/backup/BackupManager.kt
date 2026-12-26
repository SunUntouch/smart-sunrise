package de.sununtouch.smartsunrise.backup

import de.sununtouch.smartsunrise.BuildConfig
import de.sununtouch.smartsunrise.alarm.AlarmController
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.data.TemplateRepository
import de.sununtouch.smartsunrise.domain.Alarm
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** How a backup is taken over, as the user chose it after seeing the [BackupPreview]. */
enum class ImportMode {
    /** Adds the alarms with new IDs and the templates. Settings, scores and records stay as they are. */
    ADD,

    /** Replaces all alarms, locked ones too, templates, settings, scores and records with those of the file. */
    REPLACE,
}

/** The outcome of an import. */
sealed interface ImportResult {
    data class Done(val alarms: Int, val templates: Int) : ImportResult

    /** An alarm rings, shows its light or snoozes. Nothing was changed, as the run must not lose its alarm. */
    data object RunActive : ImportResult
}

/** A written backup and how many alarms it holds. */
class WrittenBackup(val bytes: ByteArray, val alarmCount: Int)

/**
 * Writes and takes over backup files. Reading a file is [BackupJson.read], which checks it completely, so that a file that
 * cannot be imported changes nothing.
 *
 * @param isRunActive Whether an alarm is running at the moment, including its light phase.
 * @param appVersion The version name that goes into the file.
 * @param appPackage The package of this app, `Context.packageName`, where the sounds that come with the app live. An import
 * points those of the file there, as a debug build has a package of its own.
 * @param onAlarmsImported Called after an import that brought alarms, which settles a loss of the alarms.
 */
class BackupManager(
    private val alarmRepository: AlarmRepository,
    private val templateRepository: TemplateRepository,
    private val settingsRepository: SettingsRepository,
    private val alarmController: AlarmController,
    private val appVersion: String?,
    private val isRunActive: () -> Boolean,
    private val appPackage: String = BuildConfig.APPLICATION_ID,
    private val onAlarmsImported: () -> Unit = {},
    private val now: () -> Instant = Instant::now,
) {
    /**
     * The whole backup file. The bytes are complete before the caller opens the target, so that a crash cannot leave an
     * empty file behind.
     */
    suspend fun export(): WrittenBackup {
        val values = settingsRepository.readBackupValues()
        val backup = BackupFile(
            createdAt = now(),
            appVersion = appVersion,
            alarms = alarmRepository.alarms.first(),
            templates = templateRepository.templates.first(),
            settings = values.filterKeys { it in SettingsRepository.BackupKeys.settings },
            games = values.filterKeys { it in SettingsRepository.BackupKeys.games },
        )
        AppLog.i(TAG, "Export of ${backup.alarms.size} alarms and ${backup.templates.size} templates")
        return WrittenBackup(BackupJson.encode(backup).toByteArray(Charsets.UTF_8), backup.alarms.size)
    }

    /** How many alarms this device has now. */
    suspend fun alarmCount(): Int = alarmRepository.alarms.first().size

    /** [file] as an import would take it over now, for the choice that the user makes before. */
    fun prepare(file: BackupFile): BackupFile = file.withPassedAlarmsOff(now().atZone(ZoneId.systemDefault()))

    /**
     * Takes over [file] as chosen by [mode]. Every imported alarm gets a new ID and is planned like a new one.
     *
     * Replacing stores and plans the new alarms first and deletes the old ones after that, so that a crash in between leaves
     * too many alarms rather than none.
     */
    suspend fun import(file: BackupFile, mode: ImportMode): ImportResult {
        // Prepared once more, as the time of a one-time alarm may have passed while the user was choosing.
        val backup = prepare(file).forPackage(appPackage)
        if (isRunActive() || alarmRepository.alarms.first().any { isSnoozing(it) }) {
            AppLog.i(TAG, "Import refused, an alarm is running or snoozing")
            return ImportResult.RunActive
        }
        AppLog.i(
            TAG,
            "Import $mode of ${backup.alarms.size} alarms and ${backup.templates.size} templates, switched off: " +
                "${backup.unreadableAlarms} unreadable, ${backup.passedAlarms} passed; ${backup.lostEntries} entries lost",
        )

        val oldAlarms = alarmRepository.alarms.first().map { it.id }
        val oldTemplates = templateRepository.templates.first().map { it.id }

        backup.alarms.forEach { alarmController.create(it) }
        backup.templates.forEach { templateRepository.add(it) }

        if (mode == ImportMode.REPLACE) {
            // A locked alarm goes as well, as the user chose to replace everything.
            oldAlarms.forEach { alarmController.deleteIgnoringLock(it) }
            oldTemplates.forEach { templateRepository.delete(it) }
            settingsRepository.replaceBackupValues(backup.settings + backup.games)
        }
        if (backup.alarms.isNotEmpty()) onAlarmsImported()
        return ImportResult.Done(alarms = backup.alarms.size, templates = backup.templates.size)
    }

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
