package com.cloudbasepredictor.web.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import com.cloudbasepredictor.ui.panes.RestingMapCallbacks
import com.cloudbasepredictor.ui.panes.RestingMapLoader
import kotlinx.coroutines.flow.first

/**
 * The rules for the maps beside a forecast, until this leaves the composition or [forecastKey] changes: then nothing
 * waits on. So it belongs where the forecast is, not in a map that can close before it.
 */
@Composable
internal fun rememberWebRestingMapLoader(
    loads: ForecastMapLoads = remember { ForecastMapLoads() },
    forecastKey: Any? = Unit,
    onLocationChanged: (PlaceLocation) -> Unit = {},
): RestingMapLoader = key(loads, forecastKey) {
    val scope = rememberCoroutineScope()
    val lifecycle by rememberUpdatedState(LocalLifecycleOwner.current.lifecycle)
    val currentOnLocationChanged by rememberUpdatedState(onLocationChanged)
    remember {
        val callbacks = RestingMapCallbacks(
            onLoad = { currentOnLocationChanged(PlaceLocation(it.latitude, it.longitude)) },
            // A hidden tab makes no requests.
            awaitShown = { lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) } },
        )
        RestingMapLoader(loads, scope, callbacks)
    }
}
