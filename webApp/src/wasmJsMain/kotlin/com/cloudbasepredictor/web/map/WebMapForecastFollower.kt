package com.cloudbasepredictor.web.map

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.model.FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.forecastMapDistanceMeters
import com.cloudbasepredictor.ui.panes.ForecastMapTimer
import com.cloudbasepredictor.ui.panes.RestingMapLoader
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.i18n.WebStrings
import org.w3c.dom.HTMLElement
import kotlin.math.roundToInt

/**
 * Moves the forecast with the center of a map beside it, once the map rests, and the map with the place of the
 * forecast; for the map pane and for the small map of the forecast.
 */
internal class WebMapForecastFollower(
    private val strings: () -> WebStrings,
    /** It outlives the map, see [rememberWebRestingMapLoader]. */
    private val currentLoader: () -> RestingMapLoader,
) {
    /** Not null while there is a forecast beside the map. */
    private var loader by mutableStateOf<RestingMapLoader?>(null)

    /** For [render]. Compose sees its changes. */
    val timer: ForecastMapTimer? get() = loader?.timer

    /** Where a new map has to stand: the forecast comes there next. Null when none waits. */
    val waitingCenter: ForecastMapLocation? get() = currentLoader().waitingCenter

    /** The place of that forecast. */
    private var place: ForecastMapLocation? = null

    private var disc: WebForecastMapTimer? = null
    private var colors: WebMapColors? = null

    /** How the app itself is moving the map. */
    private var flight: Flight? = null

    /** Where the user stopped a flight without moving the map on. */
    private var cutAt: ForecastMapLocation? = null
    private var isMoving = false
    private var isNewMap = true

    private var message: String? = null
    private var onMessageShown: (String) -> Unit = {}
    private var onMessageCleared: (String) -> Unit = {}

    /** The DOM of the map is there: the timer goes to [host], the messages to the given functions. */
    fun attach(host: HTMLElement, onMessageShown: (String) -> Unit, onMessageCleared: (String) -> Unit) {
        this.onMessageShown = onMessageShown
        this.onMessageCleared = onMessageCleared
        disc?.release()
        val nowMillis = { currentLoader().loads.nowMillis() }
        disc = WebForecastMapTimer(nowMillis) { strings().forecastMapTimer }.also { it.addTo(host) }
        updateDisc(timer)
    }

    /** The DOM of the map goes, with [map] when it is there still. A forecast that waits loads all the same. */
    fun release(map: MapLibreMap?) {
        onMapGone(map)
        disc?.release()
        disc = null
    }

    /** [map] goes, and another one may come. While it moves it stops there, but not on its way to the forecast. */
    fun onMapGone(map: MapLibreMap?) {
        val isOnItsWay = flight != null && flight?.target == place
        flight = null
        if (isMoving && map != null && !isOnItsWay) onMapIdle(map)
        isMoving = false
        cutAt = null
        isNewMap = true
        clearMessage()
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
        this.place = place?.toMapLocation()
        if (place == null) {
            // Its loader ends with the forecast.
            loader = null
            onMapGone(map)
        } else {
            val target = place.toMapLocation()
            val current = currentLoader().also { loader = it }
            current.onTooClose = ::onTooClose
            val hasToMove = current.showPlace(target, map?.centerLocation() ?: target, isNewMap && map != null)
            if (map != null) isNewMap = false
            if (hasToMove && map != null) {
                clearMessage()
                if (flight?.target != target) flyTo(map, target, current.placeZoom(map.getZoom()))
            }
        }
    }

    /** Takes [map] to [target]; a forecast that opens there meanwhile needs no second flight. */
    fun flyTo(map: MapLibreMap, target: ForecastMapLocation, zoom: Double) {
        val next = Flight(target, zoom)
        // The move before ends with a "moveend" of its own: no stop of the user, and not the end of this flight.
        flight = next
        stopMap(map)
        flight = next
        cutAt = null
        WebForecastPanelInterop.flyTo(map, target.longitude, target.latitude, zoom)
    }

    /** Listens to the moves of [map]. */
    fun listenTo(map: MapLibreMap): List<MapLibreSubscription> = listOf(
        map.on("movestart") {
            isMoving = true
            loader?.onMapMove()
        },
        map.on("moveend") { onMapIdle(map) },
        // A flight of MapLibre ends in the middle that the map had at its start. So a map that changes its size on the
        // way, as when the forecast opens beside it, flies on from there anew.
        map.on("resize") { flight?.let { flyTo(map, it.target, it.zoom) } },
        map.on("dragstart") { clearMessage() },
        map.on("zoomstart") { clearMessage() },
    )

    private fun onMapIdle(map: MapLibreMap) {
        isMoving = false
        val center = map.centerLocation()
        val target = flight?.target
        flight = null
        // A flight that the user or the next flight has cut short ends somewhere on the way.
        val isCut = target != null && forecastMapDistanceMeters(target, center) > ARRIVED_METERS
        // It is no stop later either, when only the size of the map changes.
        val isStillCut = target == null && cutAt?.let { forecastMapDistanceMeters(it, center) < ARRIVED_METERS } == true
        cutAt = if (isCut) center else cutAt.takeIf { isStillCut }
        if (isCut || isStillCut) return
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

    private class Flight(val target: ForecastMapLocation, val zoom: Double)
}

@Composable
internal fun rememberWebMapForecastFollower(loader: RestingMapLoader): WebMapForecastFollower {
    val strings by rememberUpdatedState(LocalWebStrings.current)
    val currentLoader by rememberUpdatedState(loader)
    val follower = remember { WebMapForecastFollower({ strings }) { currentLoader } }
    val colors = MaterialTheme.colorScheme.toWebMapColors()
    val timer = follower.timer
    SideEffect { follower.render(timer, colors) }
    return follower
}

internal fun MapCameraPosition.shows(place: PlaceLocation): Boolean = forecastMapDistanceMeters(
    ForecastMapLocation(latitude, longitude),
    place.toMapLocation(),
) < FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS

internal fun PlaceLocation.isSamePoint(other: PlaceLocation?): Boolean =
    other != null && latitude == other.latitude && longitude == other.longitude

private fun MapLibreMap.centerLocation(): ForecastMapLocation =
    getCenter().let { ForecastMapLocation(it.lat, it.longitude) }

internal fun PlaceLocation.toMapLocation() = ForecastMapLocation(latitude, longitude)

private const val ARRIVED_METERS = 5.0
