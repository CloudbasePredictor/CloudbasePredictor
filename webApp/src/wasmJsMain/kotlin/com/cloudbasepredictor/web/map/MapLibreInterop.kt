@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
// Detekt cannot see parameters referenced from Kotlin/Wasm js(...) bodies.
@file:Suppress("UnusedParameter")

package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.data.map.MapZoomLimits
import com.cloudbasepredictor.model.normalizedLongitude
import kotlin.js.JsAny
import kotlin.js.Promise
import kotlin.math.log2
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement

internal external interface MapLibreMap : JsAny {
    fun on(type: String, listener: (JsAny) -> Unit): MapLibreSubscription
    fun setStyle(style: JsAny): MapLibreMap
    fun flyTo(options: JsAny): MapLibreMap
    fun easeTo(options: JsAny): MapLibreMap
    fun getCenter(): MapLibreLngLat
    fun getBounds(): MapLibreBounds
    fun getZoom(): Double
    fun getBearing(): Double
    fun resetNorth(): MapLibreMap
    fun resize(): MapLibreMap
    fun remove()
}

internal external interface MapLibreSubscription : JsAny {
    fun unsubscribe()
}

/** MapLibre counts [lng] on over the 180th meridian; the app takes [longitude]. */
internal external interface MapLibreLngLat : JsAny {
    val lng: Double
    val lat: Double
}

internal val MapLibreLngLat.longitude: Double get() = normalizedLongitude(lng)

/** Its longitudes, too, count on over the 180th meridian. */
internal external interface MapLibreBounds : JsAny {
    fun getNorth(): Double
    fun getSouth(): Double
    fun getWest(): Double
    fun getEast(): Double
}

internal external interface MapLibreMarker : JsAny {
    fun setLngLat(lngLat: JsAny): MapLibreMarker
    fun addTo(map: MapLibreMap): MapLibreMarker
    fun getElement(): HTMLElement
    fun remove(): MapLibreMarker
}

internal external interface WebResizeObserver : JsAny {
    fun observe(element: Element)
    fun disconnect()
}

internal fun loadMapLibreBundle(): Promise<JsAny> = js(
    """
    Promise.all([
      import(/* webpackChunkName: "maplibre" */ "maplibre-gl"),
      import(/* webpackChunkName: "maplibre" */ "maplibre-gl/dist/maplibre-gl.css")
    ]).then((modules) => modules[0])
    """,
)

internal fun createMapLibreMap(module: JsAny, options: JsAny): MapLibreMap =
    js("new module.Map(options)")

internal fun createMapLibreMarker(module: JsAny, options: JsAny): MapLibreMarker =
    js("new module.Marker(options)")

internal fun mapOptions(
    container: HTMLElement,
    style: JsAny,
    longitude: Double,
    latitude: Double,
    zoom: Double,
): JsAny = js(
    """({
        container: container,
        style: style,
        center: [longitude, latitude],
        zoom: zoom,
        attributionControl: false
    })""",
)

internal fun styleValue(value: String, isJson: Boolean): JsAny =
    js("isJson ? JSON.parse(value) : value")

internal fun markerOptions(color: String): JsAny = js("({ color: color })")

internal fun elementMarkerOptions(element: HTMLElement): JsAny = js("({ element: element })")

// Builds a flag-shaped marker (Material "Flag" glyph) in [color] with a white halo, anchored so the
// base of the pole sits on the coordinate — mirroring the Android launch-site markers. Returned as
// MapLibre Marker options with a custom element; getElement() then returns this same div to configure.
internal fun flagMarkerOptions(color: String): JsAny = js(
    """
    (function() {
      var el = document.createElement('div');
      el.className = 'cloudbase-flag-marker';
      el.innerHTML =
        '<svg width="30" height="30" viewBox="0 0 24 24" aria-hidden="true" focusable="false">' +
        '<path d="M14.4 6L14 4H5v17h2v-7h5.6l.4 2h7V6z" fill="' + color +
        '" stroke="#ffffff" stroke-width="1.2" stroke-linejoin="round" paint-order="stroke"/></svg>';
      return { element: el, anchor: 'bottom' };
    })()
    """,
)

internal fun lngLat(longitude: Double, latitude: Double): JsAny =
    js("[longitude, latitude]")

internal fun flyToOptions(longitude: Double, latitude: Double, zoom: Double): JsAny =
    js("({ center: [longitude, latitude], zoom: zoom })")

/** A step of the zoom buttons: around the middle of the map, as the + and − keys of MapLibre. */
internal fun zoomStepOptions(zoom: Double, durationMillis: Int): JsAny =
    js("({ zoom: zoom, duration: durationMillis })")

// Reads a DOM KeyboardEvent's `key` across the wasmJs interop boundary without an external cast.
internal fun isEscapeKey(event: JsAny): Boolean = js("event.key === 'Escape'")

/** Not the Enter that only confirms the text of an input method. */
internal fun isEnterKey(event: JsAny): Boolean =
    js("event.key === 'Enter' && !event.isComposing && event.keyCode !== 229")

internal fun eventLngLat(event: JsAny): MapLibreLngLat = js("event.lngLat")

/** True for the "data" event of a loaded tile. */
internal fun isTileEvent(event: JsAny): Boolean = js("event.tile != null")

internal fun createResizeObserver(callback: (JsAny) -> Unit): WebResizeObserver =
    js("new ResizeObserver(callback)")

internal fun yesterdayUtcDate(): String =
    js("new Date(Date.now() - 86400000).toISOString().slice(0, 10)")

internal fun positionLatitude(position: JsAny): Double = js("position.coords.latitude")

internal fun positionLongitude(position: JsAny): Double = js("position.coords.longitude")

/**
 * Reports the device position until [stopWatchingBrowserLocation]. The browser asks for permission
 * unless it was granted before; see [onBrowserLocationGranted].
 */
internal fun watchBrowserLocation(onPosition: (JsAny) -> Unit, onError: (denied: Boolean) -> Unit): Int = js(
    """{
      if (!globalThis.navigator || !navigator.geolocation) {
        queueMicrotask(() => onError(true));
        return -1;
      }
      return navigator.geolocation.watchPosition(
        onPosition,
        (error) => onError(error.code === 1),
        { enableHighAccuracy: true, timeout: 10000, maximumAge: 10000 }
      );
    }""",
)

internal fun stopWatchingBrowserLocation(watchId: Int) {
    js("navigator.geolocation?.clearWatch(watchId)")
}

/**
 * Calls [onGranted] when this site may already use the location, without asking the user. A browser
 * that cannot tell never calls it.
 */
internal fun onBrowserLocationGranted(onGranted: () -> Unit) {
    js(
        """
        if (globalThis.navigator && navigator.geolocation && navigator.permissions) {
          navigator.permissions.query({ name: "geolocation" }).then(
            (status) => { if (status.state === "granted") onGranted(); },
            () => {}
          );
        }
        """,
    )
}

/**
 * Calls [onState] with what the browser allows for the location, without asking the user: "granted",
 * "prompt" or "denied", and again each time that changes; "unknown" where the browser cannot tell.
 */
internal fun queryBrowserLocationPermission(onState: (String) -> Unit) {
    js(
        """
        if (!globalThis.navigator || !navigator.geolocation) {
          queueMicrotask(() => onState("denied"));
        } else if (!navigator.permissions) {
          queueMicrotask(() => onState("unknown"));
        } else {
          navigator.permissions.query({ name: "geolocation" }).then(
            (status) => {
              onState(status.state);
              status.addEventListener("change", () => onState(status.state));
            },
            () => onState("unknown")
          );
        }
        """,
    )
}

internal fun MapLibreMap.cameraPosition(): MapCameraPosition {
    val center = getCenter()
    return MapCameraPosition(latitude = center.lat, longitude = center.longitude, zoom = getZoom())
}

/**
 * The zoom limits the map really has: MapLibre's own, and above its least zoom the level at which the world is
 * as high as the map, below which MapLibre does not zoom out (a tall window, the 512 px tiles of the map).
 */
internal fun MapLibreMap.zoomLimits(): MapZoomLimits {
    val worldFloor = log2(mapContainerHeight(this) / MAP_TILE_SIZE_PX)
    return MapZoomLimits(min = maxOf(mapMinZoom(this), worldFloor), max = mapMaxZoom(this))
}

/** Whether the map still eases to the end of a step; with reduced motion MapLibre jumps there at once. */
internal fun MapLibreMap.isEasing(): Boolean = mapIsEasing(this)

/** Ends what moves the map, with a "moveend" where it is then. */
internal fun stopMap(map: MapLibreMap) {
    js("map.stop()")
}

private fun mapMinZoom(map: MapLibreMap): Double = js("map.getMinZoom()")

private fun mapMaxZoom(map: MapLibreMap): Double = js("map.getMaxZoom()")

private fun mapContainerHeight(map: MapLibreMap): Double = js("map.getContainer().clientHeight")

private fun mapIsEasing(map: MapLibreMap): Boolean = js("map.isEasing()")

private const val MAP_TILE_SIZE_PX = 512.0
