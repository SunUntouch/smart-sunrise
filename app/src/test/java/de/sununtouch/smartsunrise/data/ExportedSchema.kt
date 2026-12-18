package de.sununtouch.smartsunrise.data

import android.content.Context
import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import java.io.File

/**
 * One version of a Room database as exported to `app/schemas/`, read without Room, so that migration tests can build a
 * database file exactly as an older app version left it on a phone.
 *
 * This stands in for Room's `MigrationTestHelper`, which lives in `room-testing` and is not a dependency of this
 * project. Its two halves are [createDatabase], which creates the tables of this version, and [assertMatches], which
 * compares a migrated file with this version column by column.
 *
 * @property version The database version, which is the name of the JSON file.
 */
class ExportedSchema private constructor(val version: Int, json: JSONObject) {

    /** The `database` object of the exported file. */
    private val database = json.getJSONObject("database")

    /** The tables of this version. All databases here have exactly one, but nothing below relies on that. */
    val tables: List<Table> = database.getJSONArray("entities").let { entities ->
        List(entities.length()) { Table(entities.getJSONObject(it)) }
    }

    /** The hash Room writes into `room_master_table` and checks when it opens the file. */
    val identityHash: String = database.getString("identityHash")

    /** Statements Room runs after the tables, which create and fill `room_master_table`. */
    private val setupQueries: List<String> = database.getJSONArray("setupQueries").let { queries ->
        List(queries.length()) { queries.getString(it) }
    }

    /** Returns the table called [name], failing the test if this version has none. */
    fun table(name: String): Table = tables.firstOrNull { it.name == name }
        ?: error("Version $version has no table $name")

    /**
     * Creates the database file [name] in the app's database folder with the tables, indices and setup queries of this
     * version, inserts [rows] (table name to rows) and sets the user version, as the app of this version would have
     * left it. A file of the same name is deleted first.
     *
     * Each row may name more columns than this version has: only those that exist here are inserted, so one set of
     * typical rows serves every version. Columns the row does not name get the default of this version.
     */
    fun createDatabase(context: Context, name: String, rows: Map<String, List<Map<String, Any?>>> = emptyMap()) {
        context.deleteDatabase(name)
        val path = context.getDatabasePath(name).apply { parentFile?.mkdirs() }

        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            tables.forEach { table ->
                db.execSQL(table.createSql)
                table.indexSql.forEach(db::execSQL)
            }
            setupQueries.forEach(db::execSQL)
            rows.forEach { (tableName, tableRows) ->
                val table = table(tableName)
                tableRows.forEach { row -> db.insertOrThrow(tableName, null, table.contentValuesOf(row)) }
            }
            db.version = version
        }
    }

    /**
     * Asserts that [db] has exactly the tables, columns (type, NOT NULL, default), primary keys and indices of this
     * version and carries its identity hash, which is what Room's own `MigrationTestHelper` checks after a migration.
     */
    fun assertMatches(db: SQLiteDatabase) {
        assertEquals("user version", version, db.version)
        db.rawQuery("SELECT identity_hash FROM room_master_table WHERE id = 42", null).use { cursor ->
            assertEquals("identity hash rows", true, cursor.moveToFirst())
            assertEquals("identity hash", identityHash, cursor.getString(0))
        }
        tables.forEach { table -> table.assertMatches(db) }
    }

    /**
     * One table of the exported schema.
     *
     * @property name The table name, which replaces `${TABLE_NAME}` in the exported SQL.
     * @property columns The columns in the order Room creates them.
     * @property primaryKey The columns of the primary key in their order.
     */
    class Table internal constructor(json: JSONObject) {
        val name: String = json.getString("tableName")

        /** The `CREATE TABLE` statement of this version. */
        val createSql: String = json.getString("createSql").replace(TABLE_NAME, name)

        val columns: List<Column> = json.getJSONArray("fields").let { fields ->
            List(fields.length()) { Column(fields.getJSONObject(it)) }
        }

        val primaryKey: List<String> = json.getJSONObject("primaryKey").getJSONArray("columnNames").let { names ->
            List(names.length()) { names.getString(it) }
        }

        /** Index name to its `CREATE INDEX` statement. */
        private val indices: Map<String, String> = json.optJSONArray("indices")?.let { list ->
            (0 until list.length()).map(list::getJSONObject).associate { index ->
                index.getString("name") to index.getString("createSql").replace(TABLE_NAME, name)
            }
        } ?: emptyMap()

        /** The `CREATE INDEX` statements of this version. */
        val indexSql: Collection<String> get() = indices.values

        /** Returns the column called [name], or null if this version does not have it yet. */
        fun column(name: String): Column? = columns.firstOrNull { it.name == name }

        /** Turns the columns of [row] that this version has into values for an insert. */
        internal fun contentValuesOf(row: Map<String, Any?>) = ContentValues().apply {
            row.filterKeys { column(it) != null }.forEach { (column, value) ->
                when (value) {
                    null -> putNull(column)
                    is Boolean -> put(column, if (value) 1L else 0L)
                    is Int -> put(column, value.toLong())
                    is Long -> put(column, value)
                    is Double -> put(column, value)
                    is String -> put(column, value)
                    else -> error("Unsupported value $value for $column")
                }
            }
        }

        /** Compares the table in [db] with this version, see [ExportedSchema.assertMatches]. */
        internal fun assertMatches(db: SQLiteDatabase) {
            val actual = db.rawQuery("PRAGMA table_info(`$name`)", null).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            ActualColumn(
                                name = cursor.getString(cursor.getColumnIndexOrThrow("name")),
                                type = cursor.getString(cursor.getColumnIndexOrThrow("type")).uppercase(),
                                notNull = cursor.getInt(cursor.getColumnIndexOrThrow("notnull")) != 0,
                                defaultValue = cursor.getString(cursor.getColumnIndexOrThrow("dflt_value"))
                                    .withoutNullDefault(),
                                primaryKeyPosition = cursor.getInt(cursor.getColumnIndexOrThrow("pk")),
                            ),
                        )
                    }
                }
            }
            val expected = columns.map { column ->
                ActualColumn(
                    name = column.name,
                    type = column.affinity,
                    notNull = column.notNull,
                    defaultValue = column.defaultValue,
                    primaryKeyPosition = primaryKey.indexOf(column.name) + 1,
                )
            }
            // Sorted by name, as a migration may add columns in another order than a fresh install creates them.
            assertEquals("columns of $name", expected.sortedBy { it.name }, actual.sortedBy { it.name })

            val actualIndices = db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = ? AND sql IS NOT NULL",
                arrayOf(name),
            ).use { cursor -> buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) } }
            assertEquals("indices of $name", indices.keys, actualIndices)
        }
    }

    /**
     * One column of the exported schema.
     *
     * @property affinity The SQLite type Room declares, e.g. `INTEGER` or `TEXT`.
     * @property defaultValue The SQL literal of the default, e.g. `'NONE'` or `10`, or null for none.
     */
    class Column internal constructor(json: JSONObject) {
        val name: String = json.getString("columnName")
        val affinity: String = json.getString("affinity").uppercase()
        val notNull: Boolean = json.optBoolean("notNull", false)
        val defaultValue: String? = if (json.has("defaultValue")) json.getString("defaultValue") else null

        /**
         * Returns the value a row gets for this column when nobody sets it: the default literal evaluated by
         * SQLite in [db], or null without a default. Comparable with [readValue].
         */
        fun defaultIn(db: SQLiteDatabase): Any? = defaultValue?.let { literal ->
            db.rawQuery("SELECT $literal", null).use { cursor ->
                cursor.moveToFirst()
                readValue(cursor, 0)
            }
        }
    }

    /** What `PRAGMA table_info` tells about a column, in the form the exported schema is compared in. */
    private data class ActualColumn(
        val name: String,
        val type: String,
        val notNull: Boolean,
        val defaultValue: String?,
        val primaryKeyPosition: Int,
    )

    /** Reading the exported files and the values of rows. */
    companion object {
        private const val TABLE_NAME = "\${TABLE_NAME}"

        /**
         * Returns null for an explicit `DEFAULT NULL`. Room's AutoMigration adds nullable columns with it, while a fresh
         * install creates them without a default; SQLite treats both alike, and so does Room's own schema check.
         */
        private fun String?.withoutNullDefault(): String? = takeUnless { it.equals("NULL", ignoreCase = true) }

        /** The folder of the exported schemas, relative to the `app` module, where Gradle runs the unit tests. */
        private val schemaRoot = File("schemas")

        /** Returns the folder holding the exported versions of the database class [databaseClass]. */
        fun directoryOf(databaseClass: Class<*>) = File(schemaRoot, databaseClass.name)

        /** Returns every exported version of [databaseClass], oldest first, failing if there is none. */
        fun versionsOf(databaseClass: Class<*>): List<Int> {
            val versions = directoryOf(databaseClass).listFiles { file -> file.extension == "json" }
                ?.mapNotNull { it.nameWithoutExtension.toIntOrNull() }
                ?.sorted()
                .orEmpty()
            if (versions.isEmpty()) fail("No exported schemas for ${databaseClass.name} in ${schemaRoot.absolutePath}")
            return versions
        }

        /** Reads version [version] of [databaseClass] from its exported file. */
        fun load(databaseClass: Class<*>, version: Int) =
            ExportedSchema(version, JSONObject(File(directoryOf(databaseClass), "$version.json").readText()))

        /**
         * Returns the value at [index] of [cursor] as Long, Double, String, ByteArray or null, so that values read
         * from different files compare equal exactly when SQLite stores the same value.
         */
        fun readValue(cursor: Cursor, index: Int): Any? = when (cursor.getType(index)) {
            Cursor.FIELD_TYPE_NULL -> null
            Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(index)
            Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(index)
            Cursor.FIELD_TYPE_BLOB -> cursor.getBlob(index).toList()
            else -> cursor.getString(index)
        }

        /** Turns a value of a typical row into the form [readValue] returns. */
        fun normalize(value: Any?): Any? = when (value) {
            is Boolean -> if (value) 1L else 0L
            is Int -> value.toLong()
            else -> value
        }
    }
}
