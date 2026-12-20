package com.cloudbasepredictor.web.preferences

import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.web.i18n.WebLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebPreferencesTest {
    @Test
    fun valuesRoundTripThroughCommonStorageContract() {
        val storage = InMemoryKeyValueStorage()
        val first = WebPreferences(storage)

        first.selectUnitPreset(UnitPreset.AVIATION)
        first.selectTheme(ThemePreference.DARK)
        first.selectMapLayer(MapLayerPreference.NASA_GIBS)
        first.setStartWithFavorites(false)
        first.selectForecastModel(ForecastModel.ECMWF_IFS)
        first.setShowLaunchSites(false)
        first.selectLanguage(WebLanguage.RUSSIAN)

        val restored = WebPreferences(storage).state.value
        assertEquals(UnitPreset.AVIATION, restored.unitPreset)
        assertEquals(ThemePreference.DARK, restored.themePreference)
        assertEquals(MapLayerPreference.NASA_GIBS, restored.mapLayer)
        assertFalse(restored.startWithFavorites)
        assertEquals(ForecastModel.ECMWF_IFS, restored.forecastModel)
        assertFalse(restored.showLaunchSites)
        assertEquals(WebLanguage.RUSSIAN, restored.language)
    }

    @Test
    fun showLaunchSitesDefaultsToEnabledLikeAndroid() {
        val preferences = WebPreferences(InMemoryKeyValueStorage())

        assertTrue(preferences.state.value.showLaunchSites)
    }

    @Test
    fun languageDefaultsToSystem() {
        assertEquals(WebLanguage.SYSTEM, WebPreferences(InMemoryKeyValueStorage()).state.value.language)
    }

    @Test
    fun storedLanguageThatIsNoLongerOfferedIsShownAsSystemAndKeptInStorage() {
        val storage = InMemoryKeyValueStorage()
        WebPreferences(storage).selectLanguage(WebLanguage.THAI)

        assertEquals(WebLanguage.SYSTEM, WebPreferences(storage).state.value.language)
        assertEquals(WebLanguage.THAI.name, storage.getString("app_language"))
    }
}
