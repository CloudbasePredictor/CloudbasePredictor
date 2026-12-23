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

/** Survives the restart of the app with the back stack. */
internal fun NavBackStackEntry.moveForecastTo(location: PlaceLocation) {
    savedStateHandle[MOVED_LOCATION_KEY] = arrayListOf(location.toRouteValue(), location.name)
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

internal fun NavHostController.replaceCurrentForecastLocation(placeLocation: PlaceLocation) {
    val currentRoute = currentBackStackEntry?.destination?.route
    val routeToReplace = currentRoute?.takeIf { route ->
        route == TopLevelDestination.Forecast.route ||
            route == TopLevelDestination.LEGACY_FORECAST_ROUTE
    }
    navigate(TopLevelDestination.forecastRoute(placeLocation)) {
        launchSingleTop = true
        if (routeToReplace != null) {
            popUpTo(routeToReplace) {
                inclusive = true
            }
        }
    }
}

private const val MOVED_LOCATION_KEY = "moved_location"
