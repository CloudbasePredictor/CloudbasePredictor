package com.cloudbasepredictor.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    @Test
    fun migrateToLatest_keepsSavedPlacesAndDropsLaunchSiteCache() {
        helper.createDatabase(TEST_DB_NAME, 2).use { db ->
            db.execSQL(
                "INSERT INTO saved_places (id, name, latitude, longitude, isFavorite) " +
                    "VALUES ('brauneck', 'Brauneck', 47.66, 11.52, 1)",
            )
            db.execSQL(
                "INSERT INTO paragliding_launch_bounds_cache " +
                    "(boundsKey, south, west, north, east, fetchedAtMillis) VALUES ('k', 0, 0, 1, 1, 0)",
            )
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

    private companion object {
        const val TEST_DB_NAME = "migration-test.db"
        const val LATEST_VERSION = 3
    }
}
