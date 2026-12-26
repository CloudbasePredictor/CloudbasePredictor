@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.components

import android.content.Context
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import com.cloudbasepredictor.ui.panes.ForecastMapTimerDisc
import com.cloudbasepredictor.ui.panes.ForecastMapTimerStrings
import com.cloudbasepredictor.ui.panes.ForecastMapWait
import com.cloudbasepredictor.ui.panes.RestingMapCallbacks
import com.cloudbasepredictor.ui.panes.RestingMapLoader
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

/** A map that the forecast follows, and what the timer on it needs. */
internal class FollowedMap(val loader: RestingMapLoader, wait: State<ForecastMapWait?>) {
    val wait: ForecastMapWait? by wait
}

/** The rules for a map beside the forecast, until it leaves the screen or [key] changes: then nothing waits on. */
@Composable
internal fun rememberFollowedMap(
    loads: ForecastMapLoads,
    onLoad: (ForecastMapLocation) -> Unit,
    onTooClose: () -> Unit = {},
    key: Any? = Unit,
): FollowedMap {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    val resources by rememberUpdatedState(LocalResources.current)
    val lifecycle by rememberUpdatedState(LocalLifecycleOwner.current.lifecycle)
    val currentOnLoad by rememberUpdatedState(onLoad)
    val currentOnTooClose by rememberUpdatedState(onTooClose)
    val map = remember(loads, key) {
        val wait = mutableStateOf<ForecastMapWait?>(null)
        val callbacks = RestingMapCallbacks(
            onWaitChanged = { wait.value = it },
            onTooClose = {
                val message = resources.getString(
                    R.string.forecast_map_update_too_close,
                    FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS.roundToInt(),
                )
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                currentOnTooClose()
            },
            onLoad = { currentOnLoad(it) },
            // Not while another page comes over the forecast either.
            awaitShown = { lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) } },
        )
        FollowedMap(RestingMapLoader(loads, scope, callbacks), wait)
    }
    DisposableEffect(map) { onDispose { map.loader.cancel() } }
    return map
}

/** The timer of [map] in the texts of the app; keep it in the composition, see [ForecastMapTimerDisc]. */
@Composable
internal fun ForecastMapTimer(map: FollowedMap, isLoading: Boolean, modifier: Modifier = Modifier) {
    ForecastMapTimer(wait = map.wait, isLoading = isLoading, modifier = modifier)
}

@Composable
internal fun ForecastMapTimer(wait: ForecastMapWait?, isLoading: Boolean, modifier: Modifier = Modifier) {
    val resources = LocalResources.current
    val strings = remember(resources, LocalConfiguration.current) {
        ForecastMapTimerStrings(
            waiting = { resources.getQuantityString(R.plurals.forecast_map_updates_in_seconds, it, it) },
            loading = resources.getString(R.string.loading_forecast),
        )
    }
    ForecastMapTimerDisc(
        wait = wait,
        isLoading = isLoading,
        strings = strings,
        isMotionReduced = isMotionReduced(),
        modifier = modifier.testTag(MapTestTags.FORECAST_TIMER),
    )
}

/** The user turned animations off in the system settings; read again when the app comes back from there. */
@Composable
private fun isMotionReduced(): Boolean {
    val context = LocalContext.current
    var isReduced by remember { mutableStateOf(context.hasAnimationsOff()) }
    LifecycleResumeEffect(context) {
        isReduced = context.hasAnimationsOff()
        onPauseOrDispose {}
    }
    return isReduced
}

private fun Context.hasAnimationsOff(): Boolean =
    Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

@Preview(showBackground = true)
@Composable
private fun ForecastMapTimerPreview() {
    CloudbasePredictorTheme { ForecastMapTimer(wait = PreviewData.forecastMapWait, isLoading = false) }
}
