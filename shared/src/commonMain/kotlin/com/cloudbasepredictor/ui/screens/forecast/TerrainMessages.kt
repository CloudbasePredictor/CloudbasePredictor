package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import com.cloudbasepredictor.model.ForecastMode
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update

/**
 * Decides when the forecast screen says that the thermals are calculated without the surrounding terrain: once for a
 * place, and again only after its heights had come. Kept as long as the app runs, longer than the screen.
 */
class TerrainMessages {
    private val toldPlaces = MutableStateFlow<Set<String>>(emptySet())

    /**
     * For the [states] of the screen: true when the message has to be shown now, false when it has to go.
     * [markedPlaceIds] is what [ReportMarkedChart] reports: a state is there before its chart is drawn.
     */
    fun of(states: Flow<ForecastUiState>, markedPlaceIds: Flow<String?>): Flow<Boolean> = states
        .onEach { state ->
            val place = state.selectedPlace
            if (state is ForecastReadyUiState && !state.isTerrainMissing && place != null) {
                toldPlaces.update { it - place.id }
            }
        }
        .combine(markedPlaceIds) { state, markedPlaceId ->
            (state as? ForecastReadyUiState)?.placeIdWithoutTerrain?.takeIf { it == markedPlaceId }
        }
        .distinctUntilChanged()
        .map { placeId -> placeId != null && tell(placeId) }

    private fun tell(placeId: String): Boolean {
        if (placeId in toldPlaces.value) return false
        toldPlaces.update { it + placeId }
        return true
    }
}

/** Reports the id of the place whose thermic chart is on screen with the mark of missing terrain, null without one. */
@Suppress("FunctionNaming")
@Composable
internal fun ReportMarkedChart(uiState: ForecastReadyUiState, onMarkedChartShown: (String?) -> Unit) {
    val placeId = uiState.placeIdWithoutTerrain ?: return
    val report by rememberUpdatedState(onMarkedChartShown)
    LaunchedEffect(placeId) {
        try {
            // Android presents a frame while the next ones are prepared.
            repeat(FRAMES_UNTIL_SEEN) { withFrameNanos {} }
            report(placeId)
            awaitCancellation()
        } finally {
            report(null)
        }
    }
}

private const val FRAMES_UNTIL_SEEN = 3

/** The place of a thermic chart that is calculated without its terrain. */
private val ForecastReadyUiState.placeIdWithoutTerrain: String?
    get() = selectedPlace?.id?.takeIf { selectedForecastMode == ForecastMode.THERMIC && lacksTerrainInThermals }
