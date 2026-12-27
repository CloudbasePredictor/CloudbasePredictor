package com.cloudbasepredictor.data.theme

import android.content.SharedPreferences
import com.cloudbasepredictor.data.place.FavoritePlacesBackupStore
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeSettingTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private fun backupStore(prefs: SharedPreferences = FakeSharedPreferences()) =
        FavoritePlacesBackupStore(prefs, json)

    @Test
    fun defaultIsAuto() {
        val preferences = userPreferences(FakeSharedPreferences(), backupStore())

        assertEquals(ThemePreference.AUTO, preferences.themePreference.value)
    }

    @Test
    fun validLocalPreferenceLoadsBeforeBackup() {
        val prefs = FakeSharedPreferences().apply {
            edit().putString("theme_preference", ThemePreference.LIGHT.name).apply()
        }
        val backupStore = backupStore().apply { saveThemePreference(ThemePreference.DARK) }

        val preferences = userPreferences(prefs, backupStore)

        assertEquals(ThemePreference.LIGHT, preferences.themePreference.value)
    }

    @Test
    fun backupPreferenceRestoresWhenLocalPreferenceIsMissing() {
        val prefs = FakeSharedPreferences()
        val backupStore = backupStore().apply { saveThemePreference(ThemePreference.DARK) }

        val preferences = userPreferences(prefs, backupStore)

        assertEquals(ThemePreference.DARK, preferences.themePreference.value)
        assertEquals("DARK", prefs.getString("theme_preference", null))
    }

    @Test
    fun setPreference_persistsToLocalPrefsAndBackup() {
        val prefs = FakeSharedPreferences()
        val backupStore = backupStore()
        val preferences = userPreferences(prefs, backupStore)

        preferences.selectTheme(ThemePreference.DARK)

        assertEquals(ThemePreference.DARK, preferences.themePreference.value)
        assertEquals("DARK", prefs.getString("theme_preference", null))
        assertEquals(ThemePreference.DARK, backupStore.readThemePreference())
    }

    @Test
    fun setPreference_auto_persistsLocallyButIsNotBackedUp() {
        val prefs = FakeSharedPreferences()
        val backupStore = backupStore().apply { saveThemePreference(ThemePreference.DARK) }
        val preferences = userPreferences(prefs, backupStore)

        preferences.selectTheme(ThemePreference.AUTO)

        assertEquals("AUTO", prefs.getString("theme_preference", null))
        assertEquals(null, backupStore.readThemePreference())
    }
}
