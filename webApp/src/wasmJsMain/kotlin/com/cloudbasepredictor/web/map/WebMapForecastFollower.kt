package com.cloudbasepredictor.web.map

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.model.FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.forecastMapDistanceMeters
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import com.cloudbasepredictor.ui.panes.ForecastMapWait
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
    private val strings: () -> WebStrings,
    private val createLoader: (onWaitChanged: (ForecastMapWait?) -> Unit, onTooClose: () -> Unit) -> RestingMapLoader,
) {
    /** Not null while there is a forecast beside the map. */
    private var loader: RestingMapLoader? = null

    private var timer: WebForecastMapTimer? = null
    private var wait: ForecastMapWait? = null
    private var isLoading = false
    private var colors: WebMapColors? = null

    /** Where the app itself is moving the map. */
    private var flightTarget: ForecastMapLocation? = null

    private var message: String? = null
    private var onMessageShown: (String) -> Unit = {}
    private var onMessageCleared: (String) -> Unit = {}

    /** The DOM of the map is there: the timer goes to [host], the messages to the given functions. */
    fun attach(host: HTMLElement, onMessageShown: (String) -> Unit, onMessageCleared: (String) -> Unit) {
        this.onMessageShown = onMessageShown
        this.onMessageCleared = onMessageCleared
        timer?.release()
        timer = WebForecastMapTimer { strings().forecastMapTimer }.also { it.addTo(host) }
        updateTimer()
    }

    fun release() {
        stop()
        timer?.release()
        timer = null
    }

    /** What the timer needs of the forecast and the theme. */
    fun render(isLoading: Boolean, colors: WebMapColors) {
        this.isLoading = isLoading
        this.colors = colors
        updateTimer()
    }

    /** Keeps [place] in the center, with the zoom of the user; null when the map is alone. */
    fun follow(place: PlaceLocation?, map: MapLibreMap) {
        if (place == null) {
            stop()
            return
        }
        val target = place.toMapLocation()
        val current = loader ?: createLoader({ wait = it; updateTimer() }, ::onTooClose).also { loader = it }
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

    /** Listens to the moves of [map]. */
    fun listenTo(map: MapLibreMap): List<MapLibreSubscription> = listOf(
        map.on("movestart") { loader?.onMapMove() },
        map.on("moveend") { onMapIdle(map) },
        map.on("dragstart") { clearMessage() },
        map.on("zoomstart") { clearMessage() },
    )

    fun stop() {
        loader?.cancel()
        loader = null
        flightTarget = null
        clearMessage()
    }

    private fun onMapIdle(map: MapLibreMap) {
        val center = map.centerLocation()
        val target = flightTarget
        flightTarget = null
        // A flight that the user or the next flight has cut short ends somewhere on the way.
        if (target != null && forecastMapDistanceMeters(target, center) > ARRIVED_METERS) return
        loader?.onMapIdle(center)
    }

    private fun updateTimer() {
        val timer = timer ?: return
        colors?.applyTo(timer.element)
        timer.update(wait, isLoading)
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
    isForecastLoading: Boolean,
    onLocationChanged: (PlaceLocation) -> Unit,
): WebMapForecastFollower {
    val scope = rememberCoroutineScope()
    val strings by rememberUpdatedState(LocalWebStrings.current)
    val lifecycle by rememberUpdatedState(LocalLifecycleOwner.current.lifecycle)
    val currentOnLocationChanged by rememberUpdatedState(onLocationChanged)
    val follower = remember(loads) {
        WebMapForecastFollower({ strings }) { onWaitChanged, onTooClose ->
            val callbacks = RestingMapCallbacks(
                onWaitChanged = onWaitChanged,
                onTooClose = onTooClose,
                onLoad = { currentOnLocationChanged(PlaceLocation(it.latitude, it.longitude)) },
                // A hidden tab makes no requests.
                awaitShown = { lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) } },
            )
            RestingMapLoader(loads, scope, callbacks)
        }
    }
    val colors = MaterialTheme.colorScheme.toWebMapColors()
    SideEffect { follower.render(isForecastLoading, colors) }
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
