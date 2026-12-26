package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.model.PlaceLocation
import kotlinx.browser.document
import org.w3c.dom.HTMLDivElement
import kotlin.js.JsAny

/**
 * The position of the device as a live dot on the map. The browser asks for permission only when the
 * user calls for the location with [request]; [start] shows the dot if it was allowed before.
 */
internal class MapDeviceLocation(
    /** The position as it changes; null once the browser refuses it. */
    private val onLocationChanged: (PlaceLocation?) -> Unit,
    private val onRequestStarted: () -> Unit,
    private val onLocationFound: () -> Unit,
    private val onRequestedLocation: (PlaceLocation) -> Unit,
    private val onRequestFailed: () -> Unit,
) {
    private var isStopped = false
    private var isRequested = false
    private var watchId: Int? = null
    private var location: PlaceLocation? = null
    private var module: JsAny? = null
    private var map: MapLibreMap? = null
    private var dot: MapLibreMarker? = null

    fun start() {
        isStopped = false
        onBrowserLocationGranted {
            if (!isStopped && watchId == null) watch()
        }
    }

    /** Reports the location at once if it is known, else as soon as the device has it. */
    fun request() {
        val known = location
        if (known != null) {
            onRequestedLocation(known)
            return
        }
        onRequestStarted()
        isRequested = true
        watch()
    }

    fun showOn(module: JsAny, map: MapLibreMap) {
        this.module = module
        this.map = map
        render()
    }

    /** Takes the dot off a map that is about to be removed; the position stays known. */
    fun hide() {
        dot?.remove()
        dot = null
        map = null
    }

    fun stop() {
        isStopped = true
        clearWatch()
        hide()
    }

    private fun watch() {
        clearWatch()
        watchId = watchBrowserLocation(onPosition = ::onPosition, onError = ::onError)
    }

    private fun clearWatch() {
        watchId?.let(::stopWatchingBrowserLocation)
        watchId = null
    }

    private fun onPosition(position: JsAny) {
        if (isStopped) return
        val current = PlaceLocation(latitude = positionLatitude(position), longitude = positionLongitude(position))
        location = current
        onLocationChanged(current)
        render()
        // Also after a failed request: the watch goes on and may succeed later.
        onLocationFound()
        if (isRequested) {
            isRequested = false
            onRequestedLocation(current)
        }
    }

    private fun onError(denied: Boolean) {
        if (isStopped) return
        if (denied) {
            clearWatch()
            location = null
            onLocationChanged(null)
            dot?.remove()
            dot = null
        }
        if (isRequested) {
            isRequested = false
            onRequestFailed()
        }
    }

    private fun render() {
        val currentMap = map ?: return
        val current = location ?: return
        val position = lngLat(current.longitude, current.latitude)
        if (dot == null) {
            dot = createDot().setLngLat(position).addTo(currentMap)
        } else {
            dot?.setLngLat(position)
        }
    }

    private fun createDot(): MapLibreMarker {
        val element = document.createElement("div") as HTMLDivElement
        element.className = "cloudbase-device-location"
        // MapLibre labels every marker, but the dot tells a screen reader nothing.
        element.setAttribute("aria-hidden", "true")
        return createMapLibreMarker(requireNotNull(module), elementMarkerOptions(element))
    }
}
