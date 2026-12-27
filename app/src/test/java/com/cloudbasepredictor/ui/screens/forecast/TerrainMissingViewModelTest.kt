package com.cloudbasepredictor.ui.screens.forecast

import androidx.lifecycle.ViewModelStore
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.forecast.ForecastCacheGeneration
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.places.PlaceForecastSummary
import com.cloudbasepredictor.data.places.PlacesOverviewSource
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.data.terrain.withTerrain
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/** The forecast screen from a failed download of the terrain heights until they are there. */
@OptIn(ExperimentalCoroutinesApi::class)
class TerrainMissingViewModelTest {
    private val viewModels = ViewModelStore()
    private var loads = 0
    private var requests = 0
    private var heights: List<Double>? = null
    private var listReadings = 0
    private lateinit var terrain: TerrainHeightsRepository

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() {
        viewModels.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun theMarkGoesAndTheListIsReadAgainWhenTheHeightsCome() = runTest {
        val viewModel = open()
        show(viewModel)
        viewModel.setScreenStarted(true)
        viewModel.setPlacesListShown(true)
        runCurrent()

        assertTrue(viewModel.ready().isTerrainMissing)
        val readingsBefore = listReadings

        advanceTimeBy(29_000)
        assertEquals(1, requests)
        heights = List(25) { 1500.0 }
        advanceTimeBy(2_000)
        runCurrent()
        // The open list reads for ever, which the end of the test would wait for.
        viewModel.setPlacesListShown(false)

        assertEquals(2, requests)
        assertFalse(viewModel.ready().isTerrainMissing)
        assertEquals(readingsBefore + 1, listReadings)
    }

    @Test
    fun aRefreshAsksForTheTerrainAlsoDuringAWaitOfTheForecastService() = runTest {
        val viewModel = open(failure = RemoteApiException(429, "Too many requests", retryAfterMillis = HOUR_MILLIS))
        show(viewModel)
        assertTrue(viewModel.uiState.value is ForecastErrorUiState)
        assertEquals(1 to 0, loads to requests)

        viewModel.retryLoad()
        runCurrent()

        assertEquals(1 to 1, loads to requests)
    }

    @Test
    fun nothingIsAskedForWhileTheScreenIsHidden() = runTest {
        val viewModel = open()
        val screen = show(viewModel)
        assertEquals(1, requests)

        screen.cancel()
        advanceTimeBy(HOUR_MILLIS)
        assertEquals(1, requests)

        show(viewModel)
        assertEquals(2, requests)
    }

    private fun ForecastViewModel.ready() = uiState.value as ForecastReadyUiState

    private fun TestScope.show(viewModel: ForecastViewModel): Job =
        backgroundScope.launch { viewModel.uiState.collect {} }.also { runCurrent() }

    private fun TestScope.open(failure: Exception? = null): ForecastViewModel {
        val clock = MovedClock(this)
        terrain = TerrainHeightsRepository(
            storage = InMemoryKeyValueStorage(),
            fetch = { _, _ ->
                requests++
                heights
            },
            favoritePlaces = { emptyList() },
            scope = backgroundScope,
            nowMillis = clock::nowMillis,
            timeSource = clock.timeSource,
        )
        val viewModel = forecastViewModel(
            repository = ForecastWithTerrain(terrain, failure),
            clock = clock,
            placesOverviewSource = object : PlacesOverviewSource by NoPlacesOverviewSource {
                override suspend fun saved(
                    places: List<SavedPlace>,
                    model: ForecastModel,
                ): Map<String, PlaceForecastSummary> {
                    listReadings++
                    return emptyMap()
                }
            },
        )
        viewModels.put("opened", viewModel)
        viewModel.setPlaceLocation(LOCATION)
        return viewModel
    }

    private inner class ForecastWithTerrain(
        private val terrain: TerrainHeightsRepository,
        private val failure: Exception?,
    ) : ForecastRepository {
        override val cacheGeneration = flowOf(ForecastCacheGeneration(DataSourcePreference.REAL, 0))

        override suspend fun loadForecast(
            place: SavedPlace,
            forceRefresh: Boolean,
            model: ForecastModel,
            forecastDays: Int,
        ): ForecastSnapshot {
            loads++
            failure?.let { throw it }
            return snapshot(LocalDate.of(2026, 7, 11), NOW, model, forecastDays)
        }

        override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null
        override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null
        override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot) =
            terrain.observe(place.latitude, place.longitude)
                .map { snapshot.copy(hourlyData = snapshot.hourlyData?.withTerrain(it)) }
        override suspend fun askForTerrain(place: SavedPlace) =
            terrain.askWithForecast(place.latitude, place.longitude)
        override suspend fun clearAllCaches() = Unit
    }

    private companion object {
        const val HOUR_MILLIS = 3_600_000L
    }
}
