package com.cloudbasepredictor.web.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import com.cloudbasepredictor.web.LocalWebOverlayState
import com.cloudbasepredictor.web.WebOverlayCornerRadius
import com.cloudbasepredictor.web.brightnessBehindOverlays
import com.cloudbasepredictor.web.htmlViewCutoutPath
import org.w3c.dom.HTMLElement

/**
 * What an HTML map must know about the Compose dialogs and messages over it. [cards] and [mapBounds] are
 * places in the app root, in CSS pixels; [modifier] measures the map and belongs on its view.
 */
internal data class WebMapOverlay(
    /** The number of open dialogs; one can ask a question over another. */
    val coverCount: Int,
    /** The border of the map is being dragged across it. */
    val isPassive: Boolean,
    val cards: List<Rect>,
    val mapBounds: Rect?,
    val modifier: Modifier,
)

@Composable
internal fun rememberWebMapOverlay(): WebMapOverlay {
    val density = LocalDensity.current.density
    var mapBounds by remember { mutableStateOf<Rect?>(null) }
    val state = LocalWebOverlayState.current
    return WebMapOverlay(
        coverCount = state.open.size,
        isPassive = state.isPaneBorderDragged,
        cards = state.open.mapNotNull { it.cardBounds } + listOfNotNull(state.messageBounds),
        mapBounds = mapBounds,
        modifier = Modifier.onGloballyPositioned { coordinates ->
            val bounds = coordinates.boundsInRoot()
            mapBounds = Rect(bounds.topLeft / density, bounds.size / density)
        },
    )
}

/**
 * Makes an HTML map step back behind an open Compose dialog: the map is dimmed like the rest of the
 * page, cut out where the dialog cards are, and passes every pointer event to the canvas below. A
 * message alone only cuts its place out. The pointer events, also those of Compose's wrapper around the
 * map, are in styles.css.
 */
internal fun WebMapOverlay.applyTo(host: HTMLElement) {
    host.classList.toggle(PASSIVE_CLASS, isPassive)
    if (coverCount == 0) {
        host.classList.remove(BEHIND_OVERLAY_CLASS)
        host.removeAttribute("inert")
        host.style.removeProperty("filter")
    } else {
        host.classList.add(BEHIND_OVERLAY_CLASS)
        host.setAttribute("inert", "")
        host.style.setProperty("filter", "brightness(${brightnessBehindOverlays(coverCount)})")
    }
    if (cards.isNotEmpty() && mapBounds != null) {
        val path = htmlViewCutoutPath(mapBounds, cards, WebOverlayCornerRadius.value)
        host.style.setProperty("clip-path", "path(evenodd, \"$path\")")
    } else if (coverCount == 0) {
        host.style.removeProperty("clip-path")
    }
}

private const val PASSIVE_CLASS = "cloudbase-map-passive"
private const val BEHIND_OVERLAY_CLASS = "cloudbase-map-behind-overlay"
