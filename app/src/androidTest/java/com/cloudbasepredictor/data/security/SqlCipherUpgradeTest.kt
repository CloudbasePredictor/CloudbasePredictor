package com.cloudbasepredictor.data.security

import android.content.ContextWrapper
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.local.CachedForecastEntity
import com.cloudbasepredictor.data.local.SavedPlaceEntity
import com.cloudbasepredictor.di.DatabaseModule
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SqlCipherUpgradeTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @After
    fun tearDown() {
        context.deleteDatabase(TEST_DB_NAME)
    }

    @Test
    fun databaseWrittenBySqlCipher4141_opensWithCurrentLibrary() {
        context.deleteDatabase(TEST_DB_NAME)
        val databaseFile = context.getDatabasePath(TEST_DB_NAME)
        databaseFile.parentFile?.mkdirs()
        instrumentation.context.assets.open(FIXTURE_ASSET).use { fixture ->
            databaseFile.outputStream().use { fixture.copyTo(it) }
        }

        // Keep the app's database configuration and use an isolated test path.
        val isolatedContext = object : ContextWrapper(context) {
            override fun getDatabasePath(name: String) = databaseFile
        }
        val passphraseStore = object : DatabasePassphraseStore {
            override fun getOrCreate() = FIXTURE_PASSPHRASE
        }
        val database = DatabaseModule.provideAppDatabase(isolatedContext, passphraseStore)
        try {
            database.openHelper.readableDatabase.query("PRAGMA cipher_version").use { cursor ->
                assertTrue("PRAGMA cipher_version must return a row", cursor.moveToFirst())
                val cipherVersion = cursor.getString(0)
                Log.i(TAG, "SQLCipher version $cipherVersion")
                val expectedVersion = InstrumentationRegistry.getArguments().getString("sqlcipherVersion")
                assertEquals(expectedVersion, cipherVersion.substringBefore(' '))
            }

            runBlocking {
                assertEquals(listOf(FAVORITE_PLACE), database.savedPlaceDao().getFavoritePlaces())
                assertEquals(
                    CACHED_FORECAST,
                    database.forecastCacheDao().getCachedForecast(FAVORITE_PLACE.id, CACHED_FORECAST.modelApiName),
                )
            }
        } finally {
            database.close()
        }
    }

    private companion object {
        const val TAG = "SqlCipherUpgradeTest"
        const val TEST_DB_NAME = "sqlcipher_upgrade_test.db"
        // The Android 4.14.1 artifact reports native cipher version 4.14.0.
        const val FIXTURE_ASSET = "sqlcipher-4.14.1.db"
        const val FIXTURE_PASSPHRASE = "sqlcipher-upgrade-fixture"

        val FAVORITE_PLACE = SavedPlaceEntity(
            id = "fixture-place",
            name = "Fixture Ridge",
            latitude = 47.684,
            longitude = 11.526,
            isFavorite = true,
        )
        val CACHED_FORECAST = CachedForecastEntity(
            placeId = FAVORITE_PLACE.id,
            modelApiName = "best_match",
            resolvedModelApiName = "icon_seamless",
            forecastDays = 1,
            hourlyDataJson = """
                {"latitude":47.684,"longitude":11.526,"elevation":1555.0,"hourlyPoints":[],"dailyForecasts":[]}
            """.trimIndent(),
            fetchedAtMillis = 1_767_225_600_000L,
            nextExpectedUpdateMillis = 1_767_229_200_000L,
        )
    }
}
