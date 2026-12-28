package com.cloudbasepredictor.data.preferences

import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.WindSpeedUnit
import com.cloudbasepredictor.model.ForecastModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UserPreferencesTest {
    @Test
    fun defaultsMatchTheReleasedApps() {
        val preferences = UserPreferences(InMemoryKeyValueStorage())

        assertEquals(UnitPreset.METRIC_KMH, preferences.unitPreset.value)
        assertEquals(ThemePreference.AUTO, preferences.themePreference.value)
        assertEquals(MapLayerPreference.OPENFREEMAP, preferences.mapLayer.value)
        assertTrue(preferences.startWithFavorites.value)
        assertEquals(ForecastModel.ICON_SEAMLESS, preferences.forecastModel.value)
        assertTrue(preferences.showLaunchSites.value)
        assertTrue(preferences.showFoehn.value)
        assertEquals(AppLanguage.SYSTEM, preferences.language.value)
    }

    @Test
    fun foehnCanBeTurnedOffAndStaysOff() {
        val storage = InMemoryKeyValueStorage()
        UserPreferences(storage).setShowFoehn(false)

        assertEquals(false, storage.getBoolean("show_foehn"))
        assertFalse(UserPreferences(storage).showFoehn.value)
    }

    @Test
    fun aromeStaysTheModelUnderTheNameOfEarlierVersions() {
        val storage = InMemoryKeyValueStorage().apply {
            putString("selected_forecast_model", "meteofrance_arome_france_hd")
        }

        assertEquals(ForecastModel.METEOFRANCE_AROME, UserPreferences(storage).forecastModel.value)
    }

    // The keys and values exactly as the released Android app and the released web app wrote them.
    @Test
    fun readsSettingsSavedByTheReleasedApps() {
        val storage = InMemoryKeyValueStorage().apply {
            putString("unit_preset", "AVIATION")
            putString("theme_preference", "DARK")
            putString("map_layer", "NASA_GIBS")
            putBoolean("start_with_favorites", false)
            putString("selected_forecast_model", "ecmwf_ifs025")
            putBoolean("show_launch_sites", false)
            putString("app_language", "RUSSIAN")
        }

        val preferences = UserPreferences(storage)

        assertEquals(UnitPreset.AVIATION, preferences.unitPreset.value)
        assertEquals(WindSpeedUnit.KT, preferences.displayUnits.value.windSpeed)
        assertEquals(ThemePreference.DARK, preferences.themePreference.value)
        assertEquals(MapLayerPreference.NASA_GIBS, preferences.mapLayer.value)
        assertFalse(preferences.startWithFavorites.value)
        assertEquals(ForecastModel.ECMWF_IFS, preferences.forecastModel.value)
        assertFalse(preferences.showLaunchSites.value)
        assertEquals(AppLanguage.RUSSIAN, preferences.language.value)
    }

    @Test
    fun writesTheFormsTheReleasedAppsRead() {
        val storage = InMemoryKeyValueStorage()
        UserPreferences(storage).apply {
            selectUnitPreset(UnitPreset.IMPERIAL)
            selectTheme(ThemePreference.LIGHT)
            selectMapLayer(MapLayerPreference.ESRI_WORLD_IMAGERY)
            setStartWithFavorites(false)
            selectForecastModel(ForecastModel.ICON_D2)
            setShowLaunchSites(false)
            selectLanguage(AppLanguage.GERMAN)
        }

        assertEquals("IMPERIAL", storage.getString("unit_preset"))
        assertEquals("LIGHT", storage.getString("theme_preference"))
        assertEquals("ESRI_WORLD_IMAGERY", storage.getString("map_layer"))
        assertEquals(false, storage.getBoolean("start_with_favorites"))
        assertEquals("icon_d2", storage.getString("selected_forecast_model"))
        assertEquals(false, storage.getBoolean("show_launch_sites"))
        assertEquals("GERMAN", storage.getString("app_language"))
    }

    @Test
    fun changesShowAtOnce() {
        val preferences = UserPreferences(InMemoryKeyValueStorage()).apply {
            selectUnitPreset(UnitPreset.AVIATION)
            selectTheme(ThemePreference.DARK)
            selectMapLayer(MapLayerPreference.NASA_GIBS)
            setStartWithFavorites(false)
            selectForecastModel(ForecastModel.ICON_D2)
            setShowLaunchSites(false)
            setShowFoehn(false)
            selectLanguage(AppLanguage.GERMAN)
        }

        assertEquals(UnitPreset.AVIATION, preferences.unitPreset.value)
        assertEquals(WindSpeedUnit.KT, preferences.displayUnits.value.windSpeed)
        assertEquals(ThemePreference.DARK, preferences.themePreference.value)
        assertEquals(MapLayerPreference.NASA_GIBS, preferences.mapLayer.value)
        assertFalse(preferences.startWithFavorites.value)
        assertEquals(ForecastModel.ICON_D2, preferences.forecastModel.value)
        assertFalse(preferences.showLaunchSites.value)
        assertFalse(preferences.showFoehn.value)
        assertEquals(AppLanguage.GERMAN, preferences.language.value)
    }

    @Test
    fun valuesThatAreNoLongerKnownFallBackToTheDefaults() {
        val storage = InMemoryKeyValueStorage().apply {
            putString("unit_preset", "FURLONGS")
            putString("theme_preference", "SEPIA")
            putString("map_layer", "GONE")
            putString("selected_forecast_model", "unknown_model")
            putString("app_language", "KLINGON")
        }

        val preferences = UserPreferences(storage)

        assertEquals(UnitPreset.METRIC_KMH, preferences.unitPreset.value)
        assertEquals(ThemePreference.AUTO, preferences.themePreference.value)
        assertEquals(MapLayerPreference.OPENFREEMAP, preferences.mapLayer.value)
        assertEquals(ForecastModel.ICON_SEAMLESS, preferences.forecastModel.value)
        assertEquals(AppLanguage.SYSTEM, preferences.language.value)
    }

    @Test
    fun storedLanguageThatIsNotOfferedIsShownAsSystemAndKeptInStorage() {
        val storage = InMemoryKeyValueStorage().apply { putString("app_language", "THAI") }

        val preferences = UserPreferences(storage, offeredLanguages = listOf(AppLanguage.SYSTEM, AppLanguage.ENGLISH))

        assertEquals(AppLanguage.SYSTEM, preferences.language.value)
        assertEquals("THAI", storage.getString("app_language"))
    }

    @Test
    fun backupFillsMissingAndUnreadableSettingsAndIsWrittenBack() {
        val storage = InMemoryKeyValueStorage().apply { putString("theme_preference", "SEPIA") }
        val backup = FakeBackup(
            unitPreset = UnitPreset.METRIC_MPS,
            themePreference = ThemePreference.DARK,
            mapLayer = MapLayerPreference.OPENTOPOMAP,
            startWithFavorites = false,
        )

        val preferences = UserPreferences(storage, backup)

        assertEquals(UnitPreset.METRIC_MPS, preferences.unitPreset.value)
        assertEquals(ThemePreference.DARK, preferences.themePreference.value)
        assertEquals(MapLayerPreference.OPENTOPOMAP, preferences.mapLayer.value)
        assertFalse(preferences.startWithFavorites.value)
        assertEquals("METRIC_MPS", storage.getString("unit_preset"))
        assertEquals("DARK", storage.getString("theme_preference"))
        assertEquals("OPENTOPOMAP", storage.getString("map_layer"))
        assertEquals(false, storage.getBoolean("start_with_favorites"))
    }

    @Test
    fun storedSettingsComeBeforeTheBackup() {
        val storage = InMemoryKeyValueStorage().apply {
            putString("unit_preset", "IMPERIAL")
            putString("theme_preference", "LIGHT")
            putString("map_layer", "OPENFREEMAP")
            putBoolean("start_with_favorites", true)
        }
        val backup = FakeBackup(
            unitPreset = UnitPreset.AVIATION,
            themePreference = ThemePreference.DARK,
            mapLayer = MapLayerPreference.NASA_GIBS,
            startWithFavorites = false,
        )

        val preferences = UserPreferences(storage, backup)

        assertEquals(UnitPreset.IMPERIAL, preferences.unitPreset.value)
        assertEquals(ThemePreference.LIGHT, preferences.themePreference.value)
        assertEquals(MapLayerPreference.OPENFREEMAP, preferences.mapLayer.value)
        assertTrue(preferences.startWithFavorites.value)
    }

    @Test
    fun changesAreSavedToTheBackup() {
        val backup = FakeBackup()
        UserPreferences(InMemoryKeyValueStorage(), backup).apply {
            selectUnitPreset(UnitPreset.AVIATION)
            selectTheme(ThemePreference.LIGHT)
            selectMapLayer(MapLayerPreference.NASA_GIBS)
            setStartWithFavorites(false)
        }

        assertEquals(UnitPreset.AVIATION, backup.unitPreset)
        assertEquals(ThemePreference.LIGHT, backup.themePreference)
        assertEquals(MapLayerPreference.NASA_GIBS, backup.mapLayer)
        assertEquals(false, backup.startWithFavorites)
    }

    @Test
    fun valuesRoundTripThroughTheStorage() {
        val storage = InMemoryKeyValueStorage()
        UserPreferences(storage).apply {
            selectUnitPreset(UnitPreset.AVIATION)
            selectForecastModel(ForecastModel.ECMWF_IFS)
            selectLanguage(AppLanguage.FRENCH)
        }

        val restored = UserPreferences(storage)

        assertEquals(UnitPreset.AVIATION, restored.unitPreset.value)
        assertEquals(ForecastModel.ECMWF_IFS, restored.forecastModel.value)
        assertEquals(AppLanguage.FRENCH, restored.language.value)
    }

    private class FakeBackup(
        var unitPreset: UnitPreset? = null,
        var themePreference: ThemePreference? = null,
        var mapLayer: MapLayerPreference? = null,
        var startWithFavorites: Boolean? = null,
    ) : UserPreferencesBackup {
        override fun readUnitPreset() = unitPreset
        override fun saveUnitPreset(unitPreset: UnitPreset) { this.unitPreset = unitPreset }
        override fun readThemePreference() = themePreference
        override fun saveThemePreference(themePreference: ThemePreference) { this.themePreference = themePreference }
        override fun readMapLayer() = mapLayer
        override fun saveMapLayer(mapLayer: MapLayerPreference) { this.mapLayer = mapLayer }
        override fun readStartWithFavorites() = startWithFavorites
        override fun saveStartWithFavorites(startWithFavorites: Boolean) {
            this.startWithFavorites = startWithFavorites
        }
    }
}
