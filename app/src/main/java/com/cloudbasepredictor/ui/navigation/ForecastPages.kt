@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.navigation.NavBackStackEntry

/** The forecasts, which keep their state while they move from a page to a pane and back. */
internal class ForecastPages(
    private val newForecast: () -> @Composable (ForecastDestinationState) -> Unit,
) {
    private val forecasts = mutableMapOf<String, @Composable (ForecastDestinationState) -> Unit>()

    @Composable
    fun Page(entry: NavBackStackEntry, state: ForecastDestinationState) {
        forecasts.getOrPut(entry.id, newForecast)(state)
    }
}

@Composable
internal fun rememberForecastPages(forecast: @Composable (ForecastDestinationState) -> Unit): ForecastPages {
    val currentForecast by rememberUpdatedState(forecast)
    return remember { ForecastPages { movableContentOf { state -> currentForecast(state) } } }
}
