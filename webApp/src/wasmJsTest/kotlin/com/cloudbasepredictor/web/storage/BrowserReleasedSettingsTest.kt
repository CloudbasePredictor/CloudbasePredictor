@file:Suppress("MagicNumber")

package com.cloudbasepredictor.web.storage

import com.cloudbasepredictor.data.forecast.ForecastChartViewportStore
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.ui.screens.forecast.MAX_TOP_ALTITUDE_KM
import com.cloudbasepredictor.ui.screens.forecast.MIN_TOP_ALTITUDE_KM
import com.cloudbasepredictor.web.i18n.WebLanguages
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The user-state document exactly as the released web app wrote it, read by the shared code. */
class BrowserReleasedSettingsTest {
    @Test
    fun everySettingOfTheReleasedWebAppIsRead() {
        val storage = fakeStorage(isFull = false)
        storage.setItem("state", RELEASED_USER_STATE)
        val keyValueStorage = BrowserLocalStorageKeyValueStorage("state", "legacy", storage)

        val preferences = UserPreferences(keyValueStorage, offeredLanguages = WebLanguages.menuOptions)

        assertEquals(UnitPreset.AVIATION, preferences.unitPreset.value)
        assertEquals(ThemePreference.DARK, preferences.themePreference.value)
        assertEquals(MapLayerPreference.NASA_GIBS, preferences.mapLayer.value)
        assertFalse(preferences.startWithFavorites.value)
        assertEquals(ForecastModel.ECMWF_IFS, preferences.forecastModel.value)
        assertFalse(preferences.showLaunchSites.value)
        // The released app had no foehn: it starts on.
        assertTrue(preferences.showFoehn.value)
        assertEquals(AppLanguage.RUSSIAN, preferences.language.value)
        assertEquals(6.5f, ForecastChartViewportStore(keyValueStorage).readTopAltitudeKm())
    }

    @Test
    fun foehnTurnedOffStaysOffAfterAReload() {
        val storage = fakeStorage(isFull = false)
        storage.setItem("state", RELEASED_USER_STATE)
        UserPreferences(
            BrowserLocalStorageKeyValueStorage("state", "legacy", storage),
            offeredLanguages = WebLanguages.menuOptions,
        ).setShowFoehn(false)

        val reloaded = UserPreferences(
            BrowserLocalStorageKeyValueStorage("state", "legacy", storage),
            offeredLanguages = WebLanguages.menuOptions,
        )

        assertFalse(reloaded.showFoehn.value)
        assertFalse(reloaded.showLaunchSites.value, "the other settings are kept")
    }

    @Test
    fun releasedHeightMovesToTheSharedKeyOnTheNextZoom() {
        val storage = fakeStorage(isFull = false)
        storage.setItem("state", RELEASED_USER_STATE)
        val written = BrowserLocalStorageKeyValueStorage("state", "legacy", storage)
        ForecastChartViewportStore(written).writeTopAltitudeKm(3f)

        val reloaded = BrowserLocalStorageKeyValueStorage("state", "legacy", storage)
        assertEquals(3f, reloaded.getFloat("forecast_visible_top_altitude_km"))
        assertFalse(reloaded.contains("chart_top_altitude_km"))
        assertEquals("RUSSIAN", reloaded.getString("app_language"))
    }

    @Test
    fun releasedHeightBelowTheSharedRangeIsBroughtIntoIt() {
        val storage = fakeStorage(isFull = false)
        storage.setItem("state", userState(floats = """"chart_top_altitude_km":0.8"""))

        val store = ForecastChartViewportStore(BrowserLocalStorageKeyValueStorage("state", "legacy", storage))

        assertEquals(MIN_TOP_ALTITUDE_KM, store.readTopAltitudeKm())
    }

    // An older web app kept the height as a string under its own key.
    @Test
    fun olderStringHeightIsReadClampedAndMovedToTheSharedKey() {
        val storage = fakeStorage(isFull = false)
        storage.setItem("state", userState(strings = """"chart_top_altitude_km":"6.5""""))
        val store = ForecastChartViewportStore(BrowserLocalStorageKeyValueStorage("state", "legacy", storage))

        assertEquals(6.5f, store.readTopAltitudeKm())

        store.writeTopAltitudeKm(3f)
        val reloaded = BrowserLocalStorageKeyValueStorage("state", "legacy", storage)
        assertEquals(3f, reloaded.getFloat("forecast_visible_top_altitude_km"))
        assertFalse(reloaded.contains("chart_top_altitude_km"))

        val tooHigh = fakeStorage(isFull = false)
        tooHigh.setItem("state", userState(strings = """"chart_top_altitude_km":"30""""))
        val clamped = ForecastChartViewportStore(BrowserLocalStorageKeyValueStorage("state", "legacy", tooHigh))
        assertEquals(MAX_TOP_ALTITUDE_KM, clamped.readTopAltitudeKm())
    }

    @Test
    fun releasedLanguageThatIsNotOfferedIsShownAsSystemAndKept() {
        val storage = fakeStorage(isFull = false)
        storage.setItem("state", userState(strings = """"app_language":"CHINESE""""))
        val keyValueStorage = BrowserLocalStorageKeyValueStorage("state", "legacy", storage)

        val preferences = UserPreferences(keyValueStorage, offeredLanguages = WebLanguages.menuOptions)

        assertEquals(AppLanguage.SYSTEM, preferences.language.value)
        assertEquals("CHINESE", keyValueStorage.getString("app_language"))
    }
}

private const val RELEASED_USER_STATE = """{"schemaVersion":1,"strings":{"unit_preset":"AVIATION",""" +
    """"theme_preference":"DARK","map_layer":"NASA_GIBS","selected_forecast_model":"ecmwf_ifs025",""" +
    """"app_language":"RUSSIAN"},"booleans":{"start_with_favorites":false,"show_launch_sites":false},""" +
    """"floats":{"chart_top_altitude_km":6.5}}"""

private fun userState(strings: String = "", floats: String = ""): String =
    """{"schemaVersion":1,"strings":{$strings},"booleans":{},"floats":{$floats}}"""
