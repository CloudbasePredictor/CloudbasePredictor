package com.cloudbasepredictor.ui.screens.map

import androidx.compose.ui.unit.DpSize
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.normalizedLongitude
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.spatialk.geojson.Position
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asinh
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/** The camera for a place that the app opens on the map: in the middle, and near enough to see where it is. */
internal fun CameraPosition.atPlace(place: PlaceLocation): CameraPosition = copy(
    target = Position(longitude = place.longitude, latitude = place.latitude),
    zoom = zoom.coerceAtLeast(PLACE_MIN_ZOOM),
)

/** Whether a map of [size] with this camera has [place] on it. Works before the map has drawn; leaves the tilt out. */
internal fun CameraPosition.shows(place: PlaceLocation, size: DpSize): Boolean {
    val worldDp = MAP_WORLD_HEIGHT_AT_ZOOM_0_DP * 2.0.pow(zoom)
    val east = normalizedLongitude(place.longitude - target.longitude) / DEGREES_OF_WORLD * worldDp
    val north = (mercator(place.latitude) - mercator(target.latitude)) * worldDp
    val turn = bearing.toRadians()
    val right = east * cos(turn) - north * sin(turn)
    val up = east * sin(turn) + north * cos(turn)
    return abs(right) <= size.width.value / 2 && abs(up) <= size.height.value / 2
}

internal fun MapUiState.isSelected(place: PlaceLocation): Boolean =
    selectedPlace?.let { place.isSameSite(it.latitude, it.longitude) } == true ||
        selectedLaunchSite?.let { place.isSameSite(it.latitude, it.longitude) } == true

/** The distance from the equator on the map, in heights of the world. */
private fun mercator(latitude: Double): Double = asinh(tan(latitude.toRadians())) / (2 * PI)

private fun Double.toRadians(): Double = this * PI / HALF_TURN_DEGREES

private const val PLACE_MIN_ZOOM = 12.0
private const val DEGREES_OF_WORLD = 360.0
private const val HALF_TURN_DEGREES = 180.0
