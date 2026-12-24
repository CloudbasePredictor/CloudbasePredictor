package com.cloudbasepredictor.data.map

import com.cloudbasepredictor.data.place.FavoritePlacesBackupStore
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class MapLayerRepositoryTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Test
    fun mapLayerEntries_keepExternalEsriLayerLast() {
        assertEquals(
            listOf(
                MapLayerPreference.OPENFREEMAP,
                MapLayerPreference.OPENTOPOMAP,
                MapLayerPreference.NASA_GIBS,
                MapLayerPreference.ESRI_WORLD_IMAGERY,
            ),
            MapLayerPreference.entries.toList(),
        )
    }

    @Test
    fun validLocalPreferenceLoadsBeforeBackup() {
        val prefs = FakeSharedPreferences().apply {
            edit().putString("map_layer", MapLayerPreference.OPENFREEMAP.name).apply()
        }
        val backupStore = FavoritePlacesBackupStore(FakeSharedPreferences(), json).apply {
            saveMapLayer(MapLayerPreference.NASA_GIBS)
        }

        val repo = SharedPrefsMapLayerRepository(
            preferences = userPreferences(prefs, backupStore),
        )

        assertEquals(MapLayerPreference.OPENFREEMAP, repo.selectedLayer.value)
    }

    @Test
    fun backupPreferenceRestoresWhenLocalPreferenceIsMissing() {
        val prefs = FakeSharedPreferences()
        val backupStore = FavoritePlacesBackupStore(FakeSharedPreferences(), json).apply {
            saveMapLayer(MapLayerPreference.NASA_GIBS)
        }

        val repo = SharedPrefsMapLayerRepository(
            preferences = userPreferences(prefs, backupStore),
        )

        assertEquals(MapLayerPreference.NASA_GIBS, repo.selectedLayer.value)
        assertEquals("NASA_GIBS", prefs.getString("map_layer", null))
    }

    @Test
    fun oldBackupWithoutMapLayerKeepsOpenFreeMapDefault() {
        val backupPrefs = FakeSharedPreferences().apply {
            edit()
                .putString(
                    "payload",
                    """
                        {
                          "schemaVersion": 2,
                          "places": []
                        }
                    """.trimIndent(),
                )
                .apply()
        }

        val repo = SharedPrefsMapLayerRepository(
            preferences = userPreferences(FakeSharedPreferences(), FavoritePlacesBackupStore(backupPrefs, json)),
        )

        assertEquals(MapLayerPreference.OPENFREEMAP, repo.selectedLayer.value)
    }

    @Test
    fun setMapLayerPersistsToLocalPrefsAndBackup() {
        val prefs = FakeSharedPreferences()
        val backupStore = FavoritePlacesBackupStore(FakeSharedPreferences(), json)
        val repo = SharedPrefsMapLayerRepository(
            preferences = userPreferences(prefs, backupStore),
        )

        repo.selectLayer(MapLayerPreference.ESRI_WORLD_IMAGERY)

        assertEquals(MapLayerPreference.ESRI_WORLD_IMAGERY, repo.selectedLayer.value)
        assertEquals("ESRI_WORLD_IMAGERY", prefs.getString("map_layer", null))
        assertEquals(MapLayerPreference.ESRI_WORLD_IMAGERY, backupStore.readMapLayer())
    }
}
