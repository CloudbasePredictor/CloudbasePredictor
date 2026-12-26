package com.cloudbasepredictor.data.places

import com.cloudbasepredictor.data.forecast.ForecastCacheStore
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.forecastHorizonDays
import kotlinx.serialization.json.Json

/**
 * The forecasts of the list of places. Real forecasts come from the saved ones, which keep their
 * summaries, and download through [ForecastRepository] as the forecast screen does. The simulated and fake ones
 * are never saved: the list shows those in memory and makes them on a tap.
 */
class AppPlacesOverviewSource(
    private val forecastRepository: ForecastRepository,
    /** False for the simulated and fake forecasts. */
    private val isReal: () -> Boolean,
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
            terrainHeightsRepository.saved(latitude, longitude).takeIf { isReal() }
        },
    )

    override suspend fun saved(places: List<SavedPlace>, model: ForecastModel): Map<String, PlaceForecastSummary> =
        if (isReal()) {
            summaries.saved(places, model) { place -> inMemory(place, model) }
        } else {
            places.mapNotNull { place ->
                inMemory(place, model)?.let { place.id to summaries.summarize(place, model, it, keep = false) }
            }.toMap()
        }

    override suspend fun load(place: SavedPlace, model: ForecastModel): PlaceForecastSummary {
        val real = isReal()
        val loaded = forecastRepository.loadForecast(place, model = model, forecastDays = model.forecastHorizonDays)
        val forecast = requireNotNull(loaded.toLoadedForecast()) { "A loaded forecast has its hourly data." }
        // The summary waits a moment for the terrain, to say the same as the chart of the place.
        if (real) terrainHeightsRepository.awaitHeights(place.latitude, place.longitude)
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
