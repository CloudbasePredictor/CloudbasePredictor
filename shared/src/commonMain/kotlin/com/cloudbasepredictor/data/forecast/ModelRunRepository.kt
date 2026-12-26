package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.model.ForecastModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Finds the model run a forecast download comes from. */
fun interface ModelRunLookup {
    /** The latest run of the key model of [model] at the place, or null when it cannot be read. */
    suspend fun latestRun(model: ForecastModel, latitude: Double, longitude: Double): ModelRun?

    /**
     * The runs of all models that feed [model] at the place, see [memberModelsFor], as the service names them now
     * and not as kept until the next one is due. Null when one of them is not known or cannot be read.
     */
    suspend fun freshRuns(model: ForecastModel, latitude: Double, longitude: Double): List<ModelRun>? = null

    companion object {
        /** Knows no run; forecasts then age by their download time. */
        val NONE = ModelRunLookup { _, _, _ -> null }
    }
}

/** A downloaded forecast with the model run it comes from. */
data class ForecastDownload(
    val resolvedModel: ForecastModel,
    val hourlyData: HourlyForecastData,
    val modelRun: ModelRun?,
)

/**
 * Runs [fetchForecast] and looks up the run of [requestedModel] meanwhile. A forecast that fell
 * back to another model looks up the run of that model afterwards. Once the forecast is there it
 * waits at most [MODEL_RUN_WAIT_AFTER_FORECAST_MILLIS] for the run, and goes on without one.
 */
suspend fun fetchWithModelRun(
    lookup: ModelRunLookup,
    requestedModel: ForecastModel,
    latitude: Double,
    longitude: Double,
    fetchForecast: suspend () -> Pair<ForecastModel, HourlyForecastData>,
): ForecastDownload = coroutineScope {
    val requestedRun = async { lookup.latestRun(requestedModel, latitude, longitude) }
    val (resolvedModel, hourlyData) = fetchForecast()
    val modelRun = withTimeoutOrNull(MODEL_RUN_WAIT_AFTER_FORECAST_MILLIS) {
        if (resolvedModel == requestedModel) {
            requestedRun.await()
        } else {
            requestedRun.cancel()
            lookup.latestRun(resolvedModel, latitude, longitude)
        }
    }
    requestedRun.cancel()
    ForecastDownload(resolvedModel, hourlyData, modelRun)
}

/**
 * Asks for one metadata file per model and keeps its run for every place: [latestRun] until a newer run is
 * due, [freshRuns] for [FRESH_RUN_MILLIS]. A failed or slow request gives null, so the forecast falls back to its
 * download time. Lookups of different models do not wait for each other.
 */
class ModelRunRepository(
    private val fetch: suspend (KeyModel) -> ModelRun,
    private val nowMillis: () -> Long,
) : ModelRunLookup {
    private val mapMutex = Mutex()
    private val locks = mutableMapOf<KeyModel, Mutex>()
    private val runs = mutableMapOf<KeyModel, CachedRun>()

    override suspend fun latestRun(model: ForecastModel, latitude: Double, longitude: Double): ModelRun? =
        runOf(keyModelFor(model, latitude, longitude)) { it.run.nextRunExpectedAtMillis(it.fetchedAtMillis) }

    override suspend fun freshRuns(model: ForecastModel, latitude: Double, longitude: Double): List<ModelRun>? {
        val members = memberModelsFor(model, latitude, longitude) ?: return null
        val runs = coroutineScope {
            members.map { member -> async { runOf(member) { it.fetchedAtMillis + FRESH_RUN_MILLIS } } }.awaitAll()
        }
        return runs.filterNotNull().takeIf { it.size == members.size }
    }

    /** The kept run of [keyModel] before the time [keptUntilMillis] gives for it, else the one read now. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun runOf(keyModel: KeyModel, keptUntilMillis: (CachedRun) -> Long): ModelRun? {
        val lock = mapMutex.withLock { locks.getOrPut(keyModel) { Mutex() } }
        return try {
            withTimeoutOrNull(MODEL_RUN_TIMEOUT_MILLIS) {
                lock.withLock {
                    val now = nowMillis()
                    val kept = mapMutex.withLock { runs[keyModel] }
                    kept?.takeIf { now in it.fetchedAtMillis..<keptUntilMillis(it) }?.run
                        ?: fetch(keyModel).also { run ->
                            mapMutex.withLock { runs[keyModel] = CachedRun(run, now) }
                        }
                }
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (failure: Throwable) {
            if (failure.isFatalRuntimeError()) throw failure
            null
        }
    }

    private class CachedRun(val run: ModelRun, val fetchedAtMillis: Long)
}

/** So many places loaded in a row read the runs once. */
private const val FRESH_RUN_MILLIS = 60_000L

/** A lookup, waiting for another one of the same model included, takes no longer than this. */
private const val MODEL_RUN_TIMEOUT_MILLIS = 5_000L

/** The forecast, once downloaded, waits no longer than this for its run. */
const val MODEL_RUN_WAIT_AFTER_FORECAST_MILLIS = 2_000L
