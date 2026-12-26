package com.cloudbasepredictor.ui.panes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cloudbasepredictor.model.ForecastMapLocation
import kotlin.time.TimeSource

/** What the forecast and the maps that move it tell each other: one for the whole app, on the main thread. */
class ForecastMapLoads(
    val pace: ForecastMapPace = ForecastMapPace(),
    /** Time that only goes forward, also when the wall clock is set; the same for all maps that share the [pace]. */
    val nowMillis: () -> Long = sinceStart,
    /** Tells without a request whether the forecast there shows without a download. */
    val isSaved: suspend (ForecastMapLocation) -> Boolean = { false },
) {
    /** Counts [placeOpened]; a map that sees another number asks [RestingMapLoader.showPlace]. */
    var openings by mutableIntStateOf(0)
        private set

    /** The place whose forecast was loaded last, or failed to load. A refresh of it changes nothing. */
    var loadedPlace by mutableStateOf<ForecastMapLocation?>(null)
        private set

    /** The user opened a place on purpose, also the one that is shown: no forecast that waits may come over it. */
    fun placeOpened() {
        openings++
    }

    /** The forecast of [place] is there, or its load failed. */
    fun forecastLoaded(place: ForecastMapLocation) {
        loadedPlace = place
    }
}

/** One for the whole app: a [ForecastMapPace] outlives the [ForecastMapLoads] that use it. */
private val sinceStart = evenClock(TimeSource.Monotonic)

/** The milliseconds of [timeSource] since now. */
fun evenClock(timeSource: TimeSource): () -> Long {
    val start = timeSource.markNow()
    return { start.elapsedNow().inWholeMilliseconds }
}
