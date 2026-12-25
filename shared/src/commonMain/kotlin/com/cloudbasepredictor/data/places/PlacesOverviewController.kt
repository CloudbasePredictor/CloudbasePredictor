package com.cloudbasepredictor.data.places

import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.isFatalRuntimeError
import com.cloudbasepredictor.data.forecast.toForecastLoadError
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Places within this distance of the place on screen are near ones. */
const val NEAR_PLACE_DISTANCE_METERS = 200_000.0

/**
 * At most so many places load by themselves in one model update, over all places that are shown in that time;
 * each of them at most once.
 */
const val MAX_PLACES_LOADED_BY_THEMSELVES = 6

/** How long the near places wait after the service answered 429 without naming a wait. */
const val RATE_LIMIT_PAUSE_MILLIS = 15L * 60L * 1000L

/** Where the forecasts of the list of places come from. */
interface PlacesOverviewSource {
    /** The saved forecasts of [places] that have one; never downloads. */
    suspend fun saved(places: List<SavedPlace>, model: ForecastModel): Map<String, PlaceForecastSummary>

    /** The current forecast of [place]: saved, or downloaded when the saved one is out of date. Throws on failure. */
    suspend fun load(place: SavedPlace, model: ForecastModel): PlaceForecastSummary

    /** False where the near places must not load by themselves, such as on data saver. */
    fun mayLoadByItself(): Boolean = true
}

/** No forecasts at all, for screens without the list of places. */
object NoPlacesOverviewSource : PlacesOverviewSource {
    override suspend fun saved(places: List<SavedPlace>, model: ForecastModel): Map<String, PlaceForecastSummary> =
        emptyMap()

    override suspend fun load(place: SavedPlace, model: ForecastModel): PlaceForecastSummary =
        throw UnsupportedOperationException("No forecasts for the list of places here.")

    override fun mayLoadByItself() = false
}

/** What the list of places knows of one place. */
data class PlaceOverviewEntry(
    val forecast: PlaceForecastSummary? = null,
    /** True until the saved forecast of the place was read: the list does not offer a download yet. */
    val isReading: Boolean = false,
    val isLoading: Boolean = false,
    /** Why the last download failed; cleared by the next one. */
    val error: ForecastLoadError? = null,
)

data class PlacesOverviewState(
    /** By place id. */
    val entries: Map<String, PlaceOverviewEntry> = emptyMap(),
    /** The model of [entries]; null before the first reading. */
    val model: ForecastModel? = null,
) {
    companion object {
        val EMPTY = PlacesOverviewState()
    }
}

/**
 * The forecasts of the list of places, without loading Open-Meteo more than the forecast screen does. Opening the
 * list reads only the saved forecasts. While it is open, [show] loads the near places that are out of date by
 * themselves: of the [MAX_PLACES_LOADED_BY_THEMSELVES] nearest those that are out of date, the nearest first, one
 * after another. A model update is a window of [ForecastModel.updateIntervalMillis]: in one window each place loads
 * by itself at most once and at most [MAX_PLACES_LOADED_BY_THEMSELVES] places do, also when the place on screen
 * changes or a late model run leaves a download out of date at once. None loads where
 * [PlacesOverviewSource.mayLoadByItself] says no, and none after an answer 429 until its wait is over. The others
 * load by a tap, [load].
 *
 * Not thread-safe: call it from one thread, such as the main one.
 */
class PlacesOverviewController(
    private val source: PlacesOverviewSource,
    private val nowMillis: () -> Long,
) {
    private val mutableState = MutableStateFlow(PlacesOverviewState.EMPTY)
    val state: StateFlow<PlacesOverviewState> = mutableState.asStateFlow()

    /** One download at a time, also when a tap comes while the near places load. */
    private val downloads = Mutex()
    private var window: UpdateWindow? = null
    /** The places that loaded by themselves in [window]. */
    private val loadedInWindow = mutableSetOf<String>()
    private var rateLimitedUntilMillis = Long.MIN_VALUE

    /**
     * Reads the saved forecasts of [current] and [favorites], then loads the near places that are out of date.
     * Cancel it when the list closes; a download on its way is left to finish in the source.
     */
    suspend fun show(current: SavedPlace?, favorites: List<SavedPlace>, model: ForecastModel) {
        val places = listOfNotNull(current) + favorites.filterNot { it.id == current?.id }
        // Places not read before show that they are being read, not that they have no forecast.
        mutableState.update { state ->
            val kept = state.entries.takeIf { state.model == model }.orEmpty()
            PlacesOverviewState(
                entries = places.associate { place ->
                    place.id to (kept[place.id] ?: PlaceOverviewEntry(isReading = true))
                },
                model = model,
            )
        }
        val saved = source.saved(places, model)
        mutableState.update { state ->
            if (state.model != model) return@update state
            state.copy(
                entries = state.entries.mapValues { (id, old) ->
                    old.copy(forecast = newest(old.forecast, saved[id]), isReading = false)
                },
            )
        }
        if (current != null) loadNearPlaces(current, favorites, model)
    }

    private suspend fun loadNearPlaces(current: SavedPlace, favorites: List<SavedPlace>, model: ForecastModel) {
        val now = UpdateWindow(model, nowMillis().floorDiv(model.updateIntervalMillis))
        if (now != window) {
            window = now
            loadedInWindow.clear()
        }
        val places = nearPlacesToLoad(current, favorites, model).filter { it.id !in loadedInWindow }
        for (place in places) {
            // An answer 429 sets the wait, which ends the loop.
            val mustWait = nowMillis() < rateLimitedUntilMillis || !source.mayLoadByItself()
            if (mustWait || loadedInWindow.size >= MAX_PLACES_LOADED_BY_THEMSELVES) break
            loadedInWindow += place.id
            try {
                download(place, model)
            } catch (exception: CancellationException) {
                // Closed or shown again before it ended: the place may load the next time.
                loadedInWindow.remove(place.id)
                throw exception
            }
        }
    }

    /** A tap on the place: loads it unless the service asked to wait. */
    suspend fun load(place: SavedPlace, model: ForecastModel) {
        if (nowMillis() < rateLimitedUntilMillis) {
            setEntry(place) { it.copy(error = ForecastLoadError.RateLimited()) }
            return
        }
        download(place, model)
    }

    /** Forgets every forecast, such as after the data source changed or the caches were cleared. */
    fun clear() {
        mutableState.value = PlacesOverviewState.EMPTY
        window = null
        loadedInWindow.clear()
    }

    /** Of the six near places nearest to [current], those with a saved forecast that is out of date, nearest first. */
    private fun nearPlacesToLoad(current: SavedPlace, favorites: List<SavedPlace>, model: ForecastModel) =
        favorites.asSequence()
            .filter { it.id != current.id }
            .map { it to it.distanceMetersTo(current.latitude, current.longitude) }
            .filter { (_, distance) -> distance <= NEAR_PLACE_DISTANCE_METERS }
            .sortedBy { (_, distance) -> distance }
            .map { (place, _) -> place }
            // The same six every time: the others never load by themselves, also when these are fresh.
            .take(MAX_PLACES_LOADED_BY_THEMSELVES)
            .filter { place ->
                val forecast = entry(place)?.forecast
                forecast != null && forecast.isOutdated(nowMillis()) && mutableState.value.model == model
            }
            .toList()

    // Every failure but a fatal one is shown at the place and does not stop the others.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun download(place: SavedPlace, model: ForecastModel): ForecastLoadError? = downloads.withLock {
        setEntry(place) { it.copy(isLoading = true, error = null) }
        try {
            val forecast = source.load(place, model)
            if (mutableState.value.model == model) {
                setEntry(place) { it.copy(forecast = newest(it.forecast, forecast), isLoading = false) }
            }
            null
        } catch (exception: CancellationException) {
            setEntry(place) { it.copy(isLoading = false) }
            throw exception
        } catch (failure: Throwable) {
            if (failure.isFatalRuntimeError()) throw failure
            val error = failure.toForecastLoadError()
            if (error is ForecastLoadError.RateLimited) {
                val wait = error.retryAfterMillis?.takeIf { it > 0 } ?: RATE_LIMIT_PAUSE_MILLIS
                rateLimitedUntilMillis = nowMillis() + wait
            }
            if (mutableState.value.model == model) setEntry(place) { it.copy(isLoading = false, error = error) }
            error
        }
    }

    private fun entry(place: SavedPlace) = mutableState.value.entries[place.id]

    private fun setEntry(place: SavedPlace, change: (PlaceOverviewEntry) -> PlaceOverviewEntry) {
        mutableState.update { state ->
            state.copy(entries = state.entries + (place.id to change(state.entries[place.id] ?: PlaceOverviewEntry())))
        }
    }

    /** One model update of one model: the time between two runs, counted from the epoch. */
    private data class UpdateWindow(val model: ForecastModel, val index: Long)
}

private fun newest(a: PlaceForecastSummary?, b: PlaceForecastSummary?): PlaceForecastSummary? = when {
    a == null -> b
    b == null -> a
    b.fetchedAtMillis >= a.fetchedAtMillis -> b
    else -> a
}
