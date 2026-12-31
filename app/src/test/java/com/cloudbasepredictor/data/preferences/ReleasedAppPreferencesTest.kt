package com.cloudbasepredictor.data.preferences

import com.cloudbasepredictor.data.forecast.MAX_TOP_ALTITUDE_KM
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.forecastChartViewportStore
import com.cloudbasepredictor.testing.userPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Settings in `cloudbase_prefs` exactly as the released app wrote them are read by the shared code. */
class ReleasedAppPreferencesTest {
    @Test
    fun everySettingOfTheReleasedAppIsRead() {
        val prefs = FakeSharedPreferences(
            mapOf(
                "unit_preset" to "IMPERIAL",
                "theme_preference" to "DARK",
                "map_layer" to "OPENTOPOMAP",
                "start_with_favorites" to false,
                "selected_forecast_model" to "icon_d2",
                "show_launch_sites" to false,
                "forecast_visible_top_altitude_km" to 7.5f,
                "forecast_stuve_top_altitude_km" to 5f,
            ),
        )

        val preferences = userPreferences(prefs)

        assertEquals(UnitPreset.IMPERIAL, preferences.unitPreset.value)
        assertEquals(ThemePreference.DARK, preferences.themePreference.value)
        assertEquals(MapLayerPreference.OPENTOPOMAP, preferences.mapLayer.value)
        assertFalse(preferences.startWithFavorites.value)
        assertEquals(ForecastModel.ICON_D2, preferences.forecastModel.value)
        assertFalse(preferences.showLaunchSites.value)
        // The released app had no foehn: it starts on.
        assertTrue(preferences.showFoehn.value)
        assertEquals(7.5f, forecastChartViewportStore(prefs).readTopAltitudeKm())
        assertEquals(5f, forecastChartViewportStore(prefs).readStuveTopAltitudeKm())
    }

    @Test
    fun storedHeightAboveTheRangeIsBroughtIntoIt() {
        val prefs = FakeSharedPreferences(mapOf("forecast_visible_top_altitude_km" to 30f))

        assertEquals(MAX_TOP_ALTITUDE_KM, forecastChartViewportStore(prefs).readTopAltitudeKm())
    }

    @Test
    fun writesKeepTheReleasedForms() {
        val prefs = FakeSharedPreferences()
        userPreferences(prefs).apply {
            selectUnitPreset(UnitPreset.AVIATION)
            selectTheme(ThemePreference.LIGHT)
            selectMapLayer(MapLayerPreference.NASA_GIBS)
            setStartWithFavorites(false)
            selectForecastModel(ForecastModel.ECMWF_IFS)
            setShowLaunchSites(false)
        }
        forecastChartViewportStore(prefs).writeTopAltitudeKm(3f)

        assertEquals(
            mapOf(
                "unit_preset" to "AVIATION",
                "theme_preference" to "LIGHT",
                "map_layer" to "NASA_GIBS",
                "start_with_favorites" to false,
                "selected_forecast_model" to "ecmwf_ifs025",
                "show_launch_sites" to false,
                "forecast_visible_top_altitude_km" to 3f,
            ),
            prefs.all,
        )
    }
}
