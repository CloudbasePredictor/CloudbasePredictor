package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.model.ForecastMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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

    /** For the [states] of the screen: true when the message has to be shown now, false when it has to go. */
    fun of(states: Flow<ForecastUiState>): Flow<Boolean> = states
        .onEach { state ->
            val place = state.selectedPlace
            if (state is ForecastReadyUiState && !state.isTerrainMissing && place != null) {
                toldPlaces.update { it - place.id }
            }
        }
        .map { state ->
            state.selectedPlace?.id?.takeIf { state is ForecastReadyUiState && state.isChartWithoutTerrain }
        }
        .distinctUntilChanged()
        .map { placeId -> placeId != null && tell(placeId) }

    private fun tell(placeId: String): Boolean {
        if (placeId in toldPlaces.value) return false
        toldPlaces.update { it + placeId }
        return true
    }
}

private val ForecastReadyUiState.isChartWithoutTerrain: Boolean
    get() = selectedForecastMode == ForecastMode.THERMIC && lacksTerrainInThermals
