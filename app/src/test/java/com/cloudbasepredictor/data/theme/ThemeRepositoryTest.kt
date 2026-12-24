package com.cloudbasepredictor.data.theme

import android.content.SharedPreferences
import com.cloudbasepredictor.data.place.FavoritePlacesBackupStore
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeRepositoryTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private fun backupStore(prefs: SharedPreferences = FakeSharedPreferences()) =
        FavoritePlacesBackupStore(prefs, json)

    @Test
    fun defaultIsAuto() {
        val repo = SharedPrefsThemeRepository(userPreferences(FakeSharedPreferences(), backupStore()))

        assertEquals(ThemePreference.AUTO, repo.preference.value)
    }

    @Test
    fun validLocalPreferenceLoadsBeforeBackup() {
        val prefs = FakeSharedPreferences().apply {
            edit().putString("theme_preference", ThemePreference.LIGHT.name).apply()
        }
        val backupStore = backupStore().apply { saveThemePreference(ThemePreference.DARK) }

        val repo = SharedPrefsThemeRepository(userPreferences(prefs, backupStore))

        assertEquals(ThemePreference.LIGHT, repo.preference.value)
    }

    @Test
    fun backupPreferenceRestoresWhenLocalPreferenceIsMissing() {
        val prefs = FakeSharedPreferences()
        val backupStore = backupStore().apply { saveThemePreference(ThemePreference.DARK) }

        val repo = SharedPrefsThemeRepository(userPreferences(prefs, backupStore))

        assertEquals(ThemePreference.DARK, repo.preference.value)
        assertEquals("DARK", prefs.getString("theme_preference", null))
    }

    @Test
    fun setPreference_persistsToLocalPrefsAndBackup() {
        val prefs = FakeSharedPreferences()
        val backupStore = backupStore()
        val repo = SharedPrefsThemeRepository(userPreferences(prefs, backupStore))

        repo.setPreference(ThemePreference.DARK)

        assertEquals(ThemePreference.DARK, repo.preference.value)
        assertEquals("DARK", prefs.getString("theme_preference", null))
        assertEquals(ThemePreference.DARK, backupStore.readThemePreference())
    }

    @Test
    fun setPreference_auto_persistsLocallyButIsNotBackedUp() {
        val prefs = FakeSharedPreferences()
        val backupStore = backupStore().apply { saveThemePreference(ThemePreference.DARK) }
        val repo = SharedPrefsThemeRepository(userPreferences(prefs, backupStore))

        repo.setPreference(ThemePreference.AUTO)

        assertEquals("AUTO", prefs.getString("theme_preference", null))
        assertEquals(null, backupStore.readThemePreference())
    }
}
