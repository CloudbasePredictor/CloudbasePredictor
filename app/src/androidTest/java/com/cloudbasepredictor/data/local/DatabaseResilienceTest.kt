package com.cloudbasepredictor.data.local

import android.content.Context
import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.place.DefaultPlaceRepository
import com.cloudbasepredictor.data.place.FavoritePlacesBackupStore
import com.cloudbasepredictor.di.DatabaseModule
import com.cloudbasepredictor.di.DispatcherModule
import com.cloudbasepredictor.model.SavedPlace
import java.io.File
import java.security.KeyStore
import javax.crypto.KeyGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Database states left by earlier releases or by a damaged device end in a started app with favorites. */
@RunWith(AndroidJUnit4::class)
class DatabaseResilienceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val databaseFile = context.getDatabasePath(TEST_DB_NAME)
    private val isolatedContext = object : ContextWrapper(context) {
        override fun getDatabasePath(name: String): File = databaseFile

        override fun deleteDatabase(name: String): Boolean = context.deleteDatabase(TEST_DB_NAME)
    }
    private val healthPrefs = context.getSharedPreferences(TEST_HEALTH_PREFS, Context.MODE_PRIVATE)
    private val backupStore = FavoritePlacesBackupStore(
        prefs = context.getSharedPreferences(TEST_BACKUP_PREFS, Context.MODE_PRIVATE),
        json = Json,
    )

    @Before
    fun setUp() {
        context.deleteDatabase(TEST_DB_NAME)
        backupStore.saveFavoritePlaces(listOf(FAVORITE))
    }

    @After
    fun tearDown() {
        context.deleteDatabase(TEST_DB_NAME)
        context.deleteSharedPreferences(TEST_BACKUP_PREFS)
        context.deleteSharedPreferences(TEST_HEALTH_PREFS)
    }

    @Test
    fun upgradeFromEncryptedRelease_removesLegacyStateAndRestoresFavorites() {
        val legacyDatabase = context.getDatabasePath(LegacyDatabaseCleanup.LEGACY_DATABASE_NAME)
        legacyDatabase.parentFile?.mkdirs()
        // A database written by SQLCipher, as releases up to 1.9.2 left it.
        instrumentation.context.assets.open(ENCRYPTED_FIXTURE).use { fixture ->
            legacyDatabase.outputStream().use { fixture.copyTo(it) }
        }
        val legacyWal = File(legacyDatabase.path + "-wal").apply { writeText("wal") }
        LegacyDatabaseCleanup.LEGACY_PREFS_NAMES.forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().putString("k", "v").commit()
        }
        LegacyDatabaseCleanup.LEGACY_KEY_ALIASES.forEach(::generateKeystoreKey)

        LegacyDatabaseCleanup(context, DispatcherModule.provideApplicationScope(Dispatchers.IO)).run()

        assertFalse(legacyDatabase.exists())
        assertFalse(legacyWal.exists())
        val prefsDir = File(context.applicationInfo.dataDir, "shared_prefs")
        LegacyDatabaseCleanup.LEGACY_PREFS_NAMES.forEach { name ->
            assertFalse("$name must be deleted", File(prefsDir, "$name.xml").exists())
        }
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        LegacyDatabaseCleanup.LEGACY_KEY_ALIASES.forEach { alias ->
            assertFalse("$alias must be deleted", keyStore.containsAlias(alias))
        }
        assertFavoritesRestoredIntoDatabase()
    }

    @Test
    fun corruptDatabaseFile_isRecreatedAndFavoritesRestored() {
        databaseFile.parentFile?.mkdirs()
        databaseFile.writeText("not a database ".repeat(256))

        assertFavoritesRestoredIntoDatabase()
    }

    @Test
    fun failureInPreviousSession_resetsDatabaseOnNextStartAndRestoresFavorites() {
        databaseFile.parentFile?.mkdirs()
        // A readable file, so only the reset, not SQLite's corruption handling, can remove it.
        SQLiteDatabase.openOrCreateDatabase(databaseFile, null).use { it.execSQL("CREATE TABLE marker (id INTEGER)") }
        DatabaseErrorManager(isolatedContext, healthPrefs)
            .reportError(SQLiteException("no such table: forecast_cache"))

        // provideAppDatabase runs the pending reset before Room opens the file.
        assertFavoritesRestoredIntoDatabase()
        SQLiteDatabase.openDatabase(databaseFile.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT name FROM sqlite_master WHERE name = 'marker'", null).use { cursor ->
                assertEquals(0, cursor.count)
            }
        }
    }

    @Test
    fun fullOrLockedDatabase_disablesCacheForTheSessionOnly() {
        listOf(SQLiteFullException("database or disk is full"), SQLiteDatabaseLockedException("database is locked"))
            .forEach { error ->
                val session = DatabaseErrorManager(isolatedContext, healthPrefs)
                session.reportError(IllegalStateException("wrapped", error))
                assertFalse(session.isCacheAvailable)
                assertFalse(session.showError.value)
            }
        databaseFile.parentFile?.mkdirs()
        databaseFile.writeText("kept")

        DatabaseErrorManager(isolatedContext, healthPrefs).applyPendingReset()

        assertTrue("A full or locked database is not reset", databaseFile.exists())
    }

    private fun assertFavoritesRestoredIntoDatabase() {
        val errors = DatabaseErrorManager(isolatedContext, healthPrefs)
        val database = DatabaseModule.provideAppDatabase(isolatedContext, errors)
        try {
            val repository = DefaultPlaceRepository(
                savedPlaceDao = database.savedPlaceDao(),
                favoritePlacesBackupStore = backupStore,
                databaseErrorManager = errors,
                ioDispatcher = Dispatchers.IO,
                applicationScope = DispatcherModule.provideApplicationScope(Dispatchers.IO),
            )
            runBlocking {
                withTimeout(TIMEOUT_MILLIS) {
                    assertEquals(listOf(FAVORITE), repository.observeFavoritePlaces().first { it.isNotEmpty() })
                }
                // Read from the database itself, not the backup fallback: the file is usable again.
                assertEquals(listOf(FAVORITE.id), database.savedPlaceDao().getFavoritePlaces().map { it.id })
            }
        } finally {
            database.close()
        }
    }

    private fun generateKeystoreKey(alias: String) {
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
        }.generateKey()
    }

    private companion object {
        const val TEST_DB_NAME = "database_resilience_test.db"
        const val TEST_BACKUP_PREFS = "database_resilience_test_backup"
        const val TEST_HEALTH_PREFS = "database_resilience_test_health"
        const val ENCRYPTED_FIXTURE = "sqlcipher-4.14.1.db"
        const val TIMEOUT_MILLIS = 10_000L
        val FAVORITE: SavedPlace = SavedPlace.fromCoordinates(latitude = 47.684, longitude = 11.526)
            .copy(name = "Fixture Ridge", isFavorite = true)
    }
}
