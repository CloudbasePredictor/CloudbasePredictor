package com.cloudbasepredictor.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Schema 1 shipped up to v1.3.0 and schema 2 since; both must reach the latest one intact. */
@RunWith(Parameterized::class)
class DatabaseMigrationTest(private val startVersion: Int) {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    @Test
    fun migrateToLatest_keepsSavedPlacesAndDropsLaunchSiteCache() {
        helper.createDatabase(TEST_DB_NAME, startVersion).use { db ->
            db.execSQL(
                "INSERT INTO saved_places (id, name, latitude, longitude, isFavorite) " +
                    "VALUES ('brauneck', 'Brauneck', 47.66, 11.52, 1)",
            )
            if (startVersion >= 2) {
                db.execSQL(
                    "INSERT INTO paragliding_launch_bounds_cache " +
                        "(boundsKey, south, west, north, east, fetchedAtMillis) VALUES ('k', 0, 0, 1, 1, 0)",
                )
            }
        }

        helper.runMigrationsAndValidate(TEST_DB_NAME, LATEST_VERSION, true, *ALL_MIGRATIONS).use { db ->
            db.query("SELECT name FROM saved_places").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToFirst()
                assertEquals("Brauneck", cursor.getString(0))
            }
            db.query("SELECT name FROM sqlite_master WHERE name LIKE 'paragliding_%'").use { cursor ->
                assertEquals(0, cursor.count)
            }
        }
    }

    companion object {
        private const val TEST_DB_NAME = "migration-test.db"
        private const val LATEST_VERSION = 3

        @JvmStatic
        @Parameterized.Parameters(name = "from version {0}")
        fun startVersions(): List<Int> = listOf(1, 2)
    }
}
