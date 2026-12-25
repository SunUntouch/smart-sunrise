package de.sununtouch.smartsunrise.domain

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The daily backup into a folder of the user. It is on exactly while a folder is chosen.
 *
 * @property folder The address of the folder, or null while the daily backup is off.
 * @property folderName The name of the folder for the user to read, or empty if its provider tells none.
 * @property lastSavedAt When the last backup was written into this folder, or null before the first one.
 * @property failedSince When the attempts began to fail, such as after the folder was deleted, or null if the last one
 * went well.
 * @property isFailureReported Whether a notification has told the user about these failures.
 */
data class AutoExport(
    val folder: String? = null,
    val folderName: String = "",
    val lastSavedAt: Instant? = null,
    val failedSince: Instant? = null,
    val isFailureReported: Boolean = false,
) {
    val isOn: Boolean get() = folder != null

    val hasFailed: Boolean get() = failedSince != null

    /**
     * Whether it is time for the notification. A folder of a cloud or on a card can be out of reach for a while, so it
     * waits for some days, and it comes once only for failures in a row, as the settings go on showing them.
     */
    fun needsReport(now: Instant): Boolean =
        isOn && !isFailureReported && failedSince != null && !now.isBefore(failedSince + REPORT_AFTER)

    /**
     * Whether a backup is missing for the calendar day of [now]. A last backup on a later day counts as missing too, as
     * a clock that was wrong for a while would otherwise hold back all backups until that day.
     */
    fun isDue(now: Instant, zone: ZoneId): Boolean =
        isOn && lastSavedAt?.atZone(zone)?.toLocalDate() != now.atZone(zone).toLocalDate()

    companion object {
        /** How many files stay in the folder. The text of the setting names this number too. */
        const val KEPT_FILES = 7

        private val REPORT_AFTER: Duration = Duration.ofDays(3)
        private val FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.ROOT)

        /**
         * The name of a backup written at [now]. It holds the time as well, so that a new file never takes the place of
         * an older one of the same day, such as the last good one before the app was installed again.
         */
        fun fileName(now: Instant, zone: ZoneId): String = "smart-sunrise-auto-${FILE_TIME.format(now.atZone(zone))}.json"

        /**
         * The files to delete from [files], which are sorted from the oldest to the newest. If all the files that stay
         * are among [withoutAlarms], the newest one with alarms stays too, as the alarms may have been lost
         * (smart-sunrise#172).
         */
        fun outdated(files: List<String>, withoutAlarms: Set<String> = emptySet()): List<String> {
            val old = files.dropLast(KEPT_FILES)
            if (files.takeLast(KEPT_FILES).any { it !in withoutAlarms }) return old
            val lastWithAlarms = lastWithAlarms(old, withoutAlarms)
            return old.filter { it != lastWithAlarms }
        }

        /** The newest of [files] that holds alarms. One from before the app kept track of that counts as if it did. */
        fun lastWithAlarms(files: List<String>, withoutAlarms: Set<String>): String? =
            files.lastOrNull { it !in withoutAlarms }
    }
}
