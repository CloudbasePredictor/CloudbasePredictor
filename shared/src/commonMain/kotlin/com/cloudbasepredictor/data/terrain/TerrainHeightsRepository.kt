package com.cloudbasepredictor.data.terrain

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.storage.KeyValueStorage
import com.cloudbasepredictor.domain.forecast.ThermalTerrain
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.runningReduce
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlin.time.TimeSource

/** What is known of the terrain around a place. */
data class PlaceTerrain(
    /** Null while the heights are not there. */
    val heightsM: List<Double>?,
    /** True from a failed download until the heights are there; false on the first request and without a file. */
    val isMissing: Boolean = false,
)

/** This forecast calculated with [terrain]. */
fun HourlyForecastData.withTerrain(terrain: PlaceTerrain): HourlyForecastData =
    copy(terrainHeightsM = terrain.heightsM, isTerrainMissing = terrain.isMissing)

/**
 * The terrain heights around places. They never change, so they are kept apart from the forecasts of a place, which
 * expire. On flat land they are [FLAT_TERRAIN_HEIGHTS], and outside the terrain grid null; neither takes a request.
 *
 * A place is known by its coordinates rounded to four decimals (about 10 m), like the forecasts of a place.
 *
 * After a failure the shown place asks again, each time later, see [observe]; the wait is that of the cell.
 */
class TerrainHeightsRepository(
    private val storage: KeyValueStorage,
    /** Loads the heights around a latitude and longitude in a cell with a file; null when that failed. */
    private val fetch: suspend (latitude: Double, longitude: Double) -> List<Double>?,
    private val favoritePlaces: suspend () -> List<SavedPlace>,
    /** Outlives the screens: an answer on its way is kept although the user moved on. */
    private val scope: CoroutineScope,
    nowMillis: () -> Long,
    timeSource: TimeSource = TimeSource.Monotonic,
) {
    private val known by lazy { MutableStateFlow(readStorage()) }

    private val failures = TerrainFailures(nowMillis, timeSource)

    /** The requests on their way, by place. */
    private val requests = mutableMapOf<String, Job>()
    private val mutex = Mutex()

    /** The heights that are there without a request. */
    fun saved(latitude: Double, longitude: Double): List<Double>? = known.value.heightsAt(latitude, longitude)

    /** What is known around a place without a request. */
    fun current(latitude: Double, longitude: Double): PlaceTerrain =
        terrainAt(latitude, longitude, known.value, failures.cells.value.keys)

    /**
     * Asks for the heights around a place whose forecast is being downloaded or refreshed by the user, unless they are
     * there or on their way; after a failure at once. Does not wait for the answer.
     */
    suspend fun askWithForecast(latitude: Double, longitude: Double) {
        request(latitude, longitude, evenBeforeRetry = true)
    }

    /**
     * The terrain around the place of a shown forecast. While this is collected and the heights are not there, it
     * asks for them, after each failure later: collect it only while the forecast is seen.
     */
    fun observe(latitude: Double, longitude: Double): Flow<PlaceTerrain> = channelFlow {
        send(current(latitude, longitude))
        launch { askWhileUnknown(latitude, longitude) }
        combine(known, failures.cells) { heights, failed -> terrainAt(latitude, longitude, heights, failed.keys) }
            // The file is there once another place of the cell got it; this place has its heights a moment later.
            .runningReduce { last, now -> if (last.isMissing && now.heightsM == null) last else now }
            .collect { send(it) }
    }.distinctUntilChanged()

    private suspend fun askWhileUnknown(latitude: Double, longitude: Double) {
        val cell = cellWithFile(latitude, longitude) ?: return
        // The heights and another failure start this again.
        combine(known, failures.cells) { heights, failed ->
            (heights.heightsAt(latitude, longitude) == null) to failed[cell]
        }.distinctUntilChanged().collectLatest { (isUnknown, failure) ->
            if (!isUnknown) return@collectLatest
            while (scope.isActive) {
                while (failure != null && failure.wait.remainingMillis > 0) {
                    // In steps: a delay stands still while the device sleeps.
                    delay(failure.wait.remainingMillis.coerceAtMost(WAIT_STEP_MILLIS))
                }
                // It may be one that the user made during the wait, whose failure does not count.
                request(latitude, longitude)?.join() ?: return@collectLatest
            }
        }
    }

    /**
     * The heights of a place whose forecast is not on the screen, such as one the list of places loads: asked for
     * unless a failure was just before, waited for at most [timeoutMillis]; null when they did not come.
     */
    suspend fun awaitHeights(
        latitude: Double,
        longitude: Double,
        timeoutMillis: Long = AWAIT_MILLIS,
    ): List<Double>? = saved(latitude, longitude) ?: run {
        withTimeoutOrNull(timeoutMillis) { request(latitude, longitude)?.join() }
        saved(latitude, longitude)
    }

    /** The request of the place on its way; null when there is nothing to ask for now. */
    private suspend fun request(
        latitude: Double,
        longitude: Double,
        evenBeforeRetry: Boolean = false,
    ): Job? = mutex.withLock {
        val cell = cellWithFile(latitude, longitude)
        if (cell == null || saved(latitude, longitude) != null) return null
        val key = placeKey(latitude, longitude)
        requests[key]?.takeIf { it.isActive }?.let { return it }
        if (!evenBeforeRetry && failures.waitMillis(cell) > 0) return null
        scope.launch {
            var isSaved = false
            try {
                fetch(latitude, longitude)?.let { heights ->
                    save(key, heights)
                    isSaved = true
                }
            } finally {
                // Also after an error, which goes on to the scope; only the end of the scope is no failure.
                if (isSaved) failures.remove(cell) else if (isActive) failures.add(cell)
            }
        }.also { requests[key] = it }
    }

    private suspend fun save(key: String, heights: List<Double>) = mutex.withLock {
        // Read again: another browser tab may have saved places since.
        val places = readStorage() - key + (key to heights)
        val excess = places.size - MAX_PLACES
        val kept = if (excess > 0) places - oldestPlaces(places.keys - key, excess) else places
        storage.putString(STORAGE_KEY, Json.encodeToString(HEIGHTS_BY_PLACE, kept))
        known.value = kept
        requests.remove(key)
    }

    /** The [count] places saved first; favorites are among them only when nothing else is left. */
    private suspend fun oldestPlaces(keys: Set<String>, count: Int): Set<String> {
        val favorites = favoritePlaces().map { placeKey(it.latitude, it.longitude) }.toSet()
        return keys.sortedBy { it in favorites }.take(count).toSet()
    }

    private fun readStorage(): Map<String, List<Double>> = try {
        storage.getString(STORAGE_KEY)?.let { Json.decodeFromString(HEIGHTS_BY_PLACE, it) }.orEmpty()
            .filterValues { it.size == ThermalTerrain.HEIGHT_COUNT }
    } catch (_: IllegalArgumentException) {
        // Unreadable heights are asked for again, like incomplete ones.
        emptyMap()
    }

    companion object {
        /** For a slow answer; the forecast itself is there already. */
        const val AWAIT_MILLIS = 5_000L

        /** About 40 kB of text. */
        const val MAX_PLACES = 200
        private const val WAIT_STEP_MILLIS = 60_000L
        private const val STORAGE_KEY = "terrain_heights"
        private val HEIGHTS_BY_PLACE = MapSerializer(String.serializer(), ListSerializer(Double.serializer()))
    }
}

private fun placeKey(latitude: Double, longitude: Double) = SavedPlace.fromCoordinates(latitude, longitude).id

private fun Map<String, List<Double>>.heightsAt(latitude: Double, longitude: Double): List<Double>? =
    this[placeKey(latitude, longitude)]
        ?: FLAT_TERRAIN_HEIGHTS.takeIf { terrainCoverage(latitude, longitude) == TerrainCoverage.FLAT }

private fun cellWithFile(latitude: Double, longitude: Double): TerrainCell? =
    TerrainCell.at(latitude, longitude)?.takeIf { it.coverage == TerrainCoverage.FILE }

private fun terrainAt(
    latitude: Double,
    longitude: Double,
    known: Map<String, List<Double>>,
    failed: Set<TerrainCell>,
): PlaceTerrain {
    val heights = known.heightsAt(latitude, longitude)
    return PlaceTerrain(heights, isMissing = heights == null && cellWithFile(latitude, longitude) in failed)
}
