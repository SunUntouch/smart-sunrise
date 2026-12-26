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
    /** Only for the backup of single values, which the app does not use. */
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit

    /** See [onBackup]. */
    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit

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
