package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.storage.SharedPreferencesKeyValueStorage
import com.cloudbasepredictor.testing.FakeSharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Test

class ForecastViewportRepositoryTest {

    @Test
    fun defaultAltitude_isDefault() {
        val prefs = FakeSharedPreferences()
        val repo = SharedPrefsForecastViewportRepository(SharedPreferencesKeyValueStorage(prefs))
        assertEquals(DEFAULT_TOP_ALTITUDE_KM, repo.visibleTopAltitudeKm.value)
    }

    @Test
    fun setVisibleTopAltitudeKm_updatesFlow() {
        val prefs = FakeSharedPreferences()
        val repo = SharedPrefsForecastViewportRepository(SharedPreferencesKeyValueStorage(prefs))
        repo.setVisibleTopAltitudeKm(6.0f)
        assertEquals(6.0f, repo.visibleTopAltitudeKm.value)
    }

    @Test
    fun setVisibleTopAltitudeKm_persistsToPrefs() {
        val prefs = FakeSharedPreferences()
        val repo = SharedPrefsForecastViewportRepository(SharedPreferencesKeyValueStorage(prefs))
        repo.setVisibleTopAltitudeKm(5.5f)
        assertEquals(5.5f, prefs.getFloat("forecast_visible_top_altitude_km", 0f))
    }

    @Test
    fun loadFromPrefs_restoresSavedAltitude() {
        val prefs = FakeSharedPreferences()
        prefs.edit().putFloat("forecast_visible_top_altitude_km", 6.2f).apply()
        val repo = SharedPrefsForecastViewportRepository(SharedPreferencesKeyValueStorage(prefs))
        assertEquals(6.2f, repo.visibleTopAltitudeKm.value)
    }

    @Test
    fun zoomBelowTheDefault_survivesARestart() {
        val prefs = FakeSharedPreferences()
        SharedPrefsForecastViewportRepository(SharedPreferencesKeyValueStorage(prefs)).setVisibleTopAltitudeKm(2.5f)
        val restarted = SharedPrefsForecastViewportRepository(SharedPreferencesKeyValueStorage(prefs))
        assertEquals(2.5f, restarted.visibleTopAltitudeKm.value)
    }

    @Test
    fun zoomOfStuve_survivesARestartAndLeavesTheOtherChartsAlone() {
        val prefs = FakeSharedPreferences()
        val repo = SharedPrefsForecastViewportRepository(SharedPreferencesKeyValueStorage(prefs))
        assertEquals(null, repo.readStuveTopAltitudeKm())
        repo.saveStuveTopAltitudeKm(9.5f)
        val restarted = SharedPrefsForecastViewportRepository(SharedPreferencesKeyValueStorage(prefs))
        assertEquals(9.5f, restarted.readStuveTopAltitudeKm())
        assertEquals(DEFAULT_TOP_ALTITUDE_KM, restarted.visibleTopAltitudeKm.value)
    }

    @Test
    fun setVisibleTopAltitudeKm_clampsAboveMax() {
        val prefs = FakeSharedPreferences()
        val repo = SharedPrefsForecastViewportRepository(SharedPreferencesKeyValueStorage(prefs))
        repo.setVisibleTopAltitudeKm(20f)
        assertEquals(MAX_TOP_ALTITUDE_KM, repo.visibleTopAltitudeKm.value)
    }

    @Test
    fun setVisibleTopAltitudeKm_rejectsNaN() {
        val prefs = FakeSharedPreferences()
        val repo = SharedPrefsForecastViewportRepository(SharedPreferencesKeyValueStorage(prefs))
        repo.setVisibleTopAltitudeKm(Float.NaN)
        assertEquals(DEFAULT_TOP_ALTITUDE_KM, repo.visibleTopAltitudeKm.value)
    }
}
