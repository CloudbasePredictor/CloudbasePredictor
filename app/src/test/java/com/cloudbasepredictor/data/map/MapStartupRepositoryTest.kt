package com.cloudbasepredictor.data.map

import android.content.SharedPreferences
import com.cloudbasepredictor.data.place.FavoritePlacesBackupStore
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class MapStartupRepositoryTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private fun backupStore(prefs: SharedPreferences = FakeSharedPreferences()) =
        FavoritePlacesBackupStore(prefs, json)

    @Test
    fun defaultStartsWithFavorites() {
        val repository = SharedPrefsMapStartupRepository(userPreferences(FakeSharedPreferences(), backupStore()))

        assertEquals(true, repository.startWithFavorites.value)
    }

    @Test
    fun setStartWithFavorites_persistsToPreferencesAndBackup() {
        val prefs = FakeSharedPreferences()
        val backupStore = backupStore()
        val repository = SharedPrefsMapStartupRepository(userPreferences(prefs, backupStore))

        repository.setStartWithFavorites(false)

        assertEquals(false, repository.startWithFavorites.value)
        assertEquals(false, prefs.getBoolean("start_with_favorites", true))
        assertEquals(false, backupStore.readStartWithFavorites())
    }

    @Test
    fun persistedPreferenceRestores() {
        val prefs = FakeSharedPreferences().apply {
            edit().putBoolean("start_with_favorites", false).apply()
        }

        val repository = SharedPrefsMapStartupRepository(userPreferences(prefs, backupStore()))

        assertEquals(false, repository.startWithFavorites.value)
    }

    @Test
    fun backupPreferenceRestoresWhenLocalPreferenceIsMissing() {
        val prefs = FakeSharedPreferences()
        val backupStore = backupStore().apply { saveStartWithFavorites(false) }

        val repository = SharedPrefsMapStartupRepository(userPreferences(prefs, backupStore))

        assertEquals(false, repository.startWithFavorites.value)
        assertEquals(false, prefs.getBoolean("start_with_favorites", true))
    }

    @Test
    fun oldBackupWithoutStartWithFavoritesKeepsDefault() {
        val backupPrefs = FakeSharedPreferences().apply {
            edit()
                .putString(
                    "payload",
                    """
                        {
                          "schemaVersion": 3,
                          "places": []
                        }
                    """.trimIndent(),
                )
                .apply()
        }

        val repository = SharedPrefsMapStartupRepository(
            userPreferences(
                FakeSharedPreferences(),
                backupStore(backupPrefs),
            ),
        )

        assertEquals(true, repository.startWithFavorites.value)
    }
}
