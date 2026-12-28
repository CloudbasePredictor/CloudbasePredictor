package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import com.cloudbasepredictor.model.ForecastMode

/**
 * The places whose thermals the forecast screen already called calculated without the surrounding terrain: said once,
 * and again only after the heights had come. Kept as long as the app runs, longer than the screen.
 */
class TerrainMessages {
    private val toldPlaceIds = mutableSetOf<String>()

    /** True when it has to be said now. */
    internal fun tell(placeId: String): Boolean = toldPlaceIds.add(placeId)

    internal fun forget(placeId: String) {
        toldPlaceIds.remove(placeId)
    }
}

/** Shows the message once the thermic chart is on screen with its mark, and takes it away with the mark. */
@Suppress("FunctionNaming")
@Composable
internal fun TerrainMessage(uiState: ForecastReadyUiState, messages: TerrainMessages, show: suspend () -> Unit) {
    val placeId = uiState.selectedPlace?.id ?: return
    val isMarked = uiState.selectedForecastMode == ForecastMode.THERMIC && uiState.lacksTerrainInThermals
    val currentShow by rememberUpdatedState(show)
    LaunchedEffect(messages, placeId, isMarked, uiState.isTerrainMissing) {
        if (!uiState.isTerrainMissing) messages.forget(placeId)
        if (isMarked) {
            // The state is there before its chart; Android presents a frame while the next ones are prepared.
            repeat(FRAMES_UNTIL_SEEN) { withFrameNanos {} }
            if (messages.tell(placeId)) currentShow()
        }
    }
}

private const val FRAMES_UNTIL_SEEN = 3
