package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.model.DEFAULT_FORECAST_DAYS
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.flow.Flow

interface ForecastRepository {
    /**
     * Loads the forecast from memory, the saved forecasts or the network and returns it; a download is
     * kept in memory and saved. A failure is thrown, see [toForecastLoadError]; [savedForecast] can stand
     * in then. A download that the data source or a cleared cache made obsolete throws
     * [SupersededForecastException].
     */
    suspend fun loadForecast(
        place: SavedPlace,
        forceRefresh: Boolean = false,
        model: ForecastModel = ForecastModel.BEST_MATCH,
        forecastDays: Int = DEFAULT_FORECAST_DAYS,
    ): ForecastSnapshot

    /** Changes when the data source changes or the caches are cleared; a forecast shown before is obsolete then. */
    val cacheGeneration: Flow<ForecastCacheGeneration>

    /** The forecast of [place] and [model] still in memory for the current data source, current or not. */
    fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot?

    /**
     * The saved forecast that can stand in for a failed or slow download, or null. Never throws but for
     * cancellation: a database failure is reported and gives null.
     */
    suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot?

    /** [snapshot] with the terrain heights around [place], again when they arrive. */
    fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot): Flow<ForecastSnapshot>

    /** Asks at once for the terrain heights around [place], unless they are there; does not wait for them. */
    suspend fun askForTerrain(place: SavedPlace) = Unit

    /** Clear all forecast caches (in-memory and DB). */
    suspend fun clearAllCaches()
}

/** What makes a shown forecast obsolete: the data source and the number of times the caches were cleared. */
data class ForecastCacheGeneration(val source: DataSourcePreference, val clears: Long)

/** The download finished after the data source changed or the caches were cleared; nothing of it is kept. */
class SupersededForecastException : IllegalStateException("The forecast request was superseded.")

/** When this forecast expires, see [forecastExpiresAtMillis]. */
fun ForecastSnapshot.expiresAtMillis(requestedModel: ForecastModel): Long =
    forecastExpiresAtMillis(hourlyData, updatedAtUtcMillis, resolvedModel ?: requestedModel, modelRun)

/** When this forecast needs a refresh, seen at [nowMillis]; see [forecastRefreshAtMillis]. */
fun ForecastSnapshot.refreshAtMillis(requestedModel: ForecastModel, nowMillis: Long): Long =
    forecastRefreshAtMillis(updatedAtUtcMillis, expiresAtMillis(requestedModel), nowMillis)

/** True when the day [dayIndex] days after today is outdated at [nowMillis]; see [isForecastOutdated]. */
fun ForecastSnapshot.isOutdatedFor(requestedModel: ForecastModel, dayIndex: Int, nowMillis: Long): Boolean =
    isForecastOutdated(nowMillis, updatedAtUtcMillis, expiresAtMillis(requestedModel), modelRun, dayIndex)

/** True when this forecast serves a request for [minimumForecastDays] of [requestedModel] at [nowMillis]. */
fun ForecastSnapshot.isCurrent(
    requestedModel: ForecastModel,
    minimumForecastDays: Int,
    nowMillis: Long,
): Boolean = coversForecastDays(forecastDays, resolvedModel, minimumForecastDays) &&
    nowMillis < refreshAtMillis(requestedModel, nowMillis)
