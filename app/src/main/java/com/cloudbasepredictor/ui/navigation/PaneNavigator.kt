package com.cloudbasepredictor.ui.navigation

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.panes.MainNavigationItem
import com.cloudbasepredictor.ui.panes.PanePreferences
import com.cloudbasepredictor.ui.panes.VisiblePanes
import com.cloudbasepredictor.ui.panes.WindowLayout
import com.cloudbasepredictor.ui.panes.canClose
import com.cloudbasepredictor.ui.panes.page
import com.cloudbasepredictor.ui.panes.visiblePanes
import com.cloudbasepredictor.ui.panes.windowLayout

/**
 * Moves between the pages of the back stack and the panes of the window. The back stack is the same
 * for every window: the map, a forecast over it, the settings over both. Where the panes fit, the map
 * and the forecast on it are shown together, as far as [panes] says that they are open.
 */
internal class PaneNavigator(
    val layout: WindowLayout,
    val panes: PanePreferences,
    /** The place of the open forecast, also of a closed pane. */
    val place: PlaceLocation?,
    /** The forecast that was open last, for the way back to it. */
    private val lastPlace: PlaceLocation?,
    private val navController: NavHostController,
    private val context: Context,
    /** The user opened the forecast of a place, also of the one that is shown. */
    private val onPlaceOpened: () -> Unit,
) {
    private val topRoute = navController.currentBackStackEntry?.destination?.route

    /** The id of the entry on top of the back stack. */
    val topEntryId: String? = navController.currentBackStackEntry?.id
    val mapEntry: NavBackStackEntry? = navController.entryOf(TopLevelDestination.Map)
    val forecastEntry: NavBackStackEntry? = navController.entryOf(TopLevelDestination.Forecast)

    val hasPanes: Boolean get() = layout.arrangement != null
    val isForecastOnTop: Boolean = topRoute == TopLevelDestination.Forecast.route
    val isMapOnTop: Boolean = topRoute == TopLevelDestination.Map.route
    val isPanePageOnTop: Boolean = isForecastOnTop || isMapOnTop

    /** On the map, without a place yet: where the app starts. */
    val isAtStart: Boolean = topRoute == null || isMapOnTop

    /** For [hasPanes]. */
    val visiblePanes: VisiblePanes
        get() = layout.visiblePanes(
            isForecastOpen = panes.isForecastOpen,
            isMapOpen = panes.isMapOpen(layout),
            hasPlace = place != null,
        )

    /** The one pane, or page, that the rail highlights. */
    val selectedItems: Set<MainNavigationItem>
        get() = when {
            topRoute == null -> emptySet()
            // About is a part of the settings.
            !isPanePageOnTop -> setOf(MainNavigationItem.SETTINGS)
            !hasPanes -> setOf(if (isForecastOnTop) MainNavigationItem.FORECAST else MainNavigationItem.MAP)
            else -> setOf(visiblePanes.page(hasPlace = place != null))
        }

    /** Whether [pane] has a close button, for [hasPanes]. */
    fun canClose(pane: MainNavigationItem): Boolean = visiblePanes.canClose(pane, hasPlace = place != null)

    /** The map with the place of the open forecast; unlike Back, which leaves the map as it was. */
    fun openMap() {
        if (hasPanes) {
            leaveSettings()
            panes.showMap(layout, isForecastShown = visiblePanes.forecast)
        } else {
            navController.openMapDestination()
            // The panes mark the place of the forecast by themselves.
            if (place != null) navController.entryOf(TopLevelDestination.Map)?.showPlaceOnMap(place)
        }
    }

    /** Opens the forecast of [location], on the day [date] (yyyy-MM-dd) when there is one. */
    fun openForecast(location: PlaceLocation, date: String? = null) {
        onPlaceOpened()
        val isMapShown = isPanePageOnTop && visiblePanes.map
        leaveSettings()
        panes.isForecastOpen = true
        panes.showForecast(layout, isMapShown)
        val entry = navController.currentBackStackEntry
        when {
            entry?.destination?.route != TopLevelDestination.Forecast.route ->
                navController.navigate(TopLevelDestination.forecastRoute(location, date)) { launchSingleTop = true }
            // The open screen stays as it is and only loads the other place: the day and the map panel
            // stay, and Back leaves the forecast as before.
            else -> {
                entry.moveForecastTo(location, date)
                entry.markOpenedOnce(false)
            }
        }
    }

    /**
     * A forecast of its own over the page on top, which stays as it is for Back, and which the forecast of
     * the rail does not return to later. Gives the id of the entry under it.
     */
    fun openForecastOnce(location: PlaceLocation): String? {
        onPlaceOpened()
        val isMapShown = isPanePageOnTop && visiblePanes.map
        leaveSettings()
        panes.isForecastOpen = true
        panes.showForecast(layout, isMapShown)
        val under = navController.currentBackStackEntry?.id
        navController.navigate(TopLevelDestination.forecastRoute(location))
        navController.currentBackStackEntry?.markOpenedOnce(true)
        return under
    }

    /** The forecast of the rail: the open one, or the last one. */
    fun openForecast() {
        val location = place ?: lastPlace
        when {
            location != null && forecastEntry == null -> openForecast(location)
            !hasPanes && location == null -> askForPlace()
            else -> {
                val isMapShown = isPanePageOnTop && visiblePanes.map
                leaveSettings()
                panes.showForecast(layout, isMapShown)
                if (!visiblePanes.forecast) askForPlace()
            }
        }
    }

    fun openSettings() {
        if (navController.popBackStack(TopLevelDestination.Settings.route, inclusive = false)) return
        navController.navigate(TopLevelDestination.Settings.route) { launchSingleTop = true }
    }

    fun closeForecast() {
        panes.isForecastOpen = false
    }

    fun closeMap() = panes.setMapOpen(layout, false)

    private fun askForPlace() =
        Toast.makeText(context.applicationContext, R.string.forecast_choose_location, Toast.LENGTH_SHORT).show()

    private fun leaveSettings() {
        if (!isPanePageOnTop) navController.popBackStack(TopLevelDestination.Settings.route, inclusive = true)
    }
}

@Composable
internal fun rememberPaneNavigator(
    navController: NavHostController,
    panes: PanePreferences,
    onPlaceOpened: () -> Unit,
): PaneNavigator {
    val layout = currentWindowLayout()
    // Read, so that a change of the back stack gives a new navigator.
    val top by navController.currentBackStackEntryAsState()
    val forecastEntry = remember(top) { navController.entryOf(TopLevelDestination.Forecast) }
    val place = forecastEntry?.forecastLocation()
    val isOpenedOnce = forecastEntry?.isOpenedOnce() == true
    var lastRoute by rememberSaveable { mutableStateOf<List<String?>?>(null) }
    LaunchedEffect(place, isOpenedOnce) {
        if (place != null && !isOpenedOnce) lastRoute = listOf(place.toRouteValue(), place.name)
    }
    val context = LocalContext.current
    val currentOnPlaceOpened by rememberUpdatedState(onPlaceOpened)
    val navigator = remember(layout, panes, place, lastRoute, top, navController, context) {
        val lastPlace = lastRoute?.let { (value, name) ->
            value?.let(PlaceLocation::fromRouteValue)?.copy(name = name)
        }
        PaneNavigator(layout, panes, place, lastPlace, navController, context) { currentOnPlaceOpened() }
    }
    LaunchedEffect(navigator) {
        // The window became too small for both, and the forecast was closed: the map stays on the screen.
        if (!navigator.hasPanes && navigator.isForecastOnTop && !panes.isForecastOpen) {
            navController.openMapDestination()
        }
    }
    return navigator
}

/** The layout of the window without the parts at its sides that the system or a cutout takes. */
@Composable
private fun currentWindowLayout(): WindowLayout {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val size = LocalWindowInfo.current.containerSize
    val insets = WindowInsets.safeDrawing
    val width = size.width - insets.getLeft(density, direction) - insets.getRight(density, direction)
    return with(density) { windowLayout(width.toDp().value, size.height.toDp().value) }
}

private fun NavHostController.entryOf(destination: TopLevelDestination): NavBackStackEntry? =
    try {
        getBackStackEntry(destination.route)
    } catch (@Suppress("SwallowedException") _: IllegalArgumentException) {
        null
    } catch (@Suppress("SwallowedException") _: IllegalStateException) {
        // The first composition comes before the navigation graph.
        null
    }
