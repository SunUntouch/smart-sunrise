package de.sununtouch.smartsunrise.data

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Migrates both databases from every exported version to the newest one, as an update from any installed app version
 * would: the file is created in the schema of the start version with [TypicalAlarmRows], opened by Room, which runs
 * the migrations and checks the result against the compiled entities, and then compared with the newest exported
 * schema and with the rows put in. A migration error on an update would delete or garble real alarms.
 *
 * New schema versions get their cases by themselves, as the start versions are read from `app/schemas/`.
 *
 * @property label The name of the database in the test report.
 * @property databaseClass The Room database under test.
 * @property startVersion The version the file is created in.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DatabaseMigrationPathTest(
    @Suppress("unused") private val label: String,
    private val databaseClass: Class<out RoomDatabase>,
    private val startVersion: Int,
) {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val fileName = "migration-${databaseClass.simpleName}-$startVersion.db"

    @Test
    fun `migrates to the newest exported schema and keeps every row`() {
        val start = ExportedSchema.load(databaseClass, startVersion)
        val newest = ExportedSchema.load(databaseClass, ExportedSchema.versionsOf(databaseClass).last())
        start.createDatabase(context, fileName, TypicalAlarmRows.all)

        try {
            val database = Room.databaseBuilder(context, databaseClass, fileName).build()
            try {
                // Opening runs the migrations and Room's own check against the entities.
                database.openHelper.writableDatabase
                assertRowsReadable(database)
            } finally {
                database.close()
            }

            openReadOnly().use { db ->
                newest.assertMatches(db)
                assertRowsKept(db, start.table(TypicalAlarmRows.TABLE), newest.table(TypicalAlarmRows.TABLE))
            }
        } finally {
            context.deleteDatabase(fileName)
        }
    }

    /** Reads every typical row back through the app's own mapping, as the alarm list and the scheduler do. */
    private fun assertRowsReadable(database: RoomDatabase) {
        val dao = when (database) {
            is AlarmDatabase -> database.alarmDao()
            is TemplateDatabase -> database.alarmDao()
            else -> error("Unknown database ${database.javaClass}")
        }
        val repository = AlarmRepository(dao)
        TypicalAlarmRows.all.getValue(TypicalAlarmRows.TABLE).forEach { row ->
            val id = row.getValue("id") as Long
            val alarm = runBlocking { repository.get(id) }
            assertNotNull("alarm $id after the migration", alarm)
            assertEquals("name of alarm $id", row["name"], alarm!!.name)
        }
    }

    /**
     * Asserts for each typical row that every column the start version had keeps its value and every column added
     * since has the default of the newest version, or null where it has none.
     */
    private fun assertRowsKept(db: SQLiteDatabase, startTable: ExportedSchema.Table, newestTable: ExportedSchema.Table) {
        TypicalAlarmRows.all.getValue(TypicalAlarmRows.TABLE).forEach { row ->
            val id = row.getValue("id")
            val expected = newestTable.columns.associate { column ->
                val startColumn = startTable.column(column.name)
                column.name to when {
                    startColumn != null && column.name in row -> ExportedSchema.normalize(row[column.name])
                    startColumn != null -> startColumn.defaultIn(db)
                    else -> column.defaultIn(db)
                }
            }
            val actual = db.rawQuery("SELECT * FROM `${newestTable.name}` WHERE id = ?", arrayOf(id.toString()))
                .use { cursor ->
                    assertEquals("rows with id $id", true, cursor.moveToFirst())
                    cursor.columnNames.indices.associate { index ->
                        cursor.getColumnName(index) to ExportedSchema.readValue(cursor, index)
                    }
                }
            assertEquals("row $id", expected, actual)
        }
        db.rawQuery("SELECT COUNT(*) FROM `${newestTable.name}`", null).use { cursor ->
            cursor.moveToFirst()
            assertEquals("row count", TypicalAlarmRows.all.getValue(TypicalAlarmRows.TABLE).size, cursor.getInt(0))
        }
    }

    private fun openReadOnly(): SQLiteDatabase =
        SQLiteDatabase.openDatabase(context.getDatabasePath(fileName).path, null, SQLiteDatabase.OPEN_READONLY)

    /** The cases: every exported version of each database as the start version, the newest included. */
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} from version {2}")
        fun parameters(): List<Array<Any>> = listOf(AlarmDatabase::class.java, TemplateDatabase::class.java)
            .flatMap { databaseClass ->
                ExportedSchema.versionsOf(databaseClass).map { version -> arrayOf<Any>(databaseClass.simpleName, databaseClass, version) }
            }
    }
}
