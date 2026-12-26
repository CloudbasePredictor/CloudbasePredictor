package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.web.focusAppCanvas
import kotlinx.browser.document
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.events.Event

internal fun domButton(
    label: String,
    cssClass: String,
    onClick: (Event) -> Unit,
): HTMLButtonElement {
    return (document.createElement("button") as HTMLButtonElement).apply {
        type = "button"
        className = cssClass
        textContent = label
        addEventListener("click", onClick)
    }
}

internal fun domIconButton(iconPath: String, label: String, cssClass: String, onClick: () -> Unit): HTMLButtonElement =
    domMapButton(iconPath, label, "cloudbase-map-navigation-button $cssClass", onClick)

/** A round button of the map that shows a Material icon, named by [label]. */
internal fun domMapButton(iconPath: String, label: String, cssClass: String, onClick: () -> Unit): HTMLButtonElement =
    domButton("", cssClass) { onClick() }.apply {
        title = label
        setAttribute("aria-label", label)
        innerHTML = """<svg viewBox="0 0 24 24" width="24" height="24" aria-hidden="true"><path d="$iconPath"/></svg>"""
    }

/** A labelled pill that leads to places; its label names it, also where a narrow map shows only the icon. */
internal fun domChip(iconPath: String, label: String, cssClass: String, onClick: () -> Unit): HTMLButtonElement =
    domButton("", "cloudbase-map-chip $cssClass") {
        onClick()
        // The chip opens a sheet of the app, which takes the keys from here on, Escape among them.
        focusAppCanvas()
    }.apply {
        innerHTML = """<svg viewBox="0 0 24 24" width="18" height="18" aria-hidden="true"><path d="$iconPath"/></svg>"""
        appendChild(document.createElement("span").apply { textContent = label })
        setAttribute("aria-label", label)
    }

/** Off, a button stays in the tab order and keeps the focus, says so to a screen reader and does nothing. */
internal fun HTMLButtonElement.markOff(isOff: Boolean) {
    val value = isOff.toString()
    if (getAttribute("aria-disabled") != value) setAttribute("aria-disabled", value)
}

internal fun domLink(label: String, href: String): HTMLAnchorElement {
    return (document.createElement("a") as HTMLAnchorElement).apply {
        textContent = label
        setAttribute("href", href)
        setAttribute("target", "_blank")
        setAttribute("rel", "noopener noreferrer")
    }
}

// Material icons, as in the header of the forecast and in the navigation rail.
internal const val STAR_ICON_PATH =
    "M12 17.27 18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z"
internal const val HISTORY_ICON_PATH =
    "M13 3a9 9 0 0 0-9 9H1l3.89 3.89.07.14L9 12H6a7 7 0 1 1 2.05 4.95l-1.42 1.42A8.95 8.95 0 0 0 13 21a9 9 0 0 0 " +
        "0-18zm-1 5v5l4.28 2.54.72-1.21-3.5-2.08V8H12z"
internal const val ZOOM_IN_ICON_PATH = "M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z"
internal const val ZOOM_OUT_ICON_PATH = "M19 13H5v-2h14v2z"
internal const val ADD_LOCATION_ICON_PATH =
    "M12 2C8.14 2 5 5.14 5 9c0 5.25 7 13 7 13s7-7.75 7-13c0-3.86-3.14-7-7-7zm4 8h-3v3h-2v-3H8V8h3V5h2v3h3v2z"
internal const val FLAG_ICON_PATH = "M14.4 6 14 4H5v17h2v-7h5.6l.4 2h7V6z"
internal const val CLOSE_ICON_PATH =
    "M19 6.41 17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z"
internal const val SETTINGS_ICON_PATH =
    "M19.43 12.98c.04-.32.07-.64.07-.98s-.03-.66-.07-.98l2.11-1.65c.19-.15.24-.42.12-.64l-2-3.46c-.12-.22-.39" +
        "-.3-.61-.22l-2.49 1c-.52-.4-1.08-.73-1.69-.98l-.38-2.65A.49.49 0 0 0 14 2h-4c-.25 0-.46.18-.49.42l-.38" +
        " 2.65c-.61.25-1.17.59-1.69.98l-2.49-1c-.23-.09-.49 0-.61.22l-2 3.46c-.13.22-.07.49.12.64l2.11 1.65c-.04" +
        ".32-.07.65-.07.98s.03.66.07.98l-2.11 1.65c-.19.15-.24.42-.12.64l2 3.46c.12.22.39.3.61.22l2.49-1c.52.4" +
        " 1.08.73 1.69.98l.38 2.65c.03.24.24.42.49.42h4c.25 0 .46-.18.49-.42l.38-2.65c.61-.25 1.17-.59 1.69-.98l" +
        "2.49 1c.23.09.49 0 .61-.22l2-3.46c.12-.22.07-.49-.12-.64zM12 15.5a3.5 3.5 0 1 1 0-7 3.5 3.5 0 0 1 0 7z"
