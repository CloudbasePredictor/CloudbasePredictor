package com.cloudbasepredictor.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.cloudbasepredictor.model.PlaceLocation
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/** The place of this forecast: the one it was opened with, or where the map has moved it since. */
@Composable
internal fun NavBackStackEntry.forecastLocation(): PlaceLocation? {
    val moved by remember(this) { savedStateHandle.getStateFlow<ArrayList<String?>?>(MOVED_LOCATION_KEY, null) }
        .collectAsState()
    return remember(this, moved) {
        moved?.let { (value, name) -> value?.let(PlaceLocation::fromRouteValue)?.copy(name = name) }
            ?: placeLocationArgument()
    }
}

/** Survives the restart of the app with the back stack; [date] (yyyy-MM-dd) also selects that day. */
internal fun NavBackStackEntry.moveForecastTo(location: PlaceLocation, date: String? = null) {
    savedStateHandle[MOVED_LOCATION_KEY] = arrayListOf(location.toRouteValue(), location.name)
    if (date != null) savedStateHandle[REQUESTED_DATE_KEY] = date
}

/**
 * The day (yyyy-MM-dd) that this forecast was asked to show, by its route or by [moveForecastTo], until
 * [forecastDateShown] says that it shows it. The day the user picks after that stays, also after a restart.
 */
@Composable
internal fun NavBackStackEntry.requestedForecastDate(): String? {
    val requested by remember(this) {
        if (!savedStateHandle.contains(REQUESTED_DATE_KEY)) {
            savedStateHandle[REQUESTED_DATE_KEY] = arguments?.getString(TopLevelDestination.FORECAST_DATE_ARGUMENT)
        }
        savedStateHandle.getStateFlow<String?>(REQUESTED_DATE_KEY, null)
    }.collectAsState()
    return requested
}

internal fun NavBackStackEntry.forecastDateShown() {
    savedStateHandle[REQUESTED_DATE_KEY] = null
}

private fun NavBackStackEntry.placeLocationArgument(): PlaceLocation? {
    val location = arguments
        ?.getString(TopLevelDestination.FORECAST_PLACE_LOCATION_ARGUMENT)
        ?.let(PlaceLocation::fromRouteValue)
        ?: return null
    val placeName = arguments
        ?.getString(TopLevelDestination.FORECAST_PLACE_NAME_ARGUMENT)
        ?.decodeRouteQueryValue()
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    return location.copy(name = placeName)
}

private fun String.decodeRouteQueryValue(): String {
    return runCatching {
        URLDecoder.decode(this, StandardCharsets.UTF_8.toString())
    }.getOrDefault(this)
}

internal fun NavHostController.openMapDestination() {
    val popped = popBackStack(
        route = TopLevelDestination.Map.route,
        inclusive = false,
    )
    if (!popped) {
        navigate(TopLevelDestination.Map.route) {
            launchSingleTop = true
            restoreState = true
        }
    }
}

internal fun NavHostController.openCleanMapDestination() {
    navigate(TopLevelDestination.Map.route) {
        popUpTo(TopLevelDestination.Map.route) {
            inclusive = false
            saveState = false
        }
        launchSingleTop = true
        restoreState = false
    }
}

/** Whether this forecast shows a place once, as one of a received link: the rail does not come back to it. */
@Composable
internal fun NavBackStackEntry.isOpenedOnce(): Boolean {
    val once by remember(this) { savedStateHandle.getStateFlow(OPENED_ONCE_KEY, false) }.collectAsState()
    return once
}

internal fun NavBackStackEntry.markOpenedOnce(once: Boolean) {
    savedStateHandle[OPENED_ONCE_KEY] = once
}

private const val MOVED_LOCATION_KEY = "moved_location"
private const val OPENED_ONCE_KEY = "opened_once"
private const val REQUESTED_DATE_KEY = "requested_date"
