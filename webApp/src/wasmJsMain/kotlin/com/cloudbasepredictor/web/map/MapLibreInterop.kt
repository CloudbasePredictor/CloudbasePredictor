@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
// Detekt cannot see parameters referenced from Kotlin/Wasm js(...) bodies.
@file:Suppress("UnusedParameter")

package com.cloudbasepredictor.web.map

import kotlin.js.JsAny
import kotlin.js.Promise
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement

internal external interface MapLibreMap : JsAny {
    fun on(type: String, listener: (JsAny) -> Unit): MapLibreSubscription
    fun setStyle(style: JsAny): MapLibreMap
    fun flyTo(options: JsAny): MapLibreMap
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

internal external interface MapLibreLngLat : JsAny {
    val lng: Double
    val lat: Double
}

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

// Reads a DOM KeyboardEvent's `key` across the wasmJs interop boundary without an external cast.
internal fun isEscapeKey(event: JsAny): Boolean = js("event.key === 'Escape'")

internal fun eventLongitude(event: JsAny): Double = js("event.lngLat.lng")

internal fun eventLatitude(event: JsAny): Double = js("event.lngLat.lat")

internal fun createResizeObserver(callback: (JsAny) -> Unit): WebResizeObserver =
    js("new ResizeObserver(callback)")

internal fun yesterdayUtcDate(): String =
    js("new Date(Date.now() - 86400000).toISOString().slice(0, 10)")

internal fun requestBrowserLocation(): Promise<JsAny> = js(
    """
    new Promise((resolve, reject) => {
      if (!globalThis.navigator || !navigator.geolocation) {
        reject(new Error("Geolocation is unavailable in this browser."));
        return;
      }
      navigator.geolocation.getCurrentPosition(resolve, reject, {
        enableHighAccuracy: true,
        timeout: 10000,
        maximumAge: 60000
      });
    })
    """,
)

internal fun positionLatitude(position: JsAny): Double = js("position.coords.latitude")

internal fun positionLongitude(position: JsAny): Double = js("position.coords.longitude")
