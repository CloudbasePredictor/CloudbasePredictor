package com.cloudbasepredictor.di

import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.datasource.DataSourceRepository
import com.cloudbasepredictor.data.datasource.SimulatedForecastDataSource
import com.cloudbasepredictor.data.datasource.fakeForecastData
import com.cloudbasepredictor.data.forecast.DefaultForecastRepository
import com.cloudbasepredictor.data.forecast.ForecastCacheStore
import com.cloudbasepredictor.data.forecast.ForecastChartViewportStore
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.forecast.ModelRunLookup
import com.cloudbasepredictor.data.forecast.hasCurrentForecast
import com.cloudbasepredictor.data.local.DatabaseErrorManager
import com.cloudbasepredictor.data.local.DatabaseGuardedForecastCacheStore
import com.cloudbasepredictor.data.place.FavoritePlacesBackupStore
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.remote.OpenMeteoRemoteDataSource
import com.cloudbasepredictor.data.storage.KeyValueStorage
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.data.time.AppClock
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import com.cloudbasepredictor.ui.panes.evenClock
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.serialization.json.Json
import timber.log.Timber

@BindingContainer
object ForecastModule {
    /** The shared repository on Android: with the Room table, the made-up sources and Timber. */
    @Provides
    @SingleIn(AppScope::class)
    @Suppress("LongParameterList")
    fun provideForecastRepository(
        openMeteoRemoteDataSource: OpenMeteoRemoteDataSource,
        dataSourceRepository: DataSourceRepository,
        simulatedForecastDataSource: SimulatedForecastDataSource,
        forecastCacheStore: ForecastCacheStore,
        terrainHeightsRepository: TerrainHeightsRepository,
        modelRunLookup: ModelRunLookup,
        databaseErrorManager: DatabaseErrorManager,
        json: Json,
        clock: AppClock,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): ForecastRepository = DefaultForecastRepository(
        source = dataSourceRepository.preference,
        fetch = openMeteoRemoteDataSource::getHourlyForecastWithFallback,
        madeUp = { source, place, model, forecastDays ->
            if (source == DataSourcePreference.FAKE) {
                fakeForecast(place, model, forecastDays, clock)
            } else {
                simulatedForecast(simulatedForecastDataSource, place, clock)
            }
        },
        store = DatabaseGuardedForecastCacheStore(forecastCacheStore, databaseErrorManager),
        modelRuns = modelRunLookup,
        terrain = terrainHeightsRepository,
        json = json,
        nowMillis = clock::nowMillis,
        dispatcher = ioDispatcher,
        log = { message, failure -> if (failure == null) Timber.i(message) else Timber.e(failure, message) },
    )

    @Provides
    @SingleIn(AppScope::class)
    fun provideForecastChartViewportStore(
        storage: KeyValueStorage,
        backupStore: FavoritePlacesBackupStore,
    ): ForecastChartViewportStore = ForecastChartViewportStore(storage, backupStore)

    /** The pace and the clock of all maps that load forecasts. */
    @Provides
    @SingleIn(AppScope::class)
    fun provideForecastMapLoads(
        forecasts: ForecastRepository,
        preferences: UserPreferences,
        clock: AppClock,
    ): ForecastMapLoads = ForecastMapLoads(
        nowMillis = evenClock(clock.timeSource),
        isSaved = { location ->
            val place = SavedPlace.fromCoordinates(location.latitude, location.longitude)
            forecasts.hasCurrentForecast(place, preferences.forecastModel.value, clock.nowMillis())
        },
    )
}

private fun fakeForecast(
    place: SavedPlace,
    model: ForecastModel,
    forecastDays: Int,
    clock: AppClock,
): ForecastSnapshot {
    val now = clock.nowMillis()
    return ForecastSnapshot(
        updatedAtUtcMillis = now,
        hourlyData = fakeForecastData(place, forecastDays, now),
        resolvedModel = model,
        forecastDays = forecastDays,
    )
}

private suspend fun simulatedForecast(
    dataSource: SimulatedForecastDataSource,
    place: SavedPlace,
    clock: AppClock,
): ForecastSnapshot {
    val hourlyData = dataSource.loadForecastData(place, clock.nowMillis())
    return ForecastSnapshot(
        updatedAtUtcMillis = clock.nowMillis(),
        hourlyData = hourlyData,
        resolvedModel = ForecastModel.ICON_SEAMLESS,
        forecastDays = hourlyData.dailyForecasts.size,
    )
}
