package com.cloudbasepredictor.web.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
 * The rules for a map beside the forecast, until this leaves the composition or [key] changes: then nothing waits on.
 * So it belongs where the forecast is, not in a map that can close before it.
 */
@Composable
internal fun rememberWebRestingMapLoader(
    loads: ForecastMapLoads,
    onLocationChanged: (PlaceLocation) -> Unit,
    key: Any? = Unit,
): RestingMapLoader {
    val scope = rememberCoroutineScope()
    val lifecycle by rememberUpdatedState(LocalLifecycleOwner.current.lifecycle)
    val currentOnLocationChanged by rememberUpdatedState(onLocationChanged)
    val loader = remember(loads, key) {
        val callbacks = RestingMapCallbacks(
            onLoad = { currentOnLocationChanged(PlaceLocation(it.latitude, it.longitude)) },
            // A hidden tab makes no requests.
            awaitShown = { lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) } },
        )
        RestingMapLoader(loads, scope, callbacks)
    }
    DisposableEffect(loader) { onDispose { loader.cancel() } }
    return loader
}
