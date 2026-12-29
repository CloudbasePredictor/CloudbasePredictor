@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.model.SavedPlace
import kotlin.js.JsAny
import kotlin.js.Promise
import kotlinx.browser.document
import org.w3c.dom.HTMLDivElement
import org.w3c.dom.HTMLElement

internal enum class WebForecastMapPoint(val cssClass: String) {
    FAVORITE("favorite"),
    SELECTED("selected"),
}

/**
 * Thin bridge that lets the forecast map panel reuse the map module's internal MapLibre interop
 * (lazy bundle load, map creation, styling) without leaking every low-level `js(...)` helper.
 */
internal object WebForecastPanelInterop {
    fun loadBundle(): Promise<JsAny> = loadMapLibreBundle()

    fun createMap(
        module: JsAny,
        host: HTMLDivElement,
        camera: MapCameraPosition,
        layer: MapLayerPreference,
    ): MapLibreMap = createMapLibreMap(
        module = module,
        options = mapOptions(
            container = host,
            style = styleFor(layer),
            longitude = camera.longitude,
            latitude = camera.latitude,
            zoom = camera.zoom,
        ),
    )

    fun observeResize(host: HTMLDivElement, onResize: () -> Unit): WebResizeObserver =
        createResizeObserver { onResize() }.also { observer -> observer.observe(host) }

    fun applyStyle(map: MapLibreMap, layer: MapLayerPreference) {
        map.setStyle(styleFor(layer))
    }

    fun flyTo(map: MapLibreMap, longitude: Double, latitude: Double, zoom: Double = map.getZoom()) {
        map.flyTo(flyToOptions(longitude = longitude, latitude = latitude, zoom = zoom))
    }

    /** Adds a dot, that of a favorite with its name below it; the map stays draggable through both. */
    fun addPoint(module: JsAny, map: MapLibreMap, kind: WebForecastMapPoint, place: SavedPlace): MapLibreMarker {
        val dot = (document.createElement("div") as HTMLDivElement).apply {
            className = "cloudbase-panel-point ${kind.cssClass}"
            // Without a name of its own MapLibre calls each of them "Map marker".
            setAttribute("aria-label", place.name)
            if (kind == WebForecastMapPoint.FAVORITE) {
                appendChild(
                    (document.createElement("span") as HTMLElement).apply {
                        className = "cloudbase-panel-point-label"
                        textContent = place.name
                    },
                )
            }
        }
        return createMapLibreMarker(module, elementMarkerOptions(dot))
            .setLngLat(lngLat(place.longitude, place.latitude))
            .addTo(map)
    }

    private fun styleFor(layer: MapLayerPreference): JsAny =
        when (val style = buildWebMapStyle(layer, yesterdayUtcDate())) {
            is WebMapStyle.Url -> styleValue(style.value, isJson = false)
            is WebMapStyle.Raster -> styleValue(style.toMapLibreJson(), isJson = true)
        }
}
