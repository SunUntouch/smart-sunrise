package de.sununtouch.smartsunrise.data

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.content.Context
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.IOException

/**
 * Leaves a mark on this phone when Android has restored the app from a backup or from another phone, so that
 * [isUpdateOfThisPhone] knows where the settings come from (smart-sunrise#170).
 *
 * What is backed up stays with `data_extraction_rules.xml` and `backup_rules.xml`, as `fullBackupOnly` in the manifest keeps
 * the automatic backup of files. Android usually starts this without [de.sununtouch.smartsunrise.SmartSunriseApplication], so
 * nothing may be used here that needs its container.
 */
class RestoreAgent : BackupAgent() {
    private var hasClearedDatabases = false

    /** Only for the backup of single values, which the app does not use. */
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit

    /** See [onBackup]. */
    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit

    /**
     * Android clears an app before it restores its files, but not one with an agent of its own. If the app was in use
     * already, the write-ahead log of its old alarms would stay and be applied to the restored ones. So the databases go
     * before the first file, as the order of the files is up to Android. It ends the process after the restore.
     */
    override fun onRestoreFile(data: ParcelFileDescriptor?, size: Long, destination: File?, type: Int, mode: Long, mtime: Long) {
        if (!hasClearedDatabases) {
            hasClearedDatabases = true
            createDeviceProtectedStorageContext().deleteDatabase("alarms.db")
            deleteDatabase("templates.db")
        }
        super.onRestoreFile(data, size, destination, type, mode, mtime)
    }

    override fun onRestoreFinished() {
        try {
            restoreMark(this).createNewFile()
        } catch (e: IOException) {
            // Then the time of the installation still tells it in most cases.
            AppLog.w("RestoreAgent", "Could not remember the restore", e)
        }
    }
}

/**
 * Whether the app was updated on this phone and its settings were made here. False for a new installation, with or without
 * a backup of another phone, and after a restore.
 *
 * One case looks like an update and is none: Android restored a version up to 1.2.0, which has no [RestoreAgent], onto a new
 * phone, and that one was then updated.
 */
fun isUpdateOfThisPhone(context: Context): Boolean {
    val installed = context.packageManager.getPackageInfo(context.packageName, 0)
    return installed.lastUpdateTime != installed.firstInstallTime && !restoreMark(context).exists()
}

/** In a folder that no backup takes along, and readable before the first unlock like the settings. */
private fun restoreMark(context: Context) = File(context.createDeviceProtectedStorageContext().noBackupFilesDir, "restored")
