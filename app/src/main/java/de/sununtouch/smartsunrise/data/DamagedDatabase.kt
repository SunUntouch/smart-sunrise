package de.sununtouch.smartsunrise.data

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Where [KeepDamagedDatabase] keeps a damaged file: next to it, one copy only, a newer one replaces it. */
fun corruptDatabaseCopy(databaseFile: File): File = File(databaseFile.parentFile, databaseFile.name + ".corrupt")

/**
 * Opens a database like Room does by default, but keeps a copy of a damaged file. Android deletes such a file and goes on
 * with an empty one, without telling anybody (smart-sunrise#151).
 *
 * @param onDamaged Called after the copy and before Android replaces the file. Runs while the database opens, so it must
 * not use the database.
 */
class KeepDamagedDatabase(
    private val delegate: SupportSQLiteOpenHelper.Factory = FrameworkSQLiteOpenHelperFactory(),
    private val onDamaged: () -> Unit = {},
) : SupportSQLiteOpenHelper.Factory {

    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val file = configuration.name?.let(configuration.context::getDatabasePath) ?: return delegate.create(configuration)
        return delegate.create(
            SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
                .name(configuration.name)
                .callback(KeepingCallback(configuration.callback, file))
                .noBackupDirectory(configuration.useNoBackupDirectory)
                .allowDataLossOnRecovery(configuration.allowDataLossOnRecovery)
                .build(),
        )
    }

    /** Hands everything to the callback of Room, which takes care of the tables and migrations. */
    private inner class KeepingCallback(
        private val room: SupportSQLiteOpenHelper.Callback,
        private val file: File,
    ) : SupportSQLiteOpenHelper.Callback(room.version) {
        override fun onConfigure(db: SupportSQLiteDatabase) = room.onConfigure(db)

        override fun onCreate(db: SupportSQLiteDatabase) = room.onCreate(db)

        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
            room.onUpgrade(db, oldVersion, newVersion)

        override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
            room.onDowngrade(db, oldVersion, newVersion)

        override fun onOpen(db: SupportSQLiteDatabase) = room.onOpen(db)

        override fun onCorruption(db: SupportSQLiteDatabase) {
            AppLog.e(TAG, "The database ${file.name} is damaged and is replaced by an empty one")
            keepCopy(file)
            onDamaged()
            room.onCorruption(db)
        }
    }

    /** The write-ahead log goes along, as it can hold changes that are not in the database yet. */
    private fun keepCopy(file: File) {
        val copy = corruptDatabaseCopy(file)
        val log = File(file.path + WAL)
        val logCopy = File(copy.path + WAL)
        try {
            Files.copy(file.toPath(), copy.toPath(), StandardCopyOption.REPLACE_EXISTING)
            // One of an earlier damage would not match the new copy.
            Files.deleteIfExists(logCopy.toPath())
            if (log.exists()) Files.copy(log.toPath(), logCopy.toPath())
        } catch (e: IOException) {
            AppLog.w(TAG, "Could not keep a copy of the damaged database", e)
        } catch (e: SecurityException) {
            AppLog.w(TAG, "Could not keep a copy of the damaged database", e)
        }
    }

    private companion object {
        const val TAG = "DamagedDatabase"
        const val WAL = "-wal"
    }
}
