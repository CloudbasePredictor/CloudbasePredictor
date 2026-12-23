package com.cloudbasepredictor.ui.panes

import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.ForecastMapLocationUpdateDecision
import com.cloudbasepredictor.model.forecastMapDistanceMeters
import com.cloudbasepredictor.model.forecastMapLocationUpdateDecision

/**
 * Lets the forecast follow the center of the map beside it. A map also comes to rest after it was
 * resized or sent to the place of the forecast; those moves are not the user's and change nothing.
 */
class ForecastMapFollower {
    private var place: ForecastMapLocation? = null
    private var lastCenter: ForecastMapLocation? = null
    private var lastUpdateMs = 0L
    private var isFirstPlace = false

    /** The forecast shows [place] now; returns whether a map around [center] has to move there. */
    fun showPlace(place: ForecastMapLocation, center: ForecastMapLocation): Boolean {
        // Known already: the map may be on its way there, or in the middle of the user's next move.
        if (place == this.place) return false
        isFirstPlace = this.place == null
        this.place = place
        lastCenter = center
        return forecastMapDistanceMeters(center, place) > SAME_PLACE_METERS
    }

    /** The zoom at the new place: the user's, but the first place is not left on a map of whole countries. */
    fun placeZoom(zoom: Double): Double = if (isFirstPlace && zoom < MIN_FIRST_ZOOM) FIRST_ZOOM else zoom

    /** The map rests at [center]; returns null when the user did not move it there. */
    fun onMapIdle(center: ForecastMapLocation, nowMs: Long): ForecastMapLocationUpdateDecision? {
        val isUnmoved = lastCenter?.let { forecastMapDistanceMeters(it, center) < UNMOVED_METERS } == true
        val isAtPlace = place?.let { forecastMapDistanceMeters(it, center) <= SAME_PLACE_METERS } == true
        lastCenter = center
        if (isUnmoved || isAtPlace) return null
        val decision = forecastMapLocationUpdateDecision(nowMs, lastUpdateMs, place, center)
        if (decision == ForecastMapLocationUpdateDecision.UPDATE) {
            lastUpdateMs = nowMs
            place = center
        }
        return decision
    }
}

private const val MIN_FIRST_ZOOM = 8.0
private const val FIRST_ZOOM = 10.0
private const val SAME_PLACE_METERS = 5.0
private const val UNMOVED_METERS = 1.0
