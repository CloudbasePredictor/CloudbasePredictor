package com.cloudbasepredictor.data.terrain

import com.cloudbasepredictor.data.storage.KeyValueStorage
import com.cloudbasepredictor.domain.forecast.ThermalTerrain
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * The terrain heights around places. They never change, so they are kept apart from the forecasts of a place, which
 * expire. On flat land they are [FLAT_TERRAIN_HEIGHTS], and outside the terrain grid null; neither takes a request.
 *
 * A place is known by its coordinates rounded to four decimals (about 10 m), like the forecasts of a place.
 */
class TerrainHeightsRepository(
    private val storage: KeyValueStorage,
    /** Loads the heights around a latitude and longitude in a cell with a file; null when that failed. */
    private val fetch: suspend (latitude: Double, longitude: Double) -> List<Double>?,
    private val favoritePlaces: suspend () -> List<SavedPlace>,
    /** Outlives the screens: an answer on its way is kept although the user moved on. */
    private val scope: CoroutineScope,
) {
    private val known by lazy { MutableStateFlow(readStorage()) }

    /** The last request of each place that has no heights yet. */
    private val requests = mutableMapOf<String, Job>()
    private val mutex = Mutex()

    /** The heights that are there without a request. */
    fun saved(latitude: Double, longitude: Double): List<Double>? = known.value.heightsAt(latitude, longitude)

    /**
     * Asks for the heights around a place whose forecast is being downloaded, unless they are there or on their way.
     * Only this asks again after a failure. Does not wait for the answer.
     */
    suspend fun askWithForecast(latitude: Double, longitude: Double) {
        request(latitude, longitude, again = true)
    }

    /** The heights around the place of a shown forecast: null first when they are not there yet. */
    fun observe(latitude: Double, longitude: Double): Flow<List<Double>?> =
        known.map { it.heightsAt(latitude, longitude) }.distinctUntilChanged().transform { heights ->
            emit(heights)
            if (heights == null) request(latitude, longitude, again = false)
        }

    /**
     * The heights of a place whose forecast is not on the screen, such as one the list of places loads: asked for
     * like in [observe], waited for at most [timeoutMillis]; null when they did not come.
     */
    suspend fun awaitHeights(
        latitude: Double,
        longitude: Double,
        timeoutMillis: Long = AWAIT_MILLIS,
    ): List<Double>? = saved(latitude, longitude) ?: run {
        withTimeoutOrNull(timeoutMillis) { request(latitude, longitude, again = false)?.join() }
        saved(latitude, longitude)
    }

    /** The request of the place, on its way or ended; null when there is nothing to ask for. */
    private suspend fun request(latitude: Double, longitude: Double, again: Boolean): Job? = mutex.withLock {
        val isMissing = saved(latitude, longitude) == null
        if (!isMissing || terrainCoverage(latitude, longitude) != TerrainCoverage.FILE) return null
        val key = placeKey(latitude, longitude)
        requests[key]?.takeIf { it.isActive || !again }
            ?: scope.launch { fetch(latitude, longitude)?.let { save(key, it) } }.also { requests[key] = it }
    }

    private fun Map<String, List<Double>>.heightsAt(latitude: Double, longitude: Double): List<Double>? =
        this[placeKey(latitude, longitude)]
            ?: FLAT_TERRAIN_HEIGHTS.takeIf { terrainCoverage(latitude, longitude) == TerrainCoverage.FLAT }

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
        private const val STORAGE_KEY = "terrain_heights"
        private val HEIGHTS_BY_PLACE = MapSerializer(String.serializer(), ListSerializer(Double.serializer()))

        private fun placeKey(latitude: Double, longitude: Double) = SavedPlace.fromCoordinates(latitude, longitude).id
    }
}
