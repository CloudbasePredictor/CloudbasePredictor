package com.cloudbasepredictor.ui.screens.forecast

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.forecast.ForecastCacheGeneration
import com.cloudbasepredictor.data.forecast.ForecastModeRepository
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.forecast.InMemoryForecastModeRepository
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.LOCATION
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.MovedClock
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.NOW
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.forecastViewModel
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class ForecastModeViewModelTest {
    private val viewModels = ViewModelStore()

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() {
        viewModels.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun theChosenChartIsShownAgainAfterAndroidEndedTheProcess() = runTest {
        val savedState = SavedStateHandle()
        val first = open(savedState)
        assertEquals(ForecastMode.THERMIC, first.shownMode())
        first.selectForecastMode(ForecastMode.STUVE)
        runCurrent()

        // Another repository stands for the new process, the saved state is what Android gives back.
        assertEquals(ForecastMode.STUVE, open(savedState).shownMode())
        assertEquals("a fresh start", ForecastMode.THERMIC, open(SavedStateHandle()).shownMode())
    }

    @Test
    fun anOlderForecastDoesNotTakeBackTheChartChosenSince() = runTest {
        val olderState = SavedStateHandle()
        open(olderState).selectForecastMode(ForecastMode.STUVE)
        runCurrent()

        val modes = InMemoryForecastModeRepository()
        open(SavedStateHandle(), modes).selectForecastMode(ForecastMode.WIND)
        runCurrent()
        assertEquals(ForecastMode.WIND, open(olderState, modes).shownMode())
    }

    private fun ForecastViewModel.shownMode() = (uiState.value as ForecastReadyUiState).selectedForecastMode

    private fun TestScope.open(
        savedState: SavedStateHandle,
        modes: ForecastModeRepository = InMemoryForecastModeRepository(),
    ): ForecastViewModel {
        val viewModel = forecastViewModel(ReadyRepository, MovedClock(this), savedState, forecastModes = modes)
        viewModels.put("forecast ${viewModels.keys().size}", viewModel)
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        return viewModel
    }

    private object ReadyRepository : ForecastRepository {
        override val cacheGeneration = flowOf(ForecastCacheGeneration(DataSourcePreference.REAL, 0))

        override suspend fun loadForecast(
            place: SavedPlace,
            forceRefresh: Boolean,
            model: ForecastModel,
            forecastDays: Int,
        ): ForecastSnapshot = snapshot(LocalDate.of(2026, 7, 11), NOW, model, forecastDays)

        override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null
        override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null
        override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot) = flowOf(snapshot)
        override suspend fun clearAllCaches() = Unit
    }
}
