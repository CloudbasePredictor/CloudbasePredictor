package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.places.LocationAccess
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
    /**
     * What the browser allows after [request], with the position it knows already: at once, and again when the
     * user answers the question of the browser.
     */
    private val onAccess: (LocationAccess, PlaceLocation?) -> Unit,
) {
    private var isStopped = false

    /**
     * Whether a [request] still waits for its first position or for a refusal. Near me sets it to false when it
     * closes, so that a late answer of the browser no longer opens it again.
     */
    var isRequested = false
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

    /** What the browser allows, once it said so: one question to the browser, kept up to date by its changes. */
    private var permission: String? = null
    private var isPermissionQueried = false
    private val onPermission: (String) -> Unit = permission@{ state ->
        permission = state
        if (isStopped || !isRequested) return@permission
        when (state) {
            "denied" -> {
                isRequested = false
                onAccess(LocationAccess.DENIED, null)
            }
            // A browser may keep saying that it asks after the user allowed; a position it gave proves the grant.
            "prompt" -> if (location == null) {
                onAccess(LocationAccess.ASK, null)
            } else {
                isRequested = false
                onAccess(LocationAccess.ALLOWED, location)
            }
            // Allowed, or the browser cannot tell: then it asks once the watch starts.
            else -> {
                onAccess(LocationAccess.ALLOWED, location)
                if (location != null) isRequested = false
            }
        }
        if (isRequested && watchId == null) watch()
    }

    /** Near me: tells what the browser allows and watches the position, which makes the browser ask if it must. */
    fun request() {
        isRequested = true
        val known = permission
        when {
            known != null -> onPermission(known)
            !isPermissionQueried -> {
                isPermissionQueried = true
                queryBrowserLocationPermission(onPermission)
            }
        }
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
        isRequested = false
        onLocationChanged(current)
        render()
    }

    /** Other errors than a refusal leave the watch on: a position may still come, until Near me times out. */
    private fun onError(denied: Boolean) {
        if (isStopped || !denied) return
        clearWatch()
        location = null
        onLocationChanged(null)
        dot?.remove()
        dot = null
        if (isRequested) {
            isRequested = false
            onAccess(LocationAccess.DENIED, null)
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
