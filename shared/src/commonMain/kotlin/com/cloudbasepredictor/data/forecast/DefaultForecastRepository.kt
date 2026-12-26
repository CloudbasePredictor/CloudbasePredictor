package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.places.encodeForecastSummary
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.forecastDaysAsked
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * The forecasts of the app and the web: from memory, the saved ones in [store] or a download. A failure of the
 * store never costs a forecast: a read is a miss then and a write is skipped.
 */
@Suppress("LongParameterList", "TooManyFunctions")
class DefaultForecastRepository(
    private val source: StateFlow<DataSourcePreference>,
    /** Downloads the forecast of a latitude, longitude, model and number of days, with the model that answered. */
    private val fetch: suspend (Double, Double, ForecastModel, Int) -> Pair<ForecastModel, HourlyForecastData>,
    /** The forecast of a source other than [DataSourcePreference.REAL]; never saved. */
    private val madeUp: suspend (DataSourcePreference, SavedPlace, ForecastModel, Int) -> ForecastSnapshot,
    private val store: ForecastCacheStore,
    private val modelRuns: ModelRunLookup,
    private val terrain: TerrainHeightsRepository,
    private val json: Json,
    private val nowMillis: () -> Long,
    private val dispatcher: CoroutineDispatcher,
    private val log: (message: String, failure: Throwable?) -> Unit = { _, _ -> },
) : ForecastRepository {
    private val memory = ForecastMemoryCache()

    // Fetches and store reads may overlap; commits and invalidation must be ordered together.
    private val commitMutex = Mutex()
    private var requestGeneration = 0L
    private val clearedCaches = MutableStateFlow(0L)

    override val cacheGeneration: Flow<ForecastCacheGeneration> =
        combine(source, clearedCaches, ::ForecastCacheGeneration).distinctUntilChanged()

    override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot): Flow<ForecastSnapshot> =
        if (source.value != DataSourcePreference.REAL) {
            flowOf(snapshot)
        } else {
            terrain.observe(place.latitude, place.longitude)
                .map { snapshot.copy(hourlyData = snapshot.hourlyData?.copy(terrainHeightsM = it)) }
        }

    override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? =
        memory.get(source.value, cacheKey(place, model))

    override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? =
        withContext(dispatcher) {
            if (source.value != DataSourcePreference.REAL) return@withContext null
            readSaved(place, model)?.takeIf { it.isUsableOffline(nowMillis()) }?.toSnapshot()
        }

    // Every failure is only logged and thrown again.
    @Suppress("TooGenericExceptionCaught")
    override suspend fun loadForecast(
        place: SavedPlace,
        forceRefresh: Boolean,
        model: ForecastModel,
        forecastDays: Int,
    ): ForecastSnapshot = withContext(dispatcher) {
        val target = "model=${model.apiName} days=$forecastDays forceRefresh=$forceRefresh"
        log("Loading forecast: $target", null)
        try {
            load(place, forceRefresh, model, forecastDays)
                .also { log("Forecast load finished: model=${model.apiName} days=${it.forecastDays}", null) }
        } catch (exception: CancellationException) {
            log("Forecast load cancelled: model=${model.apiName}", null)
            throw exception
        } catch (exception: Exception) {
            log("Forecast load failed: $target", exception)
            throw exception
        }
    }

    private suspend fun load(
        place: SavedPlace,
        forceRefresh: Boolean,
        model: ForecastModel,
        forecastDays: Int,
    ): ForecastSnapshot {
        var current: ForecastSnapshot? = null
        val request = commitMutex.withLock {
            val currentSource = source.value
            if (memory.switchTo(currentSource)) requestGeneration += 1
            if (!forceRefresh) {
                // Memory is checked in the same generation as this request.
                val key = cacheKey(place, model)
                current = memory.get(currentSource, key)?.takeIf { it.isCurrent(model, forecastDays, nowMillis()) }
                    ?.also { memory.put(key, it) }
            }
            CacheRequest(requestGeneration, currentSource, place, model, forecastDays)
        }
        return current ?: if (request.source == DataSourcePreference.REAL) {
            (if (forceRefresh) null else currentSaved(request)) ?: download(request)
        } else {
            commit(request, madeUp(request.source, place, model, forecastDays))
        }
    }

    private suspend fun currentSaved(request: CacheRequest): ForecastSnapshot? =
        readSaved(request.place, request.model)
            ?.takeIf { it.isCurrent(request.forecastDays, nowMillis()) }
            ?.let { commit(request, it.toSnapshot()) }

    private suspend fun download(request: CacheRequest): ForecastSnapshot {
        val place = request.place
        val model = request.model
        terrain.askWithForecast(place.latitude, place.longitude)
        val (resolvedModel, downloaded, modelRun) = fetchWithModelRun(
            lookup = modelRuns,
            requestedModel = model,
            latitude = place.latitude,
            longitude = place.longitude,
        ) { fetch(place.latitude, place.longitude, model, request.forecastDays) }
        val daysAsked = forecastDaysAsked(model, resolvedModel, request.forecastDays)
        val hourlyData = downloaded.acceptedForecastWindow(daysAsked) { shownDays(place, model) }
        val fetchedAtMillis = nowMillis()
        val record = ForecastCacheRecord(
            placeId = place.id,
            requestedModelApiName = model.apiName,
            resolvedModelApiName = resolvedModel.apiName,
            forecastDays = daysAsked,
            hourlyDataJson = json.encodeToString(HourlyForecastData.serializer(), hourlyData),
            fetchedAtMillis = fetchedAtMillis,
            nextExpectedUpdateMillis = nextExpectedRunMillis(fetchedAtMillis, resolvedModel, modelRun),
            modelRun = modelRun,
            // Saved with the download, so that the list of places does not decode it again.
            summaryJson = summaryJsonOf(place, hourlyData),
        )
        val snapshot = ForecastSnapshot(
            updatedAtUtcMillis = fetchedAtMillis,
            hourlyData = hourlyData,
            resolvedModel = resolvedModel,
            forecastDays = daysAsked,
            modelRun = modelRun,
        )
        return commit(request, snapshot) { stored("write") { store.upsert(record) } }
    }

    /**
     * Puts [snapshot] in memory unless the request was cancelled or superseded. [save], the durable write, runs
     * inside the commit, so that a clear cannot be overtaken by it.
     */
    private suspend fun commit(
        request: CacheRequest,
        snapshot: ForecastSnapshot,
        save: suspend () -> Unit = {},
    ): ForecastSnapshot = commitMutex.withLock {
        ensureWanted(request)
        save()
        ensureWanted(request)
        memory.put(cacheKey(request.place, request.model), snapshot)
        snapshot
    }

    /** Called while holding [commitMutex]. */
    private suspend fun ensureWanted(request: CacheRequest) {
        currentCoroutineContext().ensureActive()
        if (request.generation != requestGeneration || request.source != source.value) {
            throw SupersededForecastException()
        }
    }

    override suspend fun cleanupOldForecasts(cutoffMillis: Long) {
        withContext(dispatcher) { stored("clean") { store.deleteOlderThan(cutoffMillis) } }
    }

    override suspend fun clearAllCaches() {
        withContext(dispatcher) {
            commitMutex.withLock {
                requestGeneration += 1
                memory.clear()
                clearedCaches.update { it + 1 }
                stored("clear") { store.deleteAll() }
            }
        }
    }

    /** The days from today on of the forecast that a download would replace: in memory, else saved. */
    private suspend fun shownDays(place: SavedPlace, model: ForecastModel): Int {
        val now = nowMillis()
        val shown = peek(place, model)?.hourlyData
            ?: readSaved(place, model)?.takeIf { it.isUsableOffline(now) }?.hourlyData
        return shown?.withoutPastDays(now)?.dailyForecasts?.size ?: 0
    }

    private suspend fun readSaved(place: SavedPlace, model: ForecastModel): SavedForecast? =
        stored("read") { store.read(place.id, model.apiName) }?.toSavedForecast(json)

    /** The summary of the list of places, or null: a failure there must not cost the forecast. */
    private suspend fun summaryJsonOf(place: SavedPlace, hourlyData: HourlyForecastData): String? =
        guarded("Failed to summarize a forecast") {
            encodeForecastSummary(json, hourlyData, terrain.saved(place.latitude, place.longitude))
        }

    private suspend fun <T> stored(action: String, block: suspend () -> T): T? =
        guarded("Failed to $action the saved forecasts", block)

    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T> guarded(message: String, block: suspend () -> T): T? = try {
        block()
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        log(message, exception)
        null
    }

    private class CacheRequest(
        val generation: Long,
        val source: DataSourcePreference,
        val place: SavedPlace,
        val model: ForecastModel,
        val forecastDays: Int,
    )
}

private fun cacheKey(place: SavedPlace, model: ForecastModel): String = "${place.id}:${model.apiName}"

private fun SavedForecast.toSnapshot() = ForecastSnapshot(
    updatedAtUtcMillis = fetchedAtMillis,
    hourlyData = hourlyData,
    resolvedModel = resolvedModel,
    forecastDays = forecastDays,
    modelRun = modelRun,
)
