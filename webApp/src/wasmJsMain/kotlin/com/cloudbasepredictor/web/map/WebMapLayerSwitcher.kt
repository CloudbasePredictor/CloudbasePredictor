@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.web.i18n.WebStrings
import com.cloudbasepredictor.web.i18n.mapLayerLabel
import kotlinx.browser.document
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLDivElement
import org.w3c.dom.Node

/**
 * One button among the map buttons at the bottom right with a menu of the layers, which opens beside
 * it, as on Android. The menu names the layers alike with the settings and the Android app.
 */
internal class WebMapLayerSwitcher(strings: WebStrings, onLayerSelected: (MapLayerPreference) -> Unit) {
    private val layers = MapLayerPreference.entries
    private val menuButton: HTMLButtonElement = domButton("", "cloudbase-map-layer-menu-button") {
        setMenuOpen(!isMenuOpen)
    }.apply {
        title = strings.mapLayerTitle
        setAttribute("aria-label", strings.mapLayerTitle)
        setAttribute("aria-haspopup", "menu")
        setAttribute("aria-expanded", "false")
        innerHTML = """<svg viewBox="0 0 24 24" width="24" height="24" aria-hidden="true">""" +
            """<path d="$LAYERS_ICON_PATH"/></svg>"""
    }
    private val options = layers.associateWith { layer ->
        domButton(strings.mapLayerLabel(layer), "cloudbase-map-layer-option") {
            setMenuOpen(false)
            onLayerSelected(layer)
            menuButton.focus()
        }.apply { setAttribute("role", "menuitemradio") }
    }
    private val menu = (document.createElement("div") as HTMLDivElement).apply {
        className = "cloudbase-map-layer-menu"
        setAttribute("role", "menu")
        setAttribute("aria-label", strings.mapLayerTitle)
        style.display = "none"
        options.values.forEach { appendChild(it) }
    }
    private var isMenuOpen = false

    /** Puts the button and its menu into [group]; a press anywhere else on [host] closes the menu. */
    fun addTo(group: HTMLDivElement, host: HTMLDivElement) {
        (document.createElement("div") as HTMLDivElement).apply {
            className = "cloudbase-map-layer-anchor"
            appendChild(menuButton)
            appendChild(menu)
        }.also(group::appendChild)
        // Like the menu of the Android app.
        host.addEventListener("pointerdown", { event ->
            val target = event.target as? Node
            if (isMenuOpen && target != null && !isInMenu(target)) setMenuOpen(false)
        })
    }

    fun show(selected: MapLayerPreference) {
        options.forEach { (layer, option) ->
            option.className = "cloudbase-map-layer-option" + if (layer == selected) " active" else ""
            option.setAttribute("aria-checked", (layer == selected).toString())
        }
    }

    /** Escape: closes the menu if it is open and gives the focus back to its button; false if it was closed. */
    fun closeMenu(): Boolean {
        if (!isMenuOpen) return false
        setMenuOpen(false)
        menuButton.focus()
        return true
    }

    private fun isInMenu(node: Node): Boolean = menu.contains(node) || menuButton.contains(node)

    private fun setMenuOpen(open: Boolean) {
        isMenuOpen = open
        menu.style.display = if (open) "flex" else "none"
        menuButton.setAttribute("aria-expanded", open.toString())
        if (open) options.values.firstOrNull { it.getAttribute("aria-checked") == "true" }?.focus()
    }
}

private const val LAYERS_ICON_PATH =
    "M11.99 18.54l-7.37-5.73L3 14.07l9 7 9-7-1.63-1.27-7.38 5.74zM12 16l7.36-5.73L21 9l-9-7-9 7 1.63 1.27L12 16z"
