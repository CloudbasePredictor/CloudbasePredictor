package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.datasource.DataSourceRepository
import com.cloudbasepredictor.data.datasource.SimulatedForecastDataSource
import com.cloudbasepredictor.data.datasource.fakeForecastData
import com.cloudbasepredictor.data.local.DatabaseErrorManager
import com.cloudbasepredictor.data.places.encodeForecastSummary
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.OpenMeteoRemoteDataSource
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.data.time.AppClock
import com.cloudbasepredictor.di.IoDispatcher
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.DEFAULT_FORECAST_DAYS
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.forecastDaysAsked
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import timber.log.Timber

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

    /** Delete cached forecasts older than [cutoffMillis]. */
    suspend fun cleanupOldForecasts(cutoffMillis: Long)

    /** Clear all forecast caches (in-memory and DB). */
    suspend fun clearAllCaches()
}

@SingleIn(AppScope::class)
class InMemoryForecastRepository @Inject constructor(
    private val openMeteoRemoteDataSource: OpenMeteoRemoteDataSource,
    private val dataSourceRepository: DataSourceRepository,
    private val simulatedForecastDataSource: SimulatedForecastDataSource,
    private val forecastCacheStore: ForecastCacheStore,
    private val terrainHeightsRepository: TerrainHeightsRepository,
    private val modelRunLookup: ModelRunLookup,
    private val databaseErrorManager: DatabaseErrorManager,
    private val json: Json,
    private val clock: AppClock,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ForecastRepository {
    private val cachedForecasts = ForecastMemoryCache()
    // Fetches and DB reads may overlap; commits and invalidation must be ordered together.
    private val cacheCommitMutex = Mutex()
    private var requestGeneration = 0L
    // Written under the commit lock on the IO dispatcher, read by peek on the main thread.
    @Volatile
    private var cacheDataSource: DataSourcePreference? = null
    private val clearedCaches = MutableStateFlow(0L)

    override val cacheGeneration: Flow<ForecastCacheGeneration> =
        combine(dataSourceRepository.preference, clearedCaches, ::ForecastCacheGeneration).distinctUntilChanged()

    override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot): Flow<ForecastSnapshot> =
        if (dataSourceRepository.preference.value != DataSourcePreference.REAL) {
            flowOf(snapshot)
        } else {
            terrainHeightsRepository.observe(place.latitude, place.longitude)
                .map { snapshot.copy(hourlyData = snapshot.hourlyData?.copy(terrainHeightsM = it)) }
        }

    override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? =
        cachedForecasts[cacheKey(place.id, model)]
            ?.takeIf { cacheDataSource == dataSourceRepository.preference.value }

    override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? =
        withContext(ioDispatcher) {
            if (dataSourceRepository.preference.value != DataSourcePreference.REAL) return@withContext null
            readSavedForecast(place.id, model)?.takeIf { it.isUsableOffline(clock.nowMillis()) }?.toSnapshot()
        }

    override suspend fun loadForecast(
        place: SavedPlace,
        forceRefresh: Boolean,
        model: ForecastModel,
        forecastDays: Int,
    ): ForecastSnapshot = withContext(ioDispatcher) {
        val key = cacheKey(place.id, model)
        val request = cacheCommitMutex.withLock {
            val source = dataSourceRepository.preference.value
            if (source != cacheDataSource) {
                requestGeneration += 1
                cacheDataSource = source
                cachedForecasts.clear()
            }

            // 1. Check the memory cache in the same generation as this request.
            val existing = cachedForecasts[key]
            if (!forceRefresh && existing != null && existing.isCurrent(model, forecastDays, clock.nowMillis())) {
                cachedForecasts.put(key, existing)
                return@withContext existing
            }
            CacheRequest(requestGeneration, source)
        }

        // 2. Check DB cache (only for REAL data source)
        if (!forceRefresh && request.source == DataSourcePreference.REAL) {
            val saved = readSavedForecast(place.id, model)
            if (saved != null && saved.isCurrent(forecastDays, clock.nowMillis())) {
                val snapshot = saved.toSnapshot()
                cacheCommitMutex.withLock {
                    currentCoroutineContext().ensureActive()
                    if (!isCurrent(request)) throw SupersededForecastException()
                    cachedForecasts.put(key, snapshot)
                }
                return@withContext snapshot
            }
        }

        // 3. Fetch from network, assets, or generate fake data
        val snapshot = fetchSnapshot(place, model, forecastDays, request.source)
        // Saved with the download, so that the list of places does not decode it again.
        val summaryJson = if (request.source == DataSourcePreference.REAL) {
            summaryJsonOf(json, terrainHeightsRepository, place, snapshot)
        } else {
            null
        }

        cacheCommitMutex.withLock {
            currentCoroutineContext().ensureActive()
            if (!isCurrent(request)) throw SupersededForecastException()

            // Keep the durable write inside the commit so clear cannot be overtaken by it.
            if (request.source == DataSourcePreference.REAL) {
                saveToDbCache(
                    placeId = place.id,
                    requestedModel = model,
                    resolvedModel = requireNotNull(snapshot.resolvedModel),
                    forecastDays = snapshot.forecastDays,
                    hourlyData = requireNotNull(snapshot.hourlyData),
                    fetchedAtMillis = snapshot.updatedAtUtcMillis,
                    modelRun = snapshot.modelRun,
                    summaryJson = summaryJson,
                )
            }

            currentCoroutineContext().ensureActive()
            if (!isCurrent(request)) throw SupersededForecastException()
            cachedForecasts.put(key, snapshot)
        }
        snapshot
    }

    override suspend fun cleanupOldForecasts(cutoffMillis: Long) = withContext(ioDispatcher) {
        if (!databaseErrorManager.isCacheAvailable) return@withContext
        try {
            val deleted = forecastCacheStore.deleteOlderThan(cutoffMillis)
            if (deleted > 0) {
                Timber.d("Cleaned up %d old cached forecasts", deleted)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Failed to clean up old forecasts")
            databaseErrorManager.reportError(e)
        }
    }

    override suspend fun clearAllCaches() = withContext(ioDispatcher) {
        cacheCommitMutex.withLock {
            requestGeneration += 1
            cachedForecasts.clear()
            clearedCaches.update { it + 1 }
            try {
                forecastCacheStore.deleteAll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Failed to clear forecast cache")
                databaseErrorManager.reportError(e)
            }
        }
    }

    private suspend fun fetchSnapshot(
        place: SavedPlace,
        model: ForecastModel,
        forecastDays: Int,
        source: DataSourcePreference,
    ): ForecastSnapshot {
        return when (source) {
            DataSourcePreference.FAKE -> {
                val now = clock.nowMillis()
                val hourlyData = fakeForecastData(place, forecastDays, now)
                ForecastSnapshot(
                    updatedAtUtcMillis = now,
                    hourlyData = hourlyData,
                    resolvedModel = model,
                    forecastDays = forecastDays,
                )
            }
            DataSourcePreference.SIMULATED -> {
                val hourlyData = simulatedForecastDataSource.loadForecastData(place, clock.nowMillis())
                val now = clock.nowMillis()
                ForecastSnapshot(
                    updatedAtUtcMillis = now,
                    hourlyData = hourlyData,
                    resolvedModel = ForecastModel.ICON_SEAMLESS,
                    forecastDays = hourlyData.dailyForecasts.size,
                )
            }
            DataSourcePreference.REAL -> {
                terrainHeightsRepository.askWithForecast(place.latitude, place.longitude)
                val (resolvedModel, downloaded, modelRun) = fetchWithModelRun(
                    lookup = modelRunLookup,
                    requestedModel = model,
                    latitude = place.latitude,
                    longitude = place.longitude,
                ) {
                    openMeteoRemoteDataSource.getHourlyForecastWithFallback(
                        latitude = place.latitude,
                        longitude = place.longitude,
                        requestedModel = model,
                        forecastDays = forecastDays,
                    )
                }
                val daysAsked = forecastDaysAsked(model, resolvedModel, forecastDays)
                val hourlyData = downloaded.acceptedForecastWindow(daysAsked) { shownDays(place.id, model) }
                ForecastSnapshot(
                    updatedAtUtcMillis = clock.nowMillis(),
                    hourlyData = hourlyData,
                    resolvedModel = resolvedModel,
                    forecastDays = daysAsked,
                    modelRun = modelRun,
                )
            }
        }
    }

    /** The days from today on of the forecast that a download would replace: in memory, else saved. */
    private suspend fun shownDays(placeId: String, model: ForecastModel): Int {
        val now = clock.nowMillis()
        val shown = cachedForecasts[cacheKey(placeId, model)]?.hourlyData
            ?: readSavedForecast(placeId, model)?.takeIf { it.isUsableOffline(now) }?.hourlyData
        return shown?.withoutPastDays(now)?.dailyForecasts?.size ?: 0
    }

    /** Called while holding [cacheCommitMutex]. */
    private fun isCurrent(request: CacheRequest): Boolean =
        request.generation == requestGeneration &&
            request.source == dataSourceRepository.preference.value

    private data class CacheRequest(val generation: Long, val source: DataSourcePreference)

    private suspend fun readSavedForecast(placeId: String, model: ForecastModel): SavedForecast? {
        if (!databaseErrorManager.isCacheAvailable) return null
        return try {
            // A row that cannot be decoded is a cache miss, not a database failure.
            forecastCacheStore.read(placeId, model.apiName)?.toSavedForecast(json)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Failed to load from DB cache")
            databaseErrorManager.reportError(e)
            null
        }
    }

    private suspend fun saveToDbCache(
        placeId: String,
        requestedModel: ForecastModel,
        resolvedModel: ForecastModel,
        forecastDays: Int,
        hourlyData: HourlyForecastData,
        fetchedAtMillis: Long,
        modelRun: ModelRun?,
        summaryJson: String?,
    ) {
        if (!databaseErrorManager.isCacheAvailable) return
        val entity = ForecastCacheRecord(
            placeId = placeId,
            requestedModelApiName = requestedModel.apiName,
            resolvedModelApiName = resolvedModel.apiName,
            forecastDays = forecastDays,
            hourlyDataJson = json.encodeToString(HourlyForecastData.serializer(), hourlyData),
            fetchedAtMillis = fetchedAtMillis,
            nextExpectedUpdateMillis = nextExpectedRunMillis(fetchedAtMillis, resolvedModel, modelRun),
            modelRun = modelRun,
            summaryJson = summaryJson,
        )
        try {
            forecastCacheStore.upsert(entity)
            databaseErrorManager.reportSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Failed to save to DB cache")
            databaseErrorManager.reportError(e)
        }
    }
}

/** What makes a shown forecast obsolete: the data source and the number of times the caches were cleared. */
data class ForecastCacheGeneration(val source: DataSourcePreference, val clears: Long)

/** The download finished after the data source changed or the caches were cleared; nothing of it is kept. */
class SupersededForecastException : IllegalStateException("The forecast request was superseded.")

private fun cacheKey(placeId: String, model: ForecastModel): String {
    return "$placeId:${model.apiName}"
}

/** When this forecast expires, see [forecastExpiresAtMillis]. */
internal fun ForecastSnapshot.expiresAtMillis(requestedModel: ForecastModel): Long =
    forecastExpiresAtMillis(hourlyData, updatedAtUtcMillis, resolvedModel ?: requestedModel, modelRun)

/** When this forecast needs a refresh, seen at [nowMillis]; see [forecastRefreshAtMillis]. */
internal fun ForecastSnapshot.refreshAtMillis(requestedModel: ForecastModel, nowMillis: Long): Long =
    forecastRefreshAtMillis(updatedAtUtcMillis, expiresAtMillis(requestedModel), nowMillis)

/** True when the day [dayIndex] days after today is outdated at [nowMillis]; see [isForecastOutdated]. */
internal fun ForecastSnapshot.isOutdatedFor(requestedModel: ForecastModel, dayIndex: Int, nowMillis: Long): Boolean =
    isForecastOutdated(nowMillis, updatedAtUtcMillis, expiresAtMillis(requestedModel), modelRun, dayIndex)

/** True when this forecast serves a request for [minimumForecastDays] of [requestedModel] at [nowMillis]. */
internal fun ForecastSnapshot.isCurrent(
    requestedModel: ForecastModel,
    minimumForecastDays: Int,
    nowMillis: Long,
): Boolean = coversForecastDays(forecastDays, resolvedModel, minimumForecastDays) &&
    nowMillis < refreshAtMillis(requestedModel, nowMillis)

private fun SavedForecast.toSnapshot() = ForecastSnapshot(
    updatedAtUtcMillis = fetchedAtMillis,
    hourlyData = hourlyData,
    resolvedModel = resolvedModel,
    forecastDays = forecastDays,
    modelRun = modelRun,
)

/** The summary of the list of places, or null: a failure there must not cost the forecast. */
@Suppress("TooGenericExceptionCaught")
private suspend fun summaryJsonOf(
    json: Json,
    terrainHeightsRepository: TerrainHeightsRepository,
    place: SavedPlace,
    snapshot: ForecastSnapshot,
): String? {
    val hourlyData = snapshot.hourlyData ?: return null
    return try {
        encodeForecastSummary(json, hourlyData, terrainHeightsRepository.saved(place.latitude, place.longitude))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.e(e, "Failed to summarize a forecast")
        null
    }
}
