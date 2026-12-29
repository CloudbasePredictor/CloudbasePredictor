package com.cloudbasepredictor.web

import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.panes.MainNavigationItem
import com.cloudbasepredictor.ui.panes.PanePreferences
import com.cloudbasepredictor.ui.panes.VisiblePanes
import com.cloudbasepredictor.ui.panes.WindowLayout
import com.cloudbasepredictor.ui.panes.canClose
import com.cloudbasepredictor.ui.panes.page
import com.cloudbasepredictor.ui.panes.visiblePanes

/**
 * Moves between the pages and the panes of a window with [layout]. The address says whether the forecast
 * is open: `#/forecast` can have the map beside it, `#/map` is the map alone. So a link shows what it
 * names on every screen, and Back brings a closed forecast back.
 */
internal class WebPaneNavigation(
    val layout: WindowLayout,
    private val panes: PanePreferences,
    val route: WebRouteState,
    val onNavigate: (WebRouteState) -> Unit,
    /** Like [onNavigate], for the places on the way of a map that the user moves. */
    private val onMapMove: (WebRouteState) -> Unit,
    /** The user opened the forecast of a place, also of the one that is shown. */
    private val onPlaceOpened: () -> Unit,
) {
    private val isForecastPage = route.destination == WebDestination.Forecast

    /** For the pages of the forecast and the map. */
    val visiblePanes: VisiblePanes
        get() = layout.visiblePanes(
            isForecastOpen = isForecastPage,
            isMapOpen = panes.isMapOpen(layout),
            hasPlace = route.location != null,
        )

    /** The one pane, or page, that the rail highlights. */
    val selectedItems: Set<MainNavigationItem>
        get() = when (route.destination) {
            WebDestination.Map, WebDestination.Forecast -> setOf(visiblePanes.page(hasPlace = route.location != null))
            // About is a part of the settings.
            WebDestination.Settings, WebDestination.About -> setOf(MainNavigationItem.SETTINGS)
        }

    /**
     * Whether [pane] has a close button. Unlike on Android, the forecast beside the map closes too, as Back
     * does: a browser window has no other way to the map alone.
     */
    fun canClose(pane: MainNavigationItem): Boolean = visiblePanes.canClose(pane, hasPlace = route.location != null) ||
        (pane == MainNavigationItem.FORECAST && visiblePanes.areBoth)

    fun open(destination: WebDestination) {
        if (destination != route.destination) onNavigate(route.copy(destination = destination))
    }

    fun openMap() {
        val isForecastShown = isForecastPage || !isPanePage && panes.isForecastOpen && canShowForecast
        val staysOpen = panes.showMap(layout, isForecastShown)
        open(if (staysOpen) WebDestination.Forecast else WebDestination.Map)
    }

    /** Opens the forecast of [location] or the last one, on [day] when there is one; otherwise on the day it shows. */
    fun openForecast(location: PlaceLocation? = null, day: WebForecastDay? = null) {
        if (location != null) onPlaceOpened()
        panes.showForecast(layout, isMapShown = isPanePage && visiblePanes.map)
        // A place opened from another page shows the hour chosen for it, not that of the link that opened the page.
        val from = if (isForecastPage || location == null) route else route.copy(hour = null)
        val shown = (location?.let(from::movedTo) ?: from).copy(destination = WebDestination.Forecast)
        val next = if (day == null) shown else shown.copy(dayIndex = day.index, selectedDate = day.date)
        if (next != route) onNavigate(next)
    }

    /** The forecast beside the map follows its center. */
    fun followMap(location: PlaceLocation) = onMapMove(route.movedTo(location))

    fun closeForecast() = open(WebDestination.Map)

    fun closeMap() = panes.setMapOpen(layout, false)

    /** The address decides; this keeps its answer for the settings, which have another address, and for a restart. */
    fun rememberForecastPane() {
        if (isPanePage && layout.arrangement != null && canShowForecast) panes.isForecastOpen = isForecastPage
    }

    /** Without a place a short window shows only the map, whatever the user wants to see. */
    private val canShowForecast: Boolean
        get() = layout.visiblePanes(isForecastOpen = true, isMapOpen = true, hasPlace = route.location != null).forecast

    private val isPanePage: Boolean get() = isForecastPage || route.destination == WebDestination.Map
}

/** A start without an address opens the forecast as well, where it was open beside the map. */
internal fun startRoute(
    route: WebRouteState,
    fragment: String,
    layout: WindowLayout,
    panes: PanePreferences,
): WebRouteState {
    val isBareStart = fragment.trim('#', '/').isEmpty()
    val hasRoom = layout.arrangement != null && !layout.isShort
    return if (isBareStart && hasRoom && panes.isForecastOpen) {
        route.copy(destination = WebDestination.Forecast)
    } else {
        route
    }
}

/** The [index]th day of the forecast from today, on the calendar date [date] (yyyy-MM-dd). */
internal class WebForecastDay(
    val index: Int,
    /**
     * Also for the today of the browser: at the place it can still be yesterday. Where it is the first day, the
     * address drops it once the forecast is there, see [WebRouteState.withSelectedDate].
     */
    val date: String,
)
