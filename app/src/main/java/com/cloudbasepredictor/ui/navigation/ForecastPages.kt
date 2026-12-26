@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.navigation.NavBackStackEntry
import com.cloudbasepredictor.ui.panes.ForecastMapLoads

/** The forecasts, which keep their state while they move from a page to a pane and back. */
internal class ForecastPages(
    val mapLoads: ForecastMapLoads,
    private val newForecast: () -> @Composable (ForecastDestinationState) -> Unit,
) {
    /** The forecast on the screen loads: the map beside it shows that. */
    var isLoading by mutableStateOf(false)

    private val forecasts = mutableMapOf<String, @Composable (ForecastDestinationState) -> Unit>()

    @Composable
    fun Page(entry: NavBackStackEntry, state: ForecastDestinationState) {
        forecasts.getOrPut(entry.id, newForecast)(state)
    }
}

@Composable
internal fun rememberForecastPages(
    mapLoads: ForecastMapLoads,
    forecast: @Composable (ForecastDestinationState) -> Unit,
): ForecastPages {
    val currentForecast by rememberUpdatedState(forecast)
    return remember(mapLoads) { ForecastPages(mapLoads) { movableContentOf { state -> currentForecast(state) } } }
}
