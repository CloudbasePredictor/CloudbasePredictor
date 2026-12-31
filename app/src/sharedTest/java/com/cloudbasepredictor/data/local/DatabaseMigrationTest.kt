package com.cloudbasepredictor.data.local

import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.di.DatabaseModule
import java.io.File
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A database of every version, made from its exported schema with a row in each table, is opened by the
 * database of the app. The versions come from [AppDatabase] itself; the latest one shows that its schema is
 * the exported one. Without a migration the app starts with an
 * empty database and says nothing, so the rows are what shows it.
 */
@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val isolatedContext = object : ContextWrapper(context) {
        override fun getDatabasePath(name: String): File = context.getDatabasePath(TEST_DB_NAME)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(TEST_DB_NAME)
    }

    @Test
    fun everyVersionKeepsItsRows() {
        val latest = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val (latestVersion, latestTables) = latest.openHelper.writableDatabase.run { version to tables() }
        latest.close()
        assertTrue("saved_places" in latestTables)
        assertNull("a schema newer than version $latestVersion of the app", schemaFile(latestVersion + 1))

        for (version in 1..latestVersion) {
            context.deleteDatabase(TEST_DB_NAME)
            val saved = createDatabase(version)

            val migrated = appDatabase()
            try {
                val database = migrated.openHelper.writableDatabase
                assertEquals("tables after version $version", latestTables, database.tables())
                for ((table, row) in saved.filterKeys { it in latestTables }) {
                    val kept = database.rows(table)
                    assertEquals("rows of $table after version $version", 1, kept.size)
                    assertEquals("$table after version $version", row, kept.single().filterKeys { it in row })
                }
            } finally {
                migrated.close()
            }
        }
    }

    private fun appDatabase(): AppDatabase = DatabaseModule.provideAppDatabase(
        context = isolatedContext,
        databaseErrorManager = DatabaseErrorManager(
            isolatedContext,
            context.getSharedPreferences(TEST_HEALTH_PREFS, Context.MODE_PRIVATE),
        ),
    )

    private fun schemaFile(version: Int): URL? =
        javaClass.classLoader?.getResource("${AppDatabase::class.java.name}/$version.json")

    /** Creates the database as Room did in that version and returns the row of each table. */
    private fun createDatabase(version: Int): Map<String, Map<String, String?>> {
        val text = requireNotNull(schemaFile(version)) { "no exported schema of version $version" }.readText()
        val schema = JSONObject(text).getJSONObject("database")
        val file = context.getDatabasePath(TEST_DB_NAME).apply { parentFile?.mkdirs() }
        return SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
            schema.getJSONArray("setupQueries").strings().forEach(database::execSQL)
            database.version = version
            schema.getJSONArray("entities").objects().associate { entity ->
                val table = entity.getString("tableName")
                val indices = entity.optJSONArray("indices")?.objects().orEmpty()
                (listOf(entity) + indices).forEach {
                    database.execSQL(it.getString("createSql").replace("\${TABLE_NAME}", table))
                }
                table to insertRow(database, table, entity.getJSONArray("fields").objects())
            }
        }
    }

    private fun insertRow(database: SQLiteDatabase, table: String, fields: List<JSONObject>): Map<String, String?> {
        val row = fields.withIndex().associate { (index, field) ->
            val number = index + 1
            val column = field.getString("columnName")
            val affinity = field.getString("affinity")
            column to when {
                // The app and a migration look for favorites by this value.
                column == "isFavorite" -> "1"
                affinity == "TEXT" -> "text $number"
                affinity == "INTEGER" -> "$number"
                affinity == "REAL" -> "$number.5"
                else -> error("a row with $affinity needs a value here")
            }
        }
        database.insertOrThrow(table, null, ContentValues().apply { row.forEach(::put) })
        return row
    }

    private fun SupportSQLiteDatabase.tables(): Set<String> =
        rows("sqlite_master").filter { it["type"] == "table" }.mapNotNull { it["name"] }.toSet()

    private fun SupportSQLiteDatabase.rows(table: String): List<Map<String, String?>> =
        query("SELECT * FROM `$table`").use { cursor ->
            List(cursor.count) {
                cursor.moveToNext()
                cursor.columnNames.withIndex().associate { (index, name) -> name to cursor.getString(index) }
            }
        }

    private fun JSONArray.strings(): List<String> = List(length(), ::getString)

    private fun JSONArray.objects(): List<JSONObject> = List(length(), ::getJSONObject)

    private companion object {
        const val TEST_DB_NAME = "migration-test.db"
        const val TEST_HEALTH_PREFS = "migration_test_health"
    }
}
