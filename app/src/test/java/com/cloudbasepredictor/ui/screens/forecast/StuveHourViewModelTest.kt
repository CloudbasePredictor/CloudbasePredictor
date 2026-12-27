package com.cloudbasepredictor.ui.screens.forecast

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.forecast.ForecastCacheGeneration
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.forecast.StuveHourStore
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.PlaceLocation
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
class StuveHourViewModelTest {
    private val storage = InMemoryKeyValueStorage()
    private val viewModels = ViewModelStore()

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() {
        viewModels.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun aChosenHourIsShownWhenThePlaceIsOpenedAgain() = runTest {
        val first = open(LOCATION)
        assertEquals(12, first.shownHour())
        first.updateStuveHour(15)
        runCurrent()
        assertEquals(15, first.shownHour())

        // Another view model stands for a forecast opened again, a restart and a process that Android ended.
        assertEquals(15, open(LOCATION).shownHour())
        assertEquals(12, open(OTHER_PLACE).shownHour())
    }

    @Test
    fun movingTheOpenForecastShowsTheHourOfEachPlace() = runTest {
        val viewModel = open(LOCATION)
        viewModel.updateStuveHour(15)

        viewModel.setPlaceLocation(OTHER_PLACE)
        runCurrent()
        assertEquals(12, viewModel.shownHour())
        viewModel.updateStuveHour(10)

        viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        assertEquals(15, viewModel.shownHour())
        assertEquals(10, open(OTHER_PLACE).shownHour())
    }

    @Test
    fun anotherDayKeepsTheHour() = runTest {
        val viewModel = open(LOCATION)
        viewModel.updateStuveHour(15)

        viewModel.selectDay("2026-07-13")
        runCurrent()

        assertEquals(2, viewModel.ready().selectedDayIndex)
        assertEquals(15, viewModel.shownHour())
    }

    @Test
    fun anHourThatTheForecastDoesNotHaveStaysStored() = runTest {
        StuveHourStore(storage).choose(LOCATION, 21)

        assertEquals("the nearest hour of the forecast", 17, open(LOCATION).shownHour())
        assertEquals(21, StuveHourStore(storage).hourFor(LOCATION))
    }

    private fun ForecastViewModel.ready() = uiState.value as ForecastReadyUiState

    private fun ForecastViewModel.shownHour() = ready().stuveChart.selectedHour

    private fun TestScope.open(location: PlaceLocation): ForecastViewModel {
        val viewModel = forecastViewModel(
            repository = ForecastFromNineToFive,
            clock = MovedClock(this),
            savedState = SavedStateHandle(),
            stuveHours = StuveHourStore(storage),
        )
        viewModels.put("opened ${viewModels.keys().size}", viewModel)
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.setPlaceLocation(location)
        runCurrent()
        return viewModel
    }

    private companion object {
        val OTHER_PLACE = PlaceLocation(47.6631, 11.5217, "Brauneck")
    }
    private object ForecastFromNineToFive : ForecastRepository {
        override val cacheGeneration = flowOf(ForecastCacheGeneration(DataSourcePreference.REAL, 0))

        override suspend fun loadForecast(
            place: SavedPlace,
            forceRefresh: Boolean,
            model: ForecastModel,
            forecastDays: Int,
        ): ForecastSnapshot {
            val noon = snapshot(LocalDate.of(2026, 7, 11), NOW, model, forecastDays)
            val data = requireNotNull(noon.hourlyData)
            val points = data.hourlyPoints.flatMap { point -> (9..17).map { point.copy(hour = it) } }
            return noon.copy(hourlyData = data.copy(hourlyPoints = points))
        }

        override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null
        override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null
        override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot) = flowOf(snapshot)
        override suspend fun clearAllCaches() = Unit
    }
}
