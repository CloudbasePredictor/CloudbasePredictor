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
 * A button for each layer where they fit, or one button with a menu of them where the row does not
 * fit, which depends on the width of the map and on the language. Both name the layers alike, as the
 * settings and the Android app do.
 */
internal class WebMapLayerSwitcher(strings: WebStrings, onLayerSelected: (MapLayerPreference) -> Unit) {
    private val layers = MapLayerPreference.entries
    private val buttons = layers.associateWith { layer ->
        domButton(strings.mapLayerLabel(layer), "cloudbase-map-layer-button") { onLayerSelected(layer) }
    }
    private val toolbar = (document.createElement("div") as HTMLDivElement).apply {
        className = "cloudbase-map-layer-toolbar"
        setAttribute("role", "group")
        setAttribute("aria-label", strings.mapLayerTitle)
        buttons.values.forEach { appendChild(it) }
    }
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
        addEventListener("keydown", { event ->
            if (isEscapeKey(event)) {
                event.preventDefault()
                setMenuOpen(false)
                menuButton.focus()
            }
        })
    }
    private var isMenuOpen = false
    private var host: HTMLDivElement? = null
    private var resizeObserver: WebResizeObserver? = null

    fun addTo(host: HTMLDivElement) {
        this.host = host
        host.appendChild(toolbar)
        host.appendChild(menuButton)
        host.appendChild(menu)
        resizeObserver = createResizeObserver { fit() }.also { it.observe(host) }
        // A press anywhere else on the map closes the menu, like the menu of the Android app.
        host.addEventListener("pointerdown", { event ->
            val target = event.target as? Node
            if (isMenuOpen && target != null && !isInMenu(target)) setMenuOpen(false)
        })
    }

    fun release() {
        resizeObserver?.disconnect()
        resizeObserver = null
        host = null
    }

    fun show(selected: MapLayerPreference) {
        buttons.forEach { (layer, button) ->
            button.className = "cloudbase-map-layer-button" + if (layer == selected) " active" else ""
            button.setAttribute("aria-pressed", (layer == selected).toString())
        }
        options.forEach { (layer, option) ->
            option.className = "cloudbase-map-layer-option" + if (layer == selected) " active" else ""
            option.setAttribute("aria-checked", (layer == selected).toString())
        }
        // The classes of the map, which [show] follows, change the room of the row.
        fit()
    }

    /**
     * Shows the row while every button fits, and the menu otherwise. The row is measured with the
     * compact class taken off; the change and the measurement happen before the next paint.
     */
    private fun fit() {
        val classes = host?.classList ?: return
        classes.remove(COMPACT_CLASS)
        val isCompact = toolbar.scrollWidth > toolbar.clientWidth || toolbar.clientWidth == 0
        if (isCompact) {
            classes.add(COMPACT_CLASS)
        } else if (isMenuOpen) {
            setMenuOpen(false)
        }
    }

    private fun isInMenu(node: Node): Boolean = menu.contains(node) || menuButton.contains(node)

    private fun setMenuOpen(open: Boolean) {
        isMenuOpen = open
        menu.style.display = if (open) "flex" else "none"
        menuButton.setAttribute("aria-expanded", open.toString())
        if (open) options.values.firstOrNull { it.getAttribute("aria-checked") == "true" }?.focus()
    }
}

/** Set on the map while the layers are a menu. */
internal const val COMPACT_CLASS = "cloudbase-map-layers-compact"

private const val LAYERS_ICON_PATH =
    "M11.99 18.54l-7.37-5.73L3 14.07l9 7 9-7-1.63-1.27-7.38 5.74zM12 16l7.36-5.73L21 9l-9-7-9 7 1.63 1.27L12 16z"
