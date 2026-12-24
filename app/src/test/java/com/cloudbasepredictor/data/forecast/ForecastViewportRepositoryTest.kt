package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.ui.screens.forecast.DEFAULT_TOP_ALTITUDE_KM
import com.cloudbasepredictor.ui.screens.forecast.MAX_TOP_ALTITUDE_KM
import org.junit.Assert.assertEquals
import org.junit.Test

class ForecastViewportRepositoryTest {

    @Test
    fun defaultAltitude_isDefault() {
        val prefs = FakeSharedPreferences()
        val repo = SharedPrefsForecastViewportRepository(prefs)
        assertEquals(DEFAULT_TOP_ALTITUDE_KM, repo.visibleTopAltitudeKm.value)
    }

    @Test
    fun setVisibleTopAltitudeKm_updatesFlow() {
        val prefs = FakeSharedPreferences()
        val repo = SharedPrefsForecastViewportRepository(prefs)
        repo.setVisibleTopAltitudeKm(6.0f)
        assertEquals(6.0f, repo.visibleTopAltitudeKm.value)
    }

    @Test
    fun setVisibleTopAltitudeKm_persistsToPrefs() {
        val prefs = FakeSharedPreferences()
        val repo = SharedPrefsForecastViewportRepository(prefs)
        repo.setVisibleTopAltitudeKm(5.5f)
        assertEquals(5.5f, prefs.getFloat("forecast_visible_top_altitude_km", 0f))
    }

    @Test
    fun loadFromPrefs_restoresSavedAltitude() {
        val prefs = FakeSharedPreferences()
        prefs.edit().putFloat("forecast_visible_top_altitude_km", 6.2f).apply()
        val repo = SharedPrefsForecastViewportRepository(prefs)
        assertEquals(6.2f, repo.visibleTopAltitudeKm.value)
    }

    @Test
    fun zoomBelowTheDefault_survivesARestart() {
        val prefs = FakeSharedPreferences()
        SharedPrefsForecastViewportRepository(prefs).setVisibleTopAltitudeKm(2.5f)
        assertEquals(2.5f, SharedPrefsForecastViewportRepository(prefs).visibleTopAltitudeKm.value)
    }

    @Test
    fun setVisibleTopAltitudeKm_clampsAboveMax() {
        val prefs = FakeSharedPreferences()
        val repo = SharedPrefsForecastViewportRepository(prefs)
        repo.setVisibleTopAltitudeKm(20f)
        assertEquals(MAX_TOP_ALTITUDE_KM, repo.visibleTopAltitudeKm.value)
    }

    @Test
    fun setVisibleTopAltitudeKm_rejectsNaN() {
        val prefs = FakeSharedPreferences()
        val repo = SharedPrefsForecastViewportRepository(prefs)
        repo.setVisibleTopAltitudeKm(Float.NaN)
        assertEquals(DEFAULT_TOP_ALTITUDE_KM, repo.visibleTopAltitudeKm.value)
    }
}
