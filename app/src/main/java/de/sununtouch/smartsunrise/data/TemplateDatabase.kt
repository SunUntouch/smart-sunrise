package de.sununtouch.smartsunrise.data

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Stores the templates of alarms, in the same table as the alarms but in a file of its own, so that a template has
 * every setting of an alarm and can never be planned or ring. Every change to [AlarmEntity] needs a new version here as
 * well, with an AutoMigration, just like in [AlarmDatabase].
 */
@Database(
    entities = [AlarmEntity::class],
    version = 8,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8),
    ],
)
abstract class TemplateDatabase : RoomDatabase() {
    /** Created by Room. */
    abstract fun alarmDao(): AlarmDao
}
