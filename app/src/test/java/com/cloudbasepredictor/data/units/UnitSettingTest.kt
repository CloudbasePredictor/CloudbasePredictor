package com.cloudbasepredictor.data.units

import com.cloudbasepredictor.data.place.FavoritePlacesBackupStore
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class UnitSettingTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Test
    fun validLocalPreferenceLoadsBeforeBackup() {
        val prefs = FakeSharedPreferences().apply {
            edit().putString("unit_preset", UnitPreset.METRIC_MPS.name).apply()
        }
        val backupPrefs = FakeSharedPreferences()
        val backupStore = FavoritePlacesBackupStore(backupPrefs, json).apply {
            saveUnitPreset(UnitPreset.IMPERIAL)
        }

        val preferences = userPreferences(prefs, backupStore)

        assertEquals(UnitPreset.METRIC_MPS, preferences.unitPreset.value)
        assertEquals(WindSpeedUnit.MPS, preferences.displayUnits.value.windSpeed)
    }

    @Test
    fun backupPreferenceRestoresWhenLocalPreferenceIsMissing() {
        val prefs = FakeSharedPreferences()
        val backupStore = FavoritePlacesBackupStore(FakeSharedPreferences(), json).apply {
            saveUnitPreset(UnitPreset.AVIATION)
        }

        val preferences = userPreferences(prefs, backupStore)

        assertEquals(UnitPreset.AVIATION, preferences.unitPreset.value)
        assertEquals("AVIATION", prefs.getString("unit_preset", null))
    }

    @Test
    fun oldBackupWithoutUnitPresetKeepsMetricKmhDefault() {
        val backupPrefs = FakeSharedPreferences().apply {
            edit()
                .putString(
                    "payload",
                    """
                        {
                          "schemaVersion": 1,
                          "places": []
                        }
                    """.trimIndent(),
                )
                .apply()
        }

        val preferences = userPreferences(FakeSharedPreferences(), FavoritePlacesBackupStore(backupPrefs, json))

        assertEquals(UnitPreset.METRIC_KMH, preferences.unitPreset.value)
        assertEquals(WindSpeedUnit.KMH, preferences.displayUnits.value.windSpeed)
    }

    @Test
    fun setUnitPresetPersistsToLocalPrefsAndBackup() {
        val prefs = FakeSharedPreferences()
        val backupStore = FavoritePlacesBackupStore(FakeSharedPreferences(), json)
        val preferences = userPreferences(prefs, backupStore)

        preferences.selectUnitPreset(UnitPreset.IMPERIAL)

        assertEquals(UnitPreset.IMPERIAL, preferences.unitPreset.value)
        assertEquals("IMPERIAL", prefs.getString("unit_preset", null))
        assertEquals(UnitPreset.IMPERIAL, backupStore.readUnitPreset())
    }
}
