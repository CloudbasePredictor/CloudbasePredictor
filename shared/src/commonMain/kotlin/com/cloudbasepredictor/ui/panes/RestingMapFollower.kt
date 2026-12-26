package com.cloudbasepredictor.ui.panes

import com.cloudbasepredictor.model.FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.forecastMapDistanceMeters

/**
 * Lets the forecast follow the center of the map beside it: a forecast loads once the map has rested for a second and
 * the pause of [pace] is over, both counted at the same time. A stop during the pause waits for its end.
 *
 * One for each map with a forecast beside it, also while that map is closed; when the forecast closes, drop it, and the
 * waiting load is gone with it.
 * It has no clock: after [onMapIdle] ask [placeToLoad], and while it gives null, again after the time that [waitAt]
 * tells, until that is null too. Moves of the app itself, to the place of the forecast or by a resize, change nothing.
 */
class RestingMapFollower(private val pace: ForecastMapPace) {
    private var place: ForecastMapLocation? = null
    private var lastCenter: ForecastMapLocation? = null
    private var isFirstPlace = false

    /** Where the user left the map, until its forecast loads. */
    private var stop: Stop? = null

    /** Where the map stands while its forecast waits. */
    val waitingCenter: ForecastMapLocation? get() = stop?.center

    /** Since when the map rests there, null while it moves. */
    private var restsSinceMs: Long? = null

    /**
     * The forecast shows [place] now; returns whether a map around [center] has to move there. [isOpened] tells that
     * the user opened it, which ends the wait also when it is the place that was shown before. [isNewMap] tells that
     * the map has just appeared: it stands at [waitingCenter], or has to come to the place.
     */
    fun showPlace(
        place: ForecastMapLocation,
        center: ForecastMapLocation,
        isOpened: Boolean = false,
        isNewMap: Boolean = false,
    ): Boolean {
        // Known already: the map may be on its way there, or in the middle of the user's next move.
        val isInPlace = !isNewMap || stop != null
        if (!isOpened && isInPlace && isUnmoved(this.place, place)) return false
        isFirstPlace = this.place == null || isNewMap
        this.place = place
        lastCenter = center
        stop = null
        return forecastMapDistanceMeters(center, place) > SAME_PLACE_METERS
    }

    /** The zoom at the new place: the user's, but the first place is not left on a map of whole countries. */
    fun placeZoom(zoom: Double): Double = if (isFirstPlace && zoom < MIN_FIRST_ZOOM) FIRST_ZOOM else zoom

    /** The map starts to move, whoever moves it: nothing loads until it rests again. */
    fun onMapMove() {
        restsSinceMs = null
    }

    /**
     * The map rests at [center]; [isSaved] tells that its forecast shows without a download, and so without a wait.
     * Returns true when the user moved the map less than the minimum distance from the place, which needs a message.
     */
    fun onMapIdle(center: ForecastMapLocation, nowMs: Long, isSaved: Boolean): Boolean {
        val isUnmoved = isUnmoved(lastCenter, center)
        lastCenter = center
        if (restsSinceMs == null || !isUnmoved) restsSinceMs = nowMs
        if (isUnmoved) return false
        val distance = place?.let { forecastMapDistanceMeters(it, center) } ?: Double.MAX_VALUE
        val isFar = distance >= FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
        stop = if (isFar) Stop(center, isSaved) else null
        return !isFar && distance > SAME_PLACE_METERS
    }

    /**
     * The wait for the next load, null when none waits. While the user moves the map on, it is what is left of the
     * pause, the least that the next stop has to wait, and null once the pause is over.
     */
    fun waitAt(nowMs: Long): ForecastMapWait? {
        val stop = stop ?: return null
        val restEndMs = restsSinceMs?.let { it + MAP_REST_MS }
        val pause = pace.pauseAt(nowMs)
        return when {
            stop.isSaved -> ForecastMapWait(leftMs = 0, totalMs = 0).takeIf { restEndMs != null }
            pause != null && (restEndMs == null || pause.endMs > restEndMs) ->
                ForecastMapWait(leftMs = pause.endMs - nowMs, totalMs = pause.endMs - pause.startMs)
            else -> restEndMs?.let { ForecastMapWait((it - nowMs).coerceAtLeast(0), MAP_REST_MS) }
        }
    }

    /** The place whose forecast has to load now, given once; null while it waits or when there is none. */
    fun placeToLoad(nowMs: Long): ForecastMapLocation? {
        val due = stop?.takeIf { waitAt(nowMs)?.leftMs == 0L } ?: return null
        // A load that fails counts too: otherwise failures would make the next ones come faster.
        if (!due.isSaved) pace.countLoad(nowMs)
        place = due.center
        stop = null
        return due.center
    }

    /** Ends a waiting load. */
    fun cancelWait() {
        stop = null
    }

    private fun isUnmoved(from: ForecastMapLocation?, to: ForecastMapLocation): Boolean =
        from != null && forecastMapDistanceMeters(from, to) < UNMOVED_METERS

    private class Stop(val center: ForecastMapLocation, val isSaved: Boolean)
}

/**
 * The time until the forecast loads: [leftMs] of [totalMs]. The total is the whole pause since
 * the last load, or the second of rest when that ends later; a new stop in a pause does not restart it.
 */
data class ForecastMapWait(val leftMs: Long, val totalMs: Long)

/** How long the map rests before its forecast loads. */
internal const val MAP_REST_MS = 1_000L

private const val MIN_FIRST_ZOOM = 8.0
private const val FIRST_ZOOM = 10.0
private const val SAME_PLACE_METERS = 5.0
private const val UNMOVED_METERS = 1.0
