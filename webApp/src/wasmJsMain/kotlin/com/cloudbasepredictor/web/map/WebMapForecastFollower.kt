package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.model.FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.ForecastMapLocationUpdateDecision
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.forecastMapDistanceMeters
import com.cloudbasepredictor.ui.panes.ForecastMapFollower
import com.cloudbasepredictor.web.forecast.forecastMapUpdateMessage
import com.cloudbasepredictor.web.forecast.panelNowMillis
import com.cloudbasepredictor.web.i18n.WebStrings

/** Moves the forecast with the center of the map beside it, and the map with the place of the forecast. */
internal class WebMapForecastFollower(
    private val strings: WebStrings,
    private val status: WebMapStatus,
    private val onLocationChanged: (PlaceLocation) -> Unit,
) {
    /** Not null while there is a forecast beside the map. */
    private var follower: ForecastMapFollower? = null

    /** Where the app itself is moving the map. */
    private var flightTarget: ForecastMapLocation? = null
    private var message: String? = null

    /** Keeps [place] in the center, with the zoom of the user; null when the map is alone. */
    fun follow(place: PlaceLocation?, map: MapLibreMap) {
        if (place == null) {
            stop()
            return
        }
        val target = place.toMapLocation()
        val current = follower ?: ForecastMapFollower().also { follower = it }
        if (!current.showPlace(target, map.centerLocation())) return
        clearMessage()
        if (flightTarget != target) {
            flightTarget = target
            WebForecastPanelInterop.flyTo(map, place.longitude, place.latitude, current.placeZoom(map.getZoom()))
        }
    }

    /** The map flies to [place] already, with a zoom of its own. */
    fun expectFlightTo(place: PlaceLocation) {
        flightTarget = place.toMapLocation()
    }

    fun onMapIdle(map: MapLibreMap) {
        val center = map.centerLocation()
        val target = flightTarget
        flightTarget = null
        // A flight that the user or the next flight has cut short ends somewhere on the way.
        if (target != null && forecastMapDistanceMeters(target, center) > ARRIVED_METERS) return
        val decision = follower?.onMapIdle(center, panelNowMillis()) ?: return
        clearMessage()
        message = forecastMapUpdateMessage(decision, strings)?.also(status::showNotice)
        if (decision == ForecastMapLocationUpdateDecision.UPDATE) {
            onLocationChanged(PlaceLocation(latitude = center.latitude, longitude = center.longitude))
        }
    }

    /** Takes away why the forecast did not follow the last move. */
    fun clearMessage() {
        message?.let(status::clearNotice)
        message = null
    }

    fun stop() {
        follower = null
        flightTarget = null
        clearMessage()
    }
}

internal fun MapCameraPosition.shows(place: PlaceLocation): Boolean = forecastMapDistanceMeters(
    ForecastMapLocation(latitude, longitude),
    place.toMapLocation(),
) < FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS

internal fun PlaceLocation.isSamePoint(other: PlaceLocation?): Boolean =
    other != null && latitude == other.latitude && longitude == other.longitude

private fun MapLibreMap.centerLocation(): ForecastMapLocation =
    getCenter().let { ForecastMapLocation(it.lat, it.lng) }

private fun PlaceLocation.toMapLocation() = ForecastMapLocation(latitude, longitude)

private const val ARRIVED_METERS = 5.0
