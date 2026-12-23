package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.datasource.DataSourceRepository
import com.cloudbasepredictor.data.datasource.SimulatedForecastDataSource
import com.cloudbasepredictor.data.local.DatabaseErrorManager
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.OpenMeteoRemoteDataSource
import com.cloudbasepredictor.data.time.AppClock
import com.cloudbasepredictor.di.IoDispatcher
import com.cloudbasepredictor.model.DailyForecast
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import timber.log.Timber

interface ForecastRepository {
    fun observeForecast(placeId: String, model: ForecastModel): Flow<ForecastSnapshot?>

    fun isCached(
        placeId: String,
        model: ForecastModel,
        minimumForecastDays: Int = 1,
    ): Boolean

    /** Returns true if the cache already has the full visible forecast horizon. */
    fun isFullyCached(placeId: String, model: ForecastModel): Boolean

    /**
     * Loads the forecast and publishes it to [observeForecast]. When the download fails or is slow
     * and nothing is shown yet, the last saved forecast is published instead; a failure is thrown
     * in any case, see [toForecastLoadError].
     */
    suspend fun loadForecast(
        place: SavedPlace,
        forceRefresh: Boolean = false,
        model: ForecastModel = ForecastModel.BEST_MATCH,
        forecastDays: Int = MAX_FORECAST_DAYS,
    )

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
    private val databaseErrorManager: DatabaseErrorManager,
    private val json: Json,
    private val clock: AppClock,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ForecastRepository {
    private val cachedForecasts = ForecastMemoryCache()
    // Fetches and DB reads may overlap; commits and invalidation must be ordered together.
    private val cacheCommitMutex = Mutex()
    private var cacheGeneration = 0L
    private var cacheDataSource: DataSourcePreference? = null

    override fun observeForecast(placeId: String, model: ForecastModel): Flow<ForecastSnapshot?> =
        cachedForecasts.observe(cacheKey(placeId, model))

    override fun isCached(
        placeId: String,
        model: ForecastModel,
        minimumForecastDays: Int,
    ): Boolean {
        val snapshot = cachedForecasts[cacheKey(placeId, model)] ?: return false
        return snapshot.isCurrent(model, minimumForecastDays, clock.nowMillis())
    }

    override fun isFullyCached(placeId: String, model: ForecastModel): Boolean {
        return isCached(
            placeId = placeId,
            model = model,
            minimumForecastDays = MAX_FORECAST_DAYS,
        )
    }

    override suspend fun loadForecast(
        place: SavedPlace,
        forceRefresh: Boolean,
        model: ForecastModel,
        forecastDays: Int,
    ) = withContext(ioDispatcher) {
        val key = cacheKey(place.id, model)
        val request = cacheCommitMutex.withLock {
            val source = dataSourceRepository.preference.value
            if (source != cacheDataSource) {
                cacheGeneration += 1
                cacheDataSource = source
                cachedForecasts.clear()
            }

            // 1. Check the memory cache in the same generation as this request.
            val existing = cachedForecasts[key]
            if (!forceRefresh && existing != null && existing.isCurrent(model, forecastDays, clock.nowMillis())) {
                cachedForecasts.put(key, existing)
                return@withContext
            }
            CacheRequest(cacheGeneration, source)
        }

        // 2. Check DB cache (only for REAL data source)
        if (!forceRefresh && request.source == DataSourcePreference.REAL) {
            val saved = readSavedForecast(place.id, model)
            if (saved != null && saved.isCurrent(forecastDays, clock.nowMillis())) {
                cacheCommitMutex.withLock {
                    currentCoroutineContext().ensureActive()
                    if (isCurrent(request)) cachedForecasts.put(key, saved.toSnapshot())
                }
                return@withContext
            }
        }

        // 3. Fetch from network, assets, or generate fake data
        val snapshot = fetchWithSavedFallback(showSaved = { showSavedForecast(place.id, model, request) }) {
            fetchSnapshot(place, model, forecastDays, request.source)
        }

        cacheCommitMutex.withLock {
            currentCoroutineContext().ensureActive()
            if (!isCurrent(request)) return@withLock

            // Keep the durable write inside the commit so clear cannot be overtaken by it.
            if (request.source == DataSourcePreference.REAL) {
                saveToDbCache(
                    placeId = place.id,
                    requestedModel = model,
                    resolvedModel = requireNotNull(snapshot.resolvedModel),
                    forecastDays = snapshot.forecastDays,
                    hourlyData = requireNotNull(snapshot.hourlyData),
                    fetchedAtMillis = snapshot.updatedAtUtcMillis,
                )
            }

            currentCoroutineContext().ensureActive()
            if (isCurrent(request)) cachedForecasts.put(key, snapshot)
        }
    }

    /** Publishes the saved forecast unless this place and model already show one. */
    private suspend fun showSavedForecast(placeId: String, model: ForecastModel, request: CacheRequest) {
        val key = cacheKey(placeId, model)
        if (request.source != DataSourcePreference.REAL || cachedForecasts[key] != null) return
        val saved = readSavedForecast(placeId, model)?.takeIf { it.isUsableOffline(clock.nowMillis()) } ?: return
        cacheCommitMutex.withLock {
            currentCoroutineContext().ensureActive()
            if (isCurrent(request) && cachedForecasts[key] == null) cachedForecasts.put(key, saved.toSnapshot())
        }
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
            cacheGeneration += 1
            cachedForecasts.clear()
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
                val fakeDays = generateFakeDays(forecastDays)
                ForecastSnapshot(
                    days = fakeDays,
                    updatedAtUtcMillis = clock.nowMillis(),
                    resolvedModel = model,
                    forecastDays = fakeDays.size,
                )
            }
            DataSourcePreference.SIMULATED -> {
                val hourlyData = simulatedForecastDataSource.loadForecastData(clock.nowMillis())
                val now = clock.nowMillis()
                ForecastSnapshot(
                    days = hourlyData.dailyForecasts,
                    updatedAtUtcMillis = now,
                    hourlyData = hourlyData,
                    resolvedModel = ForecastModel.ICON_SEAMLESS,
                    forecastDays = hourlyData.dailyForecasts.size,
                    modelGeneratedAtMillis = now,
                )
            }
            DataSourcePreference.REAL -> {
                val (resolvedModel, hourlyData) = openMeteoRemoteDataSource.getHourlyForecastWithFallback(
                    latitude = place.latitude,
                    longitude = place.longitude,
                    requestedModel = model,
                    forecastDays = forecastDays,
                )
                if (!hourlyData.hasRequiredForecastWindow(forecastDays)) {
                    throw IncompleteForecastDataException()
                }
                val now = clock.nowMillis()
                val loadedForecastDays = hourlyData.dailyForecasts.size.coerceAtMost(forecastDays)
                ForecastSnapshot(
                    days = hourlyData.dailyForecasts,
                    updatedAtUtcMillis = now,
                    hourlyData = hourlyData,
                    resolvedModel = resolvedModel,
                    forecastDays = loadedForecastDays,
                    modelGeneratedAtMillis = estimateModelRunMillis(now, resolvedModel),
                )
            }
        }
    }

    /** Called while holding [cacheCommitMutex]. */
    private fun isCurrent(request: CacheRequest): Boolean =
        request.generation == cacheGeneration &&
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
    ) {
        if (!databaseErrorManager.isCacheAvailable) return
        val entity = ForecastCacheRecord(
            placeId = placeId,
            requestedModelApiName = requestedModel.apiName,
            resolvedModelApiName = resolvedModel.apiName,
            forecastDays = forecastDays,
            hourlyDataJson = json.encodeToString(HourlyForecastData.serializer(), hourlyData),
            fetchedAtMillis = fetchedAtMillis,
            nextExpectedUpdateMillis = nextExpectedModelUpdateMillis(fetchedAtMillis, resolvedModel),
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

private fun cacheKey(placeId: String, model: ForecastModel): String {
    return "$placeId:${model.apiName}"
}

/** When this forecast expires, see [forecastExpiresAtMillis]. */
internal fun ForecastSnapshot.expiresAtMillis(requestedModel: ForecastModel): Long =
    forecastExpiresAtMillis(hourlyData, updatedAtUtcMillis, resolvedModel ?: requestedModel)

/** When this forecast needs a refresh, seen at [nowMillis]; see [forecastRefreshAtMillis]. */
internal fun ForecastSnapshot.refreshAtMillis(requestedModel: ForecastModel, nowMillis: Long): Long =
    forecastRefreshAtMillis(updatedAtUtcMillis, expiresAtMillis(requestedModel), nowMillis)

private fun ForecastSnapshot.isCurrent(
    requestedModel: ForecastModel,
    minimumForecastDays: Int,
    nowMillis: Long,
): Boolean = forecastDays >= minimumForecastDays && nowMillis < refreshAtMillis(requestedModel, nowMillis)

private fun SavedForecast.toSnapshot() = ForecastSnapshot(
    days = hourlyData.dailyForecasts,
    updatedAtUtcMillis = fetchedAtMillis,
    hourlyData = hourlyData,
    resolvedModel = resolvedModel,
    forecastDays = forecastDays,
    modelGeneratedAtMillis = estimateModelRunMillis(fetchedAtMillis, resolvedModel),
)

private fun generateFakeDays(count: Int): List<DailyForecast> {
    val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val calendar = Calendar.getInstance(Locale.US)
    return List(count) { index ->
        calendar.timeInMillis = System.currentTimeMillis()
        calendar.add(Calendar.DAY_OF_YEAR, index)
        DailyForecast(
            date = dateFormat.format(calendar.time),
            maxTemperatureCelsius = 18.0 + index,
            minTemperatureCelsius = 9.0 + (index * 0.6),
            weatherCode = if (index % 2 == 0) 1 else 3,
        )
    }
}
