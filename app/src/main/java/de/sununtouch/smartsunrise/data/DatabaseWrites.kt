package de.sununtouch.smartsunrise.data

import android.database.sqlite.SQLiteException

/**
 * Runs [save], which writes to a database. A write error, such as a full storage, is logged as [failure], as it must
 * not take down this process, in which the alarms run.
 *
 * @return Whether it was written.
 */
internal suspend fun savingDatabase(failure: String, save: suspend () -> Unit): Boolean = try {
    save()
    true
} catch (e: SQLiteException) {
    AppLog.e("Database", failure, e)
    false
}
