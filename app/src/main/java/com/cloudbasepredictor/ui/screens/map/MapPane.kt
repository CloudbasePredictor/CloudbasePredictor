@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.model.FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.forecastMapDistanceMeters
import com.cloudbasepredictor.model.resolveForecastPlace
import com.cloudbasepredictor.ui.components.FollowedMap
import com.cloudbasepredictor.ui.components.rememberFollowedMap
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlinx.coroutines.flow.drop
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.CameraState
import org.maplibre.compose.camera.rememberCameraState
import org.maplibre.spatialk.geojson.Position

/** The map in a window where the forecast can stand beside it: a tap opens the forecast at once. */
data class MapPane(
    /** The place of the forecast, also of a closed one. */
    val place: PlaceLocation?,
    val isForecastOpen: Boolean,
    /** The forecast is above the map and takes the top edge of the window. */
    val isBelowForecast: Boolean,
    /** Closes the map; null where it is the only pane. */
    val onClose: (() -> Unit)?,
    val onPlaceMoved: (PlaceLocation) -> Unit,
    val loads: ForecastMapLoads = ForecastMapLoads(),
    val isForecastLoading: Boolean = false,
) {
    val isFollowedByForecast: Boolean get() = isForecastOpen && place != null

    internal fun isAtForecast(selected: SavedPlace?): Boolean =
        selected != null && isAtForecast(selected.latitude, selected.longitude)

    /** The map marks the place of the forecast, and a launch site only while the forecast is there. */
    internal fun selectionIn(uiState: MapUiState): MapUiState = uiState.copy(
        selectedPlace = place?.resolveForecastPlace(uiState.favoritePlaces),
        selectedLaunchSite = uiState.selectedLaunchSite?.takeIf { isAtForecast(it.latitude, it.longitude) },
    )

    private fun isAtForecast(latitude: Double, longitude: Double): Boolean = place != null &&
        forecastMapDistanceMeters(ForecastMapLocation(latitude, longitude), place.toMapLocation()) < SAME_SITE_METERS
}

/** Moves the map with the forecast beside it, and the forecast with the center of the map once it rests. */
@Composable
internal fun rememberMapFollowedByForecast(cameraState: CameraState, pane: MapPane): FollowedMap {
    val place = pane.place.takeIf { pane.isForecastOpen }
    val currentPane by rememberUpdatedState(pane)
    val map = rememberFollowedMap(
        loads = pane.loads,
        key = place == null,
        onLoad = { currentPane.onPlaceMoved(PlaceLocation(it.latitude, it.longitude)) },
    )
    val loader = map.loader
    var isOpening by rememberSaveable { mutableStateOf(true) }
    // The app itself moves the map: a flight that is cut short is not a move of the user.
    var isFlying by remember { mutableStateOf(false) }

    LaunchedEffect(loader, place?.latitude, place?.longitude) {
        val wasOpening = isOpening
        isOpening = false
        if (place == null) return@LaunchedEffect
        val center = cameraState.position.target.toMapLocation()
        val target = place.toMapLocation()
        if (!loader.showPlace(target, center)) return@LaunchedEffect
        val position = cameraState.position.copy(
            target = Position(place.longitude, place.latitude),
            zoom = loader.placeZoom(cameraState.position.zoom),
        )
        val isFar = forecastMapDistanceMeters(center, target) > FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
        if (wasOpening && isFar) {
            cameraState.position = position
        } else {
            isFlying = true
            try {
                cameraState.animateTo(position)
            } finally {
                isFlying = false
            }
        }
    }

    LaunchedEffect(cameraState, loader) {
        snapshotFlow { cameraState.isCameraMoving }.drop(1).collect { isMoving ->
            when {
                isMoving -> loader.onMapMove()
                !isFlying && currentPane.isFollowedByForecast ->
                    loader.onMapIdle(cameraState.position.target.toMapLocation())
            }
        }
    }
    return map
}

private fun PlaceLocation.toMapLocation() = ForecastMapLocation(latitude, longitude)

private fun Position.toMapLocation() = ForecastMapLocation(latitude, longitude)

private const val SAME_SITE_METERS = 50.0

@Preview
@Composable
private fun MapFollowedByForecastPreview() {
    CloudbasePredictorTheme {
        rememberMapFollowedByForecast(
            cameraState = rememberCameraState(CameraPosition()),
            pane = MapPane(
                place = null,
                isForecastOpen = false,
                isBelowForecast = false,
                onClose = null,
                onPlaceMoved = {},
            ),
        )
    }
}
