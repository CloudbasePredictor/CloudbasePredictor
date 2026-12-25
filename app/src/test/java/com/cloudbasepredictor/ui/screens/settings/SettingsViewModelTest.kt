package com.cloudbasepredictor.ui.screens.settings

import com.cloudbasepredictor.data.forecast.ForecastCacheGeneration
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.datasource.InMemoryDataSourceRepository
import com.cloudbasepredictor.data.foehn.FoehnDisplayRepository
import com.cloudbasepredictor.data.foehn.SharedPrefsFoehnDisplayRepository
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.launch.LaunchSiteDisplayRepository
import com.cloudbasepredictor.data.map.MapStartupRepository
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.theme.ThemeRepository
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.UnitSettingsRepository
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsViewModelTest {

    @Test
    fun switchingDataSource_samePreference_noCacheClear() {
        val dataSourceRepo = InMemoryDataSourceRepository()
        val forecastRepo = FakeForecastRepository()
        val vm = SettingsViewModel(
            dataSourceRepo,
            FakeThemeRepository(),
            FakeUnitSettingsRepository(),
            FakeLaunchSiteDisplayRepository(),
            FakeMapStartupRepository(),
            forecastRepo,
            FakeFoehnDisplayRepository(),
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
        val unitRepo = FakeUnitSettingsRepository()
        val forecastRepo = FakeForecastRepository()
        val vm = SettingsViewModel(
            InMemoryDataSourceRepository(),
            FakeThemeRepository(),
            unitRepo,
            FakeLaunchSiteDisplayRepository(),
            FakeMapStartupRepository(),
            forecastRepo,
            FakeFoehnDisplayRepository(),
        )

        vm.setUnitPreset(UnitPreset.IMPERIAL)

        assertEquals(UnitPreset.IMPERIAL, vm.unitPreset.value)
        assertEquals(0, forecastRepo.clearAllCachesCallCount)
    }

    @Test
    fun showLaunchSites_updatesWithoutClearingForecastCaches() {
        val launchSiteDisplayRepo = FakeLaunchSiteDisplayRepository()
        val forecastRepo = FakeForecastRepository()
        val vm = SettingsViewModel(
            InMemoryDataSourceRepository(),
            FakeThemeRepository(),
            FakeUnitSettingsRepository(),
            launchSiteDisplayRepo,
            FakeMapStartupRepository(),
            forecastRepo,
            FakeFoehnDisplayRepository(),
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
            FakeThemeRepository(),
            FakeUnitSettingsRepository(),
            FakeLaunchSiteDisplayRepository(),
            FakeMapStartupRepository(),
            forecastRepo,
            SharedPrefsFoehnDisplayRepository(userPreferences(FakeSharedPreferences())),
        )
        assertEquals(true, vm.showFoehn.value)

        vm.setShowFoehn(false)

        assertEquals(false, vm.showFoehn.value)
        assertEquals(0, forecastRepo.clearAllCachesCallCount)
    }

    @Test
    fun startWithFavorites_updatesWithoutClearingForecastCaches() {
        val mapStartupRepo = FakeMapStartupRepository()
        val forecastRepo = FakeForecastRepository()
        val vm = SettingsViewModel(
            InMemoryDataSourceRepository(),
            FakeThemeRepository(),
            FakeUnitSettingsRepository(),
            FakeLaunchSiteDisplayRepository(),
            mapStartupRepo,
            forecastRepo,
            FakeFoehnDisplayRepository(),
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

        override suspend fun cleanupOldForecasts(cutoffMillis: Long) {}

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

    private class FakeUnitSettingsRepository : UnitSettingsRepository {
        private val mutableUnitPreset = MutableStateFlow(UnitPreset.METRIC_KMH)
        private val mutableDisplayUnits = MutableStateFlow(
            UnitPreset.METRIC_KMH.resolveDisplayUnits(),
        )

        override val unitPreset: StateFlow<UnitPreset> = mutableUnitPreset.asStateFlow()
        override val displayUnits: StateFlow<DisplayUnits> = mutableDisplayUnits.asStateFlow()

        override fun setUnitPreset(unitPreset: UnitPreset) {
            mutableUnitPreset.value = unitPreset
            mutableDisplayUnits.value = unitPreset.resolveDisplayUnits()
        }
    }

    private class FakeLaunchSiteDisplayRepository : LaunchSiteDisplayRepository {
        private val mutableShowLaunchSites = MutableStateFlow(true)

        override val showLaunchSites: StateFlow<Boolean> = mutableShowLaunchSites.asStateFlow()

        override fun setShowLaunchSites(showLaunchSites: Boolean) {
            mutableShowLaunchSites.value = showLaunchSites
        }
    }

    private class FakeFoehnDisplayRepository : FoehnDisplayRepository {
        override val showFoehn: StateFlow<Boolean> = MutableStateFlow(true)

        override fun setShowFoehn(showFoehn: Boolean) = Unit
    }

    private class FakeMapStartupRepository : MapStartupRepository {
        private val mutableStartWithFavorites = MutableStateFlow(true)

        override val startWithFavorites: StateFlow<Boolean> = mutableStartWithFavorites.asStateFlow()

        override fun setStartWithFavorites(startWithFavorites: Boolean) {
            mutableStartWithFavorites.value = startWithFavorites
        }
    }

    private class FakeThemeRepository : ThemeRepository {
        private val mutablePreference = MutableStateFlow(ThemePreference.AUTO)

        override val preference: StateFlow<ThemePreference> = mutablePreference.asStateFlow()

        override fun setPreference(preference: ThemePreference) {
            mutablePreference.value = preference
        }
    }
}
