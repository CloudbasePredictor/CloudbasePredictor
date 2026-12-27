package com.cloudbasepredictor.ui.panes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cloudbasepredictor.model.FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.forecastMapDistanceMeters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a map does while its forecast follows it. */
class RestingMapCallbacks(
    val onLoad: (ForecastMapLocation) -> Unit,
    /** Returns once the app is on the screen: a forecast nobody sees does not load. */
    val awaitShown: suspend () -> Unit = {},
)

/**
 * Lets time pass for a [RestingMapFollower]: loads the forecast by itself at the end of the wait. One for a forecast
 * and the maps that come and go beside it, on the main thread. The [scope] is that of the forecast: nothing waits on
 * after it.
 */
class RestingMapLoader(
    val loads: ForecastMapLoads,
    private val scope: CoroutineScope,
    private val callbacks: RestingMapCallbacks,
) {
    /** The user moved the map less than the minimum distance. Of the map that is there now. */
    var onTooClose: () -> Unit = {}

    /** The same until the next move. Compose sees its changes. */
    var isTooClose by mutableStateOf(false)
        private set

    private val follower = RestingMapFollower(loads.pace)
    private var seenOpenings = loads.openings

    /** The end of the rest and the pause, or of the pause alone while the map moves. */
    private var waiting: Job? = null
    private var shownWait by mutableStateOf<ForecastMapTimer.Waiting?>(null)

    /** The place that loads after a wait that was shown. */
    private var loading by mutableStateOf<ForecastMapLocation?>(null)

    /**
     * The timer on the map: the wait for the next forecast, then its load. Null for a wait of only the second of rest,
     * and for a forecast that did not wait. Compose sees its changes.
     */
    val timer: ForecastMapTimer?
        get() = shownWait ?: ForecastMapTimer.Loading.takeIf { loading?.isLoaded() == false }

    /** See [RestingMapFollower.waitingCenter]. */
    val waitingCenter: ForecastMapLocation? get() = follower.waitingCenter

    /** See [RestingMapFollower.showPlace]; call it for each new place and after each of [ForecastMapLoads.openings]. */
    fun showPlace(place: ForecastMapLocation, center: ForecastMapLocation, isNewMap: Boolean = false): Boolean {
        val isOpened = isPlaceOpened()
        seenOpenings = loads.openings
        isTooClose = false
        if (isOpened) waiting?.cancel()
        val hasToMove = follower.showPlace(place, center, isOpened, isNewMap)
        if (loading?.isNear(place) == false) loading = null
        showWait()
        return hasToMove
    }

    fun placeZoom(zoom: Double): Double = follower.placeZoom(zoom)

    fun onMapMove() {
        waiting?.cancel()
        isTooClose = false
        follower.onMapMove()
        showWait()
        if (shownWait == null) return
        // The pause can end during the move, and the timer with it.
        waiting = scope.launch {
            while (shownWait != null) {
                follower.waitAt(loads.nowMillis())?.let { delay(it.leftMs) }
                showWait()
            }
        }
    }

    fun onMapIdle(center: ForecastMapLocation) {
        waiting?.cancel()
        // At once: a map that goes with this stop has the next one take it over.
        if (follower.onMapIdle(center, loads.nowMillis())) {
            isTooClose = true
            onTooClose()
        }
        waiting = scope.launch {
            if (loads.isSaved(center)) follower.onStopSaved()
            showWait()
            loadAfterWait()
        }
    }

    private suspend fun loadAfterWait() {
        while (true) {
            val wait = follower.waitAt(loads.nowMillis()) ?: return
            if (wait.leftMs > 0) {
                delay(wait.leftMs)
            } else {
                callbacks.awaitShown()
                // The map hears of an opened place a little later: that one ends the wait.
                if (isPlaceOpened()) return
                follower.placeToLoad(loads.nowMillis())?.let { place ->
                    loading = place.takeIf { shownWait != null }
                    showWait()
                    callbacks.onLoad(place)
                }
            }
        }
    }

    private fun isPlaceOpened() = seenOpenings != loads.openings

    private fun showWait() {
        val nowMs = loads.nowMillis()
        val wait = follower.waitAt(nowMs)?.takeIf { it.totalMs > 0 }
        val shown = shownWait
        shownWait = when {
            wait == null -> null
            // The second of rest can outlast the pause: the ring must not fill up again for it.
            shown != null -> shown.copy(endMs = nowMs + wait.leftMs, totalMs = maxOf(shown.totalMs, wait.totalMs))
            wait.leftMs > MAP_REST_MS ->
                ForecastMapTimer.Waiting(nowMs + wait.leftMs, wait.totalMs, wholeSeconds(wait.leftMs))
            else -> null
        }
    }

    private fun ForecastMapLocation.isLoaded() = loads.loadedPlace?.isNear(this) == true
}

/** While no map of [loader] is there: another [place], or the same one opened again, ends the wait all the same. */
@Suppress("FunctionNaming")
@Composable
fun ClosedMapEffect(loader: RestingMapLoader, openings: Int, place: ForecastMapLocation?, isMapShown: Boolean) {
    LaunchedEffect(loader, openings, place, isMapShown) {
        if (!isMapShown && place != null) loader.showPlace(place, center = place)
    }
}

/** A place within this distance shows the same forecast: it takes over the point of a favorite nearby. */
private fun ForecastMapLocation.isNear(other: ForecastMapLocation) =
    forecastMapDistanceMeters(this, other) < FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
