package com.cloudbasepredictor.data.terrain

import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.data.storage.KeyValueStorage
import com.cloudbasepredictor.domain.forecast.ThermalTerrain
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * The terrain heights around places. They never change, so each place is asked for once and kept apart from its
 * forecasts, which expire. The service counts the points of one place like more than a whole forecast.
 *
 * A place is known by its coordinates rounded to four decimals (about 10 m), like the forecasts of a place.
 */
class TerrainHeightsRepository(
    private val storage: KeyValueStorage,
    /** Asks the service for the heights at a latitude and longitude; null when it does not give them. */
    private val fetch: suspend (latitude: Double, longitude: Double) -> List<Double>?,
    private val favoritePlaces: suspend () -> List<SavedPlace>,
    /** Outlives the screens: an answer on its way is kept although the user moved on. */
    private val scope: CoroutineScope,
) {
    private val known by lazy { MutableStateFlow(readStorage()) }
    private val requests = mutableMapOf<String, TerrainRequest>()
    /** The answers 429 of the last request of a place, by its key; the list of places stops on one. */
    private val rateLimited = MutableStateFlow<Map<String, RemoteApiException>>(emptyMap())
    private val mutex = Mutex()

    /** The heights that are there already; null means that [observe] has to ask for them. */
    fun saved(latitude: Double, longitude: Double): List<Double>? = known.value[placeKey(latitude, longitude)]

    /**
     * The heights around the place of a shown forecast: null first when they are not known yet. They are asked for
     * once the place has stayed on the screen for [SETTLE_MILLIS], so that moving the map past places costs nothing.
     * After a failure only a forecast fetched later than [forecastFetchedAtMillis] asks again.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(latitude: Double, longitude: Double, forecastFetchedAtMillis: Long): Flow<List<Double>?> {
        val key = placeKey(latitude, longitude)
        return known.map { it[key] }.distinctUntilChanged().transformLatest { heights ->
            emit(heights)
            if (heights == null) {
                delay(SETTLE_MILLIS)
                request(key, forecastFetchedAtMillis) { fetch(latitude, longitude) }
            }
        }
    }

    /**
     * The heights of a place whose forecast is not on the screen, such as one the list of places loads: asked for
     * like in [observe], waited for at most [timeoutMillis]; null when they did not come. Throws the answer 429 of
     * the service when it gave one, so that the caller waits as well.
     */
    suspend fun awaitHeights(
        latitude: Double,
        longitude: Double,
        forecastFetchedAtMillis: Long,
        timeoutMillis: Long = AWAIT_MILLIS,
    ): List<Double>? = saved(latitude, longitude) ?: run {
        val key = placeKey(latitude, longitude)
        rateLimited.update { it - key }
        val answer = withTimeoutOrNull(timeoutMillis) {
            combine(observe(latitude, longitude, forecastFetchedAtMillis), rateLimited) { heights, failures ->
                heights to failures[key]
            }.first { (heights, failure) -> heights != null || failure != null }
        }
        answer?.second?.let { throw it }
        answer?.first
    }

    private suspend fun request(key: String, fetchedAtMillis: Long, fetchHeights: suspend () -> List<Double>?) =
        mutex.withLock {
            val last = requests[key]
            val isAsked = last != null && (last.job.isActive || last.forecastFetchedAtMillis >= fetchedAtMillis)
            if (key !in known.value && !isAsked) {
                val job = scope.launch {
                    try {
                        fetchHeights()?.let { heights -> save(key, heights) }
                    } catch (exception: RemoteApiException) {
                        rateLimited.update { it + (key to exception) }
                    }
                }
                requests[key] = TerrainRequest(fetchedAtMillis, job)
            }
        }

    private suspend fun save(key: String, heights: List<Double>) = mutex.withLock {
        // Read again: another browser tab may have saved places since.
        val places = readStorage() - key + (key to heights)
        val excess = places.size - MAX_PLACES
        val kept = if (excess > 0) places - oldestPlaces(places.keys - key, excess) else places
        storage.putString(STORAGE_KEY, Json.encodeToString(HEIGHTS_BY_PLACE, kept))
        known.value = kept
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

    private class TerrainRequest(val forecastFetchedAtMillis: Long, val job: Job)

    companion object {
        /** Longer than the pause between two forecasts that follow a moving map. */
        const val SETTLE_MILLIS = 2_000L

        /** [SETTLE_MILLIS] and a slow answer. */
        const val AWAIT_MILLIS = 12_000L

        /** About 40 kB of text. */
        const val MAX_PLACES = 200
        private const val STORAGE_KEY = "terrain_heights"
        private val HEIGHTS_BY_PLACE = MapSerializer(String.serializer(), ListSerializer(Double.serializer()))

        private fun placeKey(latitude: Double, longitude: Double) = SavedPlace.fromCoordinates(latitude, longitude).id
    }
}
