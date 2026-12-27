package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import org.junit.Assert.assertEquals
import org.junit.Test

class ForecastModelSettingTest {

    @Test
    fun selectedModel_defaultsToIconSeamless() {
        val prefs = FakeSharedPreferences()
        val preferences = userPreferences(prefs)
        assertEquals(ForecastModel.ICON_SEAMLESS, preferences.forecastModel.value)
    }

    @Test
    fun selectModel_updatesFlow() {
        val prefs = FakeSharedPreferences()
        val preferences = userPreferences(prefs)
        preferences.selectForecastModel(ForecastModel.ICON_D2)
        assertEquals(ForecastModel.ICON_D2, preferences.forecastModel.value)
    }

    @Test
    fun selectModel_persistsToPrefs() {
        val prefs = FakeSharedPreferences()
        val preferences = userPreferences(prefs)
        preferences.selectForecastModel(ForecastModel.ECMWF_IFS)
        assertEquals("ecmwf_ifs025", prefs.getString("selected_forecast_model", null))
    }

    @Test
    fun loadFromPrefs_restoresSavedModel() {
        val prefs = FakeSharedPreferences()
        prefs.edit().putString("selected_forecast_model", "icon_d2").apply()
        val preferences = userPreferences(prefs)
        assertEquals(ForecastModel.ICON_D2, preferences.forecastModel.value)
    }

    @Test
    fun loadFromPrefs_unknownApiName_fallsToDefaultModel() {
        val prefs = FakeSharedPreferences()
        prefs.edit().putString("selected_forecast_model", "unknown_model").apply()
        val preferences = userPreferences(prefs)
        assertEquals(ForecastModel.ICON_SEAMLESS, preferences.forecastModel.value)
    }
}
