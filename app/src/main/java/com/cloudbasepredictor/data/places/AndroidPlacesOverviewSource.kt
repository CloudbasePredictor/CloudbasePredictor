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
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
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
    dataSourceRepository = dataSourceRepository,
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

/**
 * The forecasts of the list of places in the app. Real forecasts come from the saved ones, which keep their
 * summaries, and download through [ForecastRepository] as the forecast screen does. The simulated and fake ones
 * are never saved: the list shows those in memory and makes them on a tap.
 */
class AppPlacesOverviewSource(
    private val forecastRepository: ForecastRepository,
    private val dataSourceRepository: DataSourceRepository,
    cacheStore: ForecastCacheStore,
    private val terrainHeightsRepository: TerrainHeightsRepository,
    json: Json,
    private val allowsBackgroundData: () -> Boolean,
) : PlacesOverviewSource {
    /** Kept as long as the source: one per page or per process. */
    override val loadBudget = PlacesLoadBudget()

    private val summaries = ForecastSummaryStore(
        store = cacheStore,
        json = json,
        terrainHeights = { latitude, longitude ->
            terrainHeightsRepository.saved(latitude, longitude).takeIf { isReal }
        },
    )
    private val isReal get() = dataSourceRepository.preference.value == DataSourcePreference.REAL

    override suspend fun saved(places: List<SavedPlace>, model: ForecastModel): Map<String, PlaceForecastSummary> =
        if (isReal) {
            summaries.saved(places, model) { place -> inMemory(place, model) }
        } else {
            places.mapNotNull { place ->
                inMemory(place, model)?.let { place.id to summaries.summarize(place, model, it, keep = false) }
            }.toMap()
        }

    override suspend fun load(place: SavedPlace, model: ForecastModel): PlaceForecastSummary {
        val real = isReal
        val forecast = requireNotNull(forecastRepository.loadForecast(place, model = model).toLoadedForecast()) {
            "A loaded forecast has its hourly data."
        }
        // The chart of the place asks for its terrain once; the summary waits for it to draw the same.
        if (real) terrainHeightsRepository.awaitHeights(place.latitude, place.longitude, forecast.fetchedAtMillis)
        return summaries.summarize(place, model, forecast, keep = real)
    }

    override fun mayLoadByItself(): Boolean = allowsBackgroundData()

    private fun inMemory(place: SavedPlace, model: ForecastModel): LoadedForecast? =
        forecastRepository.peek(place, model)?.toLoadedForecast()
}

private fun ForecastSnapshot.toLoadedForecast(): LoadedForecast? {
    val data = hourlyData
    val model = resolvedModel
    return if (data == null || model == null) null else LoadedForecast(data, model, updatedAtUtcMillis, modelRun)
}
