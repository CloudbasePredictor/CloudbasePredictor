package com.cloudbasepredictor.data.places

import android.content.Context
import android.net.ConnectivityManager
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.datasource.DataSourceRepository
import com.cloudbasepredictor.data.forecast.ForecastCacheStore
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.local.DatabaseErrorManager
import com.cloudbasepredictor.data.local.DatabaseGuardedForecastCacheStore
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json

/** The forecasts of the list of places in the app, see [AppPlacesOverviewSource]; on data saver none loads unasked. */
@SingleIn(AppScope::class)
class AndroidPlacesOverviewSource @Inject constructor(
    forecastRepository: ForecastRepository,
    dataSourceRepository: DataSourceRepository,
    forecastCacheStore: ForecastCacheStore,
    databaseErrorManager: DatabaseErrorManager,
    terrainHeightsRepository: TerrainHeightsRepository,
    json: Json,
    context: Context,
) : PlacesOverviewSource by AppPlacesOverviewSource(
    forecastRepository = forecastRepository,
    isReal = { dataSourceRepository.preference.value == DataSourcePreference.REAL },
    cacheStore = DatabaseGuardedForecastCacheStore(forecastCacheStore, databaseErrorManager),
    terrainHeightsRepository = terrainHeightsRepository,
    json = json,
    allowsBackgroundData = { context.allowsBackgroundData() },
)

/** Not on data saver: Android asks apps to keep background data then, and the near places load unasked. */
private fun Context.allowsBackgroundData(): Boolean {
    val connectivity = getSystemService(ConnectivityManager::class.java) ?: return true
    return connectivity.restrictBackgroundStatus != ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
}
