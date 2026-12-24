package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import org.junit.Assert.assertEquals
import org.junit.Test

class ForecastModelRepositoryTest {

    @Test
    fun selectedModel_defaultsToIconSeamless() {
        val prefs = FakeSharedPreferences()
        val repo = InMemoryForecastModelRepository(userPreferences(prefs))
        assertEquals(ForecastModel.ICON_SEAMLESS, repo.selectedModel.value)
    }

    @Test
    fun selectModel_updatesFlow() {
        val prefs = FakeSharedPreferences()
        val repo = InMemoryForecastModelRepository(userPreferences(prefs))
        repo.selectModel(ForecastModel.ICON_D2)
        assertEquals(ForecastModel.ICON_D2, repo.selectedModel.value)
    }

    @Test
    fun selectModel_persistsToPrefs() {
        val prefs = FakeSharedPreferences()
        val repo = InMemoryForecastModelRepository(userPreferences(prefs))
        repo.selectModel(ForecastModel.ECMWF_IFS)
        assertEquals("ecmwf_ifs025", prefs.getString("selected_forecast_model", null))
    }

    @Test
    fun loadFromPrefs_restoresSavedModel() {
        val prefs = FakeSharedPreferences()
        prefs.edit().putString("selected_forecast_model", "icon_d2").apply()
        val repo = InMemoryForecastModelRepository(userPreferences(prefs))
        assertEquals(ForecastModel.ICON_D2, repo.selectedModel.value)
    }

    @Test
    fun loadFromPrefs_unknownApiName_fallsToDefaultModel() {
        val prefs = FakeSharedPreferences()
        prefs.edit().putString("selected_forecast_model", "unknown_model").apply()
        val repo = InMemoryForecastModelRepository(userPreferences(prefs))
        assertEquals(ForecastModel.ICON_SEAMLESS, repo.selectedModel.value)
    }
}
