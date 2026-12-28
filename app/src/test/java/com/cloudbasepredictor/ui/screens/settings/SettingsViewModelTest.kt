package com.cloudbasepredictor.ui.screens.settings

import androidx.lifecycle.ViewModelStore
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.datasource.InMemoryDataSourceRepository
import com.cloudbasepredictor.data.forecast.ForecastCacheGeneration
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val viewModelStore = ViewModelStore()
    private val dataSources = InMemoryDataSourceRepository()
    private val forecasts = ClearedForecasts()

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun anotherDataSource_clearsTheForecastsOfTheOldOne() = runTest {
        val viewModel = viewModel()

        viewModel.setDataSource(DataSourcePreference.FAKE)
        runCurrent()

        assertEquals(DataSourcePreference.FAKE, viewModel.dataSourcePreference.value)
        // Once, and with the new source in place, so that nothing is loaded from the old one again.
        assertEquals(listOf(DataSourcePreference.FAKE), forecasts.sourceAtEachClear)
    }

    @Test
    fun theSameDataSource_keepsTheForecasts() = runTest {
        val viewModel = viewModel()

        viewModel.setDataSource(DataSourcePreference.REAL)

        assertForecastsKept()
    }

    @Test
    fun units_changeAndKeepTheForecasts() = runTest {
        val viewModel = viewModel()

        viewModel.setUnitPreset(UnitPreset.IMPERIAL)

        assertEquals(UnitPreset.IMPERIAL, viewModel.unitPreset.value)
        assertForecastsKept()
    }

    @Test
    fun launchSites_areHiddenAndKeepTheForecasts() = runTest {
        val viewModel = viewModel()

        viewModel.setShowLaunchSites(false)

        assertEquals(false, viewModel.showLaunchSites.value)
        assertForecastsKept()
    }

    @Test
    fun foehn_isOnByDefaultAndTurningItOffKeepsTheForecasts() = runTest {
        val viewModel = viewModel()
        assertEquals(true, viewModel.showFoehn.value)

        viewModel.setShowFoehn(false)

        assertEquals(false, viewModel.showFoehn.value)
        assertForecastsKept()
    }

    @Test
    fun startWithFavorites_changesAndKeepsTheForecasts() = runTest {
        val viewModel = viewModel()

        viewModel.setStartWithFavorites(false)

        assertEquals(false, viewModel.startWithFavorites.value)
        assertForecastsKept()
    }

    private fun viewModel() = SettingsViewModel(dataSources, userPreferences(FakeSharedPreferences()), forecasts)
        .also { viewModelStore.put("settings", it) }

    private fun TestScope.assertForecastsKept() {
        runCurrent()
        assertEquals(emptyList<DataSourcePreference>(), forecasts.sourceAtEachClear)
    }

    private inner class ClearedForecasts : ForecastRepository {
        val sourceAtEachClear = mutableListOf<DataSourcePreference>()

        override suspend fun loadForecast(
            place: SavedPlace,
            forceRefresh: Boolean,
            model: ForecastModel,
            forecastDays: Int,
        ): ForecastSnapshot = throw UnsupportedOperationException()

        override val cacheGeneration: Flow<ForecastCacheGeneration> =
            flowOf(ForecastCacheGeneration(DataSourcePreference.REAL, 0))

        override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null

        override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null

        override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot): Flow<ForecastSnapshot> =
            flowOf(snapshot)

        override suspend fun clearAllCaches() {
            sourceAtEachClear += dataSources.preference.value
        }
    }
}
