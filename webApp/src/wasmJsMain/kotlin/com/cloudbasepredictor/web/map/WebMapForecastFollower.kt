package com.cloudbasepredictor.web.map

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.model.FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.forecastMapDistanceMeters
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import com.cloudbasepredictor.ui.panes.ForecastMapTimer
import com.cloudbasepredictor.ui.panes.RestingMapCallbacks
import com.cloudbasepredictor.ui.panes.RestingMapLoader
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.i18n.WebStrings
import kotlinx.coroutines.flow.first
import org.w3c.dom.HTMLElement
import kotlin.math.roundToInt

/**
 * Moves the forecast with the center of a map beside it, once the map rests, and the map with the place of the
 * forecast; for the map pane and for the small map of the forecast.
 */
internal class WebMapForecastFollower(
    private val nowMillis: () -> Long,
    private val strings: () -> WebStrings,
    private val createLoader: (onTooClose: () -> Unit) -> RestingMapLoader,
) {
    /** Not null while there is a forecast beside the map. */
    private var loader by mutableStateOf<RestingMapLoader?>(null)

    /** For [render]. Compose sees its changes. */
    val timer: ForecastMapTimer? get() = loader?.timer

    /** Where a new map has to stand: the forecast comes there next. Null when none waits. */
    val waitingCenter: ForecastMapLocation? get() = loader?.waitingCenter

    private var disc: WebForecastMapTimer? = null
    private var colors: WebMapColors? = null

    /** Where the app itself is moving the map. */
    private var flightTarget: ForecastMapLocation? = null
    private var isMoving = false

    private var message: String? = null
    private var onMessageShown: (String) -> Unit = {}
    private var onMessageCleared: (String) -> Unit = {}

    /** The DOM of the map is there: the timer goes to [host], the messages to the given functions. */
    fun attach(host: HTMLElement, onMessageShown: (String) -> Unit, onMessageCleared: (String) -> Unit) {
        this.onMessageShown = onMessageShown
        this.onMessageCleared = onMessageCleared
        disc?.release()
        disc = WebForecastMapTimer(nowMillis) { strings().forecastMapTimer }.also { it.addTo(host) }
        updateDisc(timer)
    }

    /** The DOM of the map goes, with [map] when it is there still. A forecast that waits loads all the same. */
    fun release(map: MapLibreMap? = null) {
        // A map that goes while the user moves it stops there.
        if (isMoving && map != null) onMapIdle(map)
        isMoving = false
        flightTarget = null
        clearMessage()
        disc?.release()
        disc = null
    }

    fun render(timer: ForecastMapTimer?, colors: WebMapColors) {
        this.colors = colors
        updateDisc(timer)
    }

    /**
     * Keeps [place] in the center of [map], with the zoom of the user; null when the map is alone. Without a map it
     * only ends the wait for another place. Not observed: a map that Compose updates would come back here for each
     * change of the timer, still with the place before.
     */
    fun follow(place: PlaceLocation?, map: MapLibreMap?) = Snapshot.withoutReadObservation {
        if (place == null) {
            stop()
        } else {
            val target = place.toMapLocation()
            val current = loader ?: createLoader(::onTooClose).also { loader = it }
            val hasToMove = current.showPlace(target, map?.centerLocation() ?: target)
            if (hasToMove && map != null) {
                clearMessage()
                if (flightTarget != target) {
                    flightTarget = target
                    val zoom = current.placeZoom(map.getZoom())
                    WebForecastPanelInterop.flyTo(map, place.longitude, place.latitude, zoom)
                }
            }
        }
    }

    /** The map flies to [place] already, with a zoom of its own. */
    fun expectFlightTo(place: PlaceLocation) {
        flightTarget = place.toMapLocation()
    }

    /** Listens to the moves of [map]. */
    fun listenTo(map: MapLibreMap): List<MapLibreSubscription> = listOf(
        map.on("movestart") {
            isMoving = true
            loader?.onMapMove()
        },
        map.on("moveend") { onMapIdle(map) },
        map.on("dragstart") { clearMessage() },
        map.on("zoomstart") { clearMessage() },
    )

    /** The forecast or the map closes for good, and the wait with it. */
    fun stop() {
        loader?.cancel()
        loader = null
        flightTarget = null
        clearMessage()
    }

    private fun onMapIdle(map: MapLibreMap) {
        isMoving = false
        val center = map.centerLocation()
        val target = flightTarget
        flightTarget = null
        // A flight that the user or the next flight has cut short ends somewhere on the way.
        if (target != null && forecastMapDistanceMeters(target, center) > ARRIVED_METERS) return
        loader?.onMapIdle(center)
    }

    private fun updateDisc(timer: ForecastMapTimer?) {
        val disc = disc ?: return
        colors?.applyTo(disc.element)
        disc.update(timer)
    }

    private fun onTooClose() {
        clearMessage()
        val meters = FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS.roundToInt().toString()
        message = strings().mapUpdateTooClose.replace("%s", meters).also { onMessageShown(it) }
    }

    /** Takes away why the forecast did not follow the last move. */
    private fun clearMessage() {
        message?.let { onMessageCleared(it) }
        message = null
    }
}

@Composable
internal fun rememberWebMapForecastFollower(
    loads: ForecastMapLoads,
    onLocationChanged: (PlaceLocation) -> Unit,
): WebMapForecastFollower {
    val scope = rememberCoroutineScope()
    val strings by rememberUpdatedState(LocalWebStrings.current)
    val lifecycle by rememberUpdatedState(LocalLifecycleOwner.current.lifecycle)
    val currentOnLocationChanged by rememberUpdatedState(onLocationChanged)
    val follower = remember(loads) {
        WebMapForecastFollower(loads.nowMillis, { strings }) { onTooClose ->
            val callbacks = RestingMapCallbacks(
                onTooClose = onTooClose,
                onLoad = { currentOnLocationChanged(PlaceLocation(it.latitude, it.longitude)) },
                // A hidden tab makes no requests.
                awaitShown = { lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) } },
            )
            RestingMapLoader(loads, scope, callbacks)
        }
    }
    val colors = MaterialTheme.colorScheme.toWebMapColors()
    val timer = follower.timer
    SideEffect { follower.render(timer, colors) }
    DisposableEffect(follower) { onDispose { follower.stop() } }
    return follower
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
