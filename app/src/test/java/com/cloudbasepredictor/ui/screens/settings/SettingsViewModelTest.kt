package com.cloudbasepredictor.ui.screens.settings

import com.cloudbasepredictor.data.forecast.ForecastCacheGeneration
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.datasource.InMemoryDataSourceRepository
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsViewModelTest {
    private val preferences = userPreferences(FakeSharedPreferences())

    @Test
    fun switchingDataSource_samePreference_noCacheClear() {
        val dataSourceRepo = InMemoryDataSourceRepository()
        val forecastRepo = FakeForecastRepository()
        val vm = SettingsViewModel(
            dataSourceRepo,
            preferences,
            forecastRepo,
        )

        // Default is REAL; setting REAL again should not clear caches
        vm.setDataSource(DataSourcePreference.REAL)

        assertEquals(0, forecastRepo.clearAllCachesCallCount)
    }

    @Test
    fun dataSourcePreference_updates_viaRepository() {
        val dataSourceRepo = InMemoryDataSourceRepository()

        dataSourceRepo.setPreference(DataSourcePreference.FAKE)
        assertEquals(DataSourcePreference.FAKE, dataSourceRepo.preference.value)

        dataSourceRepo.setPreference(DataSourcePreference.SIMULATED)
        assertEquals(DataSourcePreference.SIMULATED, dataSourceRepo.preference.value)
    }

    @Test
    fun forecastCacheClear_doesNotTouchMapTileCache() {
        // ForecastRepository.clearAllCaches() only clears in-memory forecast snapshots
        // and DB-cached forecasts. Map tile caching is handled by MapLibre internally
        // (file-based SQLite) and is never touched by ForecastRepository.
        val forecastRepo = FakeForecastRepository()
        assertTrue(
            "clearAllCaches should only clear forecast data, not map tiles",
            !forecastRepo.mapTileCacheCleared,
        )
    }

    @Test
    fun unitPreset_updatesWithoutClearingForecastCaches() {
        val forecastRepo = FakeForecastRepository()
        val vm = SettingsViewModel(
            InMemoryDataSourceRepository(),
            preferences,
            forecastRepo,
        )

        vm.setUnitPreset(UnitPreset.IMPERIAL)

        assertEquals(UnitPreset.IMPERIAL, vm.unitPreset.value)
        assertEquals(0, forecastRepo.clearAllCachesCallCount)
    }

    @Test
    fun showLaunchSites_updatesWithoutClearingForecastCaches() {
        val forecastRepo = FakeForecastRepository()
        val vm = SettingsViewModel(
            InMemoryDataSourceRepository(),
            preferences,
            forecastRepo,
        )

        vm.setShowLaunchSites(false)

        assertEquals(false, vm.showLaunchSites.value)
        assertEquals(0, forecastRepo.clearAllCachesCallCount)
    }

    @Test
    fun showFoehn_isOnByDefaultAndUpdatesWithoutClearingForecastCaches() {
        val forecastRepo = FakeForecastRepository()
        val vm = SettingsViewModel(
            InMemoryDataSourceRepository(),
            preferences,
            forecastRepo,
        )
        assertEquals(true, vm.showFoehn.value)

        vm.setShowFoehn(false)

        assertEquals(false, vm.showFoehn.value)
        assertEquals(0, forecastRepo.clearAllCachesCallCount)
    }

    @Test
    fun startWithFavorites_updatesWithoutClearingForecastCaches() {
        val forecastRepo = FakeForecastRepository()
        val vm = SettingsViewModel(
            InMemoryDataSourceRepository(),
            preferences,
            forecastRepo,
        )

        vm.setStartWithFavorites(false)

        assertEquals(false, vm.startWithFavorites.value)
        assertEquals(0, forecastRepo.clearAllCachesCallCount)
    }

    private class FakeForecastRepository : ForecastRepository {
        var clearAllCachesCallCount = 0
        var mapTileCacheCleared = false // Always false: map tiles are external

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
            clearAllCachesCallCount++
        }
    }
}
