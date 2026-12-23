package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.data.map.MapLayerPreference
import kotlinx.browser.document
import org.w3c.dom.HTMLDivElement
import org.w3c.dom.HTMLSelectElement

/**
 * A button for each layer, or one list of them: styles.css shows the list where a narrow map has no
 * room for all buttons beside its close button.
 */
internal class WebMapLayerSwitcher(label: String, onLayerSelected: (MapLayerPreference) -> Unit) {
    private val layers = MapLayerPreference.entries
    private val buttons = layers.associateWith { layer ->
        domButton(layer.label, "cloudbase-map-layer-button") { onLayerSelected(layer) }
    }
    private val toolbar = (document.createElement("div") as HTMLDivElement).apply {
        className = "cloudbase-map-layer-toolbar"
        setAttribute("role", "group")
        setAttribute("aria-label", label)
        buttons.values.forEach { appendChild(it) }
    }
    private val list = (document.createElement("select") as HTMLSelectElement).apply {
        className = "cloudbase-map-layer-select"
        setAttribute("aria-label", label)
        layers.forEach { layer ->
            appendChild(document.createElement("option").apply { textContent = layer.label })
        }
        addEventListener("change", { layers.getOrNull(selectedIndex)?.let(onLayerSelected) })
    }

    fun addTo(host: HTMLDivElement) {
        host.appendChild(toolbar)
        host.appendChild(list)
    }

    fun show(selected: MapLayerPreference) {
        buttons.forEach { (layer, button) ->
            button.className = "cloudbase-map-layer-button" + if (layer == selected) " active" else ""
            button.setAttribute("aria-pressed", (layer == selected).toString())
        }
        list.selectedIndex = layers.indexOf(selected)
    }
}
