package com.cloudbasepredictor.data.map

import android.content.SharedPreferences
import com.cloudbasepredictor.data.place.FavoritePlacesBackupStore
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class MapStartupSettingTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private fun backupStore(prefs: SharedPreferences = FakeSharedPreferences()) =
        FavoritePlacesBackupStore(prefs, json)

    @Test
    fun defaultStartsWithFavorites() {
        val preferences = userPreferences(FakeSharedPreferences(), backupStore())

        assertEquals(true, preferences.startWithFavorites.value)
    }

    @Test
    fun setStartWithFavorites_persistsToPreferencesAndBackup() {
        val prefs = FakeSharedPreferences()
        val backupStore = backupStore()
        val preferences = userPreferences(prefs, backupStore)

        preferences.setStartWithFavorites(false)

        assertEquals(false, preferences.startWithFavorites.value)
        assertEquals(false, prefs.getBoolean("start_with_favorites", true))
        assertEquals(false, backupStore.readStartWithFavorites())
    }

    @Test
    fun persistedPreferenceRestores() {
        val prefs = FakeSharedPreferences().apply {
            edit().putBoolean("start_with_favorites", false).apply()
        }

        val preferences = userPreferences(prefs, backupStore())

        assertEquals(false, preferences.startWithFavorites.value)
    }

    @Test
    fun backupPreferenceRestoresWhenLocalPreferenceIsMissing() {
        val prefs = FakeSharedPreferences()
        val backupStore = backupStore().apply { saveStartWithFavorites(false) }

        val preferences = userPreferences(prefs, backupStore)

        assertEquals(false, preferences.startWithFavorites.value)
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

        val preferences = userPreferences(FakeSharedPreferences(), backupStore(backupPrefs))

        assertEquals(true, preferences.startWithFavorites.value)
    }
}
