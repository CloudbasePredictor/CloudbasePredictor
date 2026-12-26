package com.cloudbasepredictor.web.forecast

import com.cloudbasepredictor.data.forecast.FORECAST_CACHE_RETENTION_MILLIS
import com.cloudbasepredictor.data.forecast.ForecastCacheRecord
import com.cloudbasepredictor.data.forecast.ForecastCacheStore
import com.cloudbasepredictor.data.forecast.ModelRun
import com.cloudbasepredictor.data.forecast.ModelRunLookup
import com.cloudbasepredictor.data.forecast.SavedForecast
import com.cloudbasepredictor.data.forecast.acceptedForecastWindow
import com.cloudbasepredictor.data.forecast.fetchWithModelRun
import com.cloudbasepredictor.data.forecast.forecastExpiresAtMillis
import com.cloudbasepredictor.data.forecast.forecastRefreshAtMillis
import com.cloudbasepredictor.data.forecast.isForecastOutdated
import com.cloudbasepredictor.data.forecast.nextExpectedRunMillis
import com.cloudbasepredictor.data.forecast.toSavedForecast
import com.cloudbasepredictor.data.forecast.withoutPastDays
import com.cloudbasepredictor.data.places.ForecastSummaryStore
import com.cloudbasepredictor.data.places.LoadedForecast
import com.cloudbasepredictor.data.places.PlaceForecastSummary
import com.cloudbasepredictor.data.places.PlacesOverviewSource
import com.cloudbasepredictor.data.places.SavedPlacesOverviewSource
import com.cloudbasepredictor.data.places.encodeForecastSummary
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.forecastDaysAsked
import com.cloudbasepredictor.model.forecastHorizonDays
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

fun interface WebForecastSource {
    suspend fun fetch(
        location: PlaceLocation,
        requestedModel: ForecastModel,
        forecastDays: Int,
    ): Pair<ForecastModel, HourlyForecastData>
}

data class WebForecastResult(
    val hourlyData: HourlyForecastData,
    val resolvedModel: ForecastModel,
    val fetchedAtMillis: Long,
    val fromCache: Boolean,
    /** The next expected model update or midnight at the forecast location. */
    val expiresAtMillis: Long = Long.MAX_VALUE,
    /** The model run of the data, or null when it is not known. */
    val modelRun: ModelRun? = null,
) {
    /** When a refresh is due, seen at [nowMillis]; see [forecastRefreshAtMillis]. */
    fun refreshAtMillis(nowMillis: Long): Long = forecastRefreshAtMillis(fetchedAtMillis, expiresAtMillis, nowMillis)

    /** True when the day [dayIndex] days after today is outdated at [nowMillis]; see [isForecastOutdated]. */
    fun isOutdatedFor(dayIndex: Int, nowMillis: Long): Boolean =
        isForecastOutdated(nowMillis, fetchedAtMillis, expiresAtMillis, modelRun, dayIndex)
}

/**
 * Browser forecast loader with durable-cache-first semantics.
 *
 * The cache implementation owns IndexedDB failure recovery; this class only decides whether a
 * decoded record is complete and still current for the requested model horizon.
 */
class WebForecastRepository(
    private val source: WebForecastSource,
    private val cacheStore: ForecastCacheStore,
    private val json: Json,
    private val nowMillis: () -> Long,
    private val modelRuns: ModelRunLookup = ModelRunLookup.NONE,
    /** The terrain heights known at a place, for the summary that is saved with a download. */
    private val terrainHeights: (latitude: Double, longitude: Double) -> List<Double>? = { _, _ -> null },
    /** Asks for the terrain heights around a place while its forecast downloads; does not wait for them. */
    private val askForTerrain: suspend (latitude: Double, longitude: Double) -> Unit = { _, _ -> },
) {
    fun now(): Long = nowMillis()

    suspend fun load(
        location: PlaceLocation,
        requestedModel: ForecastModel,
        forecastDays: Int,
        forceRefresh: Boolean = false,
    ): WebForecastResult {
        val placeId = location.cachePlaceId()
        if (!forceRefresh) {
            readUsableCache(placeId, requestedModel, forecastDays)?.let { return it }
        }

        askForTerrain(location.latitude, location.longitude)
        val (resolvedModel, downloaded, modelRun) = fetchWithModelRun(
            lookup = modelRuns,
            requestedModel = requestedModel,
            latitude = location.latitude,
            longitude = location.longitude,
        ) { source.fetch(location, requestedModel, forecastDays) }
        val daysAsked = forecastDaysAsked(requestedModel, resolvedModel, forecastDays)
        val hourlyData = downloaded.acceptedForecastWindow(daysAsked) { shownDays(placeId, requestedModel) }
        val fetchedAtMillis = nowMillis()
        cacheStore.upsert(
            ForecastCacheRecord(
                placeId = placeId,
                requestedModelApiName = requestedModel.apiName,
                resolvedModelApiName = resolvedModel.apiName,
                forecastDays = daysAsked,
                hourlyDataJson = json.encodeToString(HourlyForecastData.serializer(), hourlyData),
                fetchedAtMillis = fetchedAtMillis,
                nextExpectedUpdateMillis = nextExpectedRunMillis(fetchedAtMillis, resolvedModel, modelRun),
                modelRun = modelRun,
                summaryJson = summaryJsonOf(location, hourlyData),
            ),
        )
        runCatchingPreservingCancellation {
            cacheStore.deleteOlderThan(fetchedAtMillis - FORECAST_CACHE_RETENTION_MILLIS)
        }
        return WebForecastResult(
            hourlyData = hourlyData,
            resolvedModel = resolvedModel,
            fetchedAtMillis = fetchedAtMillis,
            fromCache = false,
            expiresAtMillis = forecastExpiresAtMillis(hourlyData, fetchedAtMillis, resolvedModel, modelRun),
            modelRun = modelRun,
        )
    }

    /** The last downloaded forecast that can stand in for a failed or slow download, or null. */
    suspend fun savedForecast(location: PlaceLocation, requestedModel: ForecastModel): WebForecastResult? =
        cacheStore.read(location.cachePlaceId(), requestedModel.apiName)
            ?.toSavedForecast(json)
            ?.takeIf { it.isUsableOffline(nowMillis()) }
            ?.toResult()

    /**
     * The forecasts of the list of places: the saved ones with their summaries, and a download as the forecast
     * screen makes it, with the terrain heights of the place. [mayLoadByItself] is false on data saver.
     */
    fun placesOverviewSource(
        terrainHeights: TerrainHeightsRepository,
        mayLoadByItself: () -> Boolean,
    ): PlacesOverviewSource {
        val saved = SavedPlacesOverviewSource(
            summaries = ForecastSummaryStore(cacheStore, json, terrainHeights::saved),
            download = { place, model ->
                val result = load(place.toLocation(), model, model.forecastHorizonDays)
                LoadedForecast(result.hourlyData, result.resolvedModel, result.fetchedAtMillis, result.modelRun)
            },
            awaitTerrain = { place -> terrainHeights.awaitHeights(place.latitude, place.longitude) },
            mayLoad = mayLoadByItself,
        )
        return CachePlaceIdSource(saved)
    }

    /** The summary of the list of places, or null: a failure there must not cost the forecast. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun summaryJsonOf(location: PlaceLocation, hourlyData: HourlyForecastData): String? = try {
        encodeForecastSummary(json, hourlyData, terrainHeights(location.latitude, location.longitude))
    } catch (exception: CancellationException) {
        throw exception
    } catch (_: Exception) {
        null
    }

    /** The days from today on of the saved forecast that a download would replace. */
    private suspend fun shownDays(placeId: String, requestedModel: ForecastModel): Int =
        cacheStore.read(placeId, requestedModel.apiName)
            ?.toSavedForecast(json)
            ?.takeIf { it.isUsableOffline(nowMillis()) }
            ?.hourlyData?.withoutPastDays(nowMillis())?.dailyForecasts?.size
            ?: 0

    private suspend fun readUsableCache(
        placeId: String,
        requestedModel: ForecastModel,
        minimumForecastDays: Int,
    ): WebForecastResult? = cacheStore.read(placeId, requestedModel.apiName)
        ?.toSavedForecast(json)
        ?.takeIf { it.isCurrent(minimumForecastDays, nowMillis()) }
        ?.toResult()
}

private fun SavedForecast.toResult() = WebForecastResult(
    hourlyData = hourlyData,
    resolvedModel = resolvedModel,
    fetchedAtMillis = fetchedAtMillis,
    fromCache = true,
    expiresAtMillis = expiresAtMillis,
    modelRun = modelRun,
)

private fun SavedPlace.toLocation() = PlaceLocation(latitude, longitude, name)

/** The forecasts are saved by their point; a favorite keeps the id it was saved with. */
private class CachePlaceIdSource(private val source: PlacesOverviewSource) : PlacesOverviewSource {
    override suspend fun saved(places: List<SavedPlace>, model: ForecastModel): Map<String, PlaceForecastSummary> {
        val byPoint = places.map { it to it.copy(id = it.toLocation().cachePlaceId()) }
        val saved = source.saved(byPoint.map { it.second }, model)
        return byPoint.mapNotNull { (place, point) -> saved[point.id]?.let { place.id to it } }.toMap()
    }

    override suspend fun load(place: SavedPlace, model: ForecastModel): PlaceForecastSummary =
        source.load(place.copy(id = place.toLocation().cachePlaceId()), model)

    override fun mayLoadByItself(): Boolean = source.mayLoadByItself()

    override val loadBudget get() = source.loadBudget
}

private fun PlaceLocation.cachePlaceId(): String {
    return SavedPlace.fromCoordinates(latitude, longitude).id
}

private suspend inline fun runCatchingPreservingCancellation(block: suspend () -> Unit) {
    try {
        block()
    } catch (exception: CancellationException) {
        throw exception
    } catch (_: Exception) {
        // Cleanup is best effort and must not hide a successful forecast response.
    }
}
