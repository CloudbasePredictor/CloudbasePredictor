package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class TerrainMessagesTest {
    private val messages = TerrainMessages()
    private val withTerrain = ForecastPreviewData.stateForMode(ForecastMode.THERMIC).copy(selectedPlace = place("a"))
    private val missing = withTerrain.copy(isTerrainMissing = true)

    @Test
    fun saidOnceForAPlaceWhateverTheUserDoes() = runTest {
        val shown = shownFor(
            ForecastLoadingUiState(selectedPlace = missing.selectedPlace),
            missing,
            missing.copy(isRefreshing = true),
            missing.copy(selectedDayIndex = 1),
            missing.copy(selectedForecastMode = ForecastMode.WIND),
            missing,
        )

        // Away with the chart it is about, and not again after it.
        assertEquals(listOf(false, true, false, false), shown)
        // Another visit of the screen.
        assertEquals(listOf(false), shownFor(missing))
        assertEquals(listOf(true), shownFor(missing.copy(selectedPlace = place("b"))))
    }

    @Test
    fun goesWhenTheHeightsArriveAndIsSaidAgainWhenTheyAreLost() = runTest {
        assertEquals(listOf(true, false, true), shownFor(missing, withTerrain, missing))
    }

    @Test
    fun waitsForTheThermicChart() = runTest {
        assertEquals(listOf(false), shownFor(missing.copy(selectedForecastMode = ForecastMode.STUVE)))
        assertEquals(listOf(true), shownFor(missing))
    }

    @Test
    fun saysNothingWithoutCalculatedThermals() = runTest {
        val state = ForecastPreviewData.missingDataState.copy(
            selectedPlace = missing.selectedPlace,
            selectedForecastMode = ForecastMode.THERMIC,
            isTerrainMissing = true,
        )
        assertEquals(listOf(false), shownFor(state))
    }

    private suspend fun shownFor(vararg states: ForecastUiState) = messages.of(states.asList().asFlow()).toList()

    private fun place(id: String) = SavedPlace(id, "Place $id", 47.5, 11.5)
}
