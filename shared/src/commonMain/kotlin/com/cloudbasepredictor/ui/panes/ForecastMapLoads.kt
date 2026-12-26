package com.cloudbasepredictor.ui.panes

import com.cloudbasepredictor.model.ForecastMapLocation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

/** What the maps that load forecasts share: one for the whole app. */
class ForecastMapLoads(
    val pace: ForecastMapPace = ForecastMapPace(),
    /** Time that goes on evenly, also when the wall clock is set; the same for all maps that share the [pace]. */
    val nowMillis: () -> Long = sinceStart,
    /** Tells without a request whether the forecast there shows without a download. */
    val isSaved: suspend (ForecastMapLocation) -> Boolean = { false },
)

/** One for the whole app: a [ForecastMapPace] outlives the [ForecastMapLoads] that use it. */
private val sinceStart = evenClock(TimeSource.Monotonic)

/** The milliseconds of [timeSource] since now. */
fun evenClock(timeSource: TimeSource): () -> Long {
    val start = timeSource.markNow()
    return { start.elapsedNow().inWholeMilliseconds }
}

/** What a map does while its forecast follows it. */
class RestingMapCallbacks(
    /** The wait for the timer on the map, see [ForecastMapTimer]. */
    val onWaitChanged: (ForecastMapWait?) -> Unit,
    /** The user moved the map less than the minimum distance. */
    val onTooClose: () -> Unit,
    val onLoad: (ForecastMapLocation) -> Unit,
    /** Returns once the app is on the screen: a forecast nobody sees does not load. */
    val awaitShown: suspend () -> Unit = {},
)

/**
 * Lets time pass for a [RestingMapFollower]: loads the forecast by itself at the end of the wait. One for each map
 * with a forecast beside it, in the [scope] of that map, on the main thread.
 */
class RestingMapLoader(
    private val loads: ForecastMapLoads,
    private val scope: CoroutineScope,
    private val callbacks: RestingMapCallbacks,
) {
    private val follower = RestingMapFollower(loads.pace)
    private var waiting: Job? = null

    /** See [RestingMapFollower.showPlace]. A place opened on purpose takes the timer away. */
    fun showPlace(place: ForecastMapLocation, center: ForecastMapLocation): Boolean =
        follower.showPlace(place, center).also { tellWait() }

    fun placeZoom(zoom: Double): Double = follower.placeZoom(zoom)

    fun onMapMove() {
        waiting?.cancel()
        follower.onMapMove()
        tellWait()
    }

    fun onMapIdle(center: ForecastMapLocation) {
        val restsSinceMs = loads.nowMillis()
        waiting?.cancel()
        waiting = scope.launch {
            val isTooClose = follower.onMapIdle(center, restsSinceMs, loads.isSaved(center))
            tellWait()
            if (isTooClose) callbacks.onTooClose()
            loadAfterWait()
        }
    }

    /** Ends a waiting load, as when the forecast or the map closes. */
    fun cancel() {
        waiting?.cancel()
        follower.cancelWait()
        tellWait()
    }

    private suspend fun loadAfterWait() {
        while (true) {
            val wait = follower.waitAt(loads.nowMillis()) ?: return
            if (wait.leftMs > 0) {
                delay(wait.leftMs)
            } else {
                callbacks.awaitShown()
                follower.placeToLoad(loads.nowMillis())?.let { place ->
                    tellWait()
                    callbacks.onLoad(place)
                }
            }
        }
    }

    private fun tellWait() = callbacks.onWaitChanged(follower.waitAt(loads.nowMillis()))
}
