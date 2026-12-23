package com.cloudbasepredictor.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.navigation.NavBackStackEntry

/** The map and the forecast, which keep their state while they move from a page to a pane and back. */
internal class Pages(
    val map: @Composable (MapDestinationState) -> Unit,
    private val newForecast: () -> @Composable (ForecastDestinationState) -> Unit,
) {
    private val forecasts = mutableMapOf<String, @Composable (ForecastDestinationState) -> Unit>()

    @Composable
    fun forecast(entry: NavBackStackEntry, state: ForecastDestinationState) {
        forecasts.getOrPut(entry.id, newForecast)(state)
    }
}

@Composable
internal fun rememberPages(
    map: @Composable (MapDestinationState) -> Unit,
    forecast: @Composable (ForecastDestinationState) -> Unit,
): Pages {
    val currentMap by rememberUpdatedState(map)
    val currentForecast by rememberUpdatedState(forecast)
    return remember {
        Pages(
            map = movableContentOf { state -> currentMap(state) },
            newForecast = { movableContentOf { state -> currentForecast(state) } },
        )
    }
}
