package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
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

    @Test
    fun waitsUntilTheChartOfThePlaceIsOnScreen() = runTest {
        val marked = MutableStateFlow<String?>(null)
        val states = MutableStateFlow<ForecastUiState>(ForecastLoadingUiState(selectedPlace = missing.selectedPlace))
        val shown = mutableListOf<Boolean>()
        backgroundScope.launch { messages.of(states, marked).toList(shown) }
        runCurrent()

        states.value = missing
        runCurrent()
        marked.value = "b"
        runCurrent()
        assertEquals(listOf(false), shown)
        marked.value = "a"
        runCurrent()
        assertEquals(listOf(false, true), shown)
        marked.value = null
        runCurrent()
        assertEquals(listOf(false, true, false), shown)
    }

    /** What is shown for [states] one after the other, each with its chart on screen. */
    private fun TestScope.shownFor(vararg states: ForecastUiState): List<Boolean> {
        val current = MutableStateFlow(states.first())
        val shown = mutableListOf<Boolean>()
        val screen = launch { messages.of(current, current.map { it.selectedPlace?.id }).toList(shown) }
        states.forEach {
            current.value = it
            runCurrent()
        }
        screen.cancel()
        return shown
    }

    private fun place(id: String) = SavedPlace(id, "Place $id", 47.5, 11.5)
}
