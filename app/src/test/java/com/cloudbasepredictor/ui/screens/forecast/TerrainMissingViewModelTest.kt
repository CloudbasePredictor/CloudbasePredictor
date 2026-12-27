package com.cloudbasepredictor.ui.screens.forecast

import androidx.lifecycle.ViewModelStore
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.forecast.ForecastCacheGeneration
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.places.PlaceForecastSummary
import com.cloudbasepredictor.data.places.PlacesOverviewSource
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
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
    fun theMarkAndTheMessageGoAndTheListIsReadAgainWhenTheHeightsCome() = runTest {
        val viewModel = open()
        val messages = mutableListOf<Boolean>()
        backgroundScope.launch { viewModel.terrainMessage.toList(messages) }
        show(viewModel)
        viewModel.setScreenStarted(true)
        viewModel.setPlacesListShown(true)
        viewModel.setMarkedChartShown(viewModel.ready().selectedPlace?.id)
        runCurrent()

        assertTrue(viewModel.ready().isTerrainMissing)
        assertTrue(messages.last())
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
        assertFalse(messages.last())
        assertEquals(1, messages.count { it })
        assertEquals(readingsBefore + 1, listReadings)
    }

    @Test
    fun theMessageWaitsForTheForecastAndItsChartWhenTheTerrainFailedFirst() = runTest {
        val answer = CompletableDeferred<Unit>()
        val viewModel = open(answer)
        val messages = mutableListOf<Boolean>()
        backgroundScope.launch { viewModel.terrainMessage.toList(messages) }
        backgroundScope.launch { terrain.askWithForecast(LOCATION.latitude, LOCATION.longitude) }
        show(viewModel)

        assertTrue(terrain.current(LOCATION.latitude, LOCATION.longitude).isMissing)
        assertTrue(viewModel.uiState.value is ForecastLoadingUiState)
        assertEquals(listOf(false), messages)

        answer.complete(Unit)
        runCurrent()
        assertTrue(viewModel.ready().isTerrainMissing)
        assertEquals("the state alone shows nothing", listOf(false), messages)

        viewModel.setMarkedChartShown(viewModel.ready().selectedPlace?.id)
        runCurrent()
        assertEquals(listOf(false, true), messages)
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

    private fun TestScope.open(answer: CompletableDeferred<Unit> = CompletableDeferred(Unit)): ForecastViewModel {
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
            repository = ForecastWithTerrain(terrain, answer),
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

    private class ForecastWithTerrain(
        private val terrain: TerrainHeightsRepository,
        private val answer: CompletableDeferred<Unit>,
    ) : ForecastRepository {
        override val cacheGeneration = flowOf(ForecastCacheGeneration(DataSourcePreference.REAL, 0))

        override suspend fun loadForecast(
            place: SavedPlace,
            forceRefresh: Boolean,
            model: ForecastModel,
            forecastDays: Int,
        ): ForecastSnapshot {
            answer.await()
            return snapshot(LocalDate.of(2026, 7, 11), NOW, model, forecastDays)
        }

        override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null
        override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null
        override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot) =
            terrain.observe(place.latitude, place.longitude)
                .map { snapshot.copy(hourlyData = snapshot.hourlyData?.withTerrain(it)) }
        override suspend fun clearAllCaches() = Unit
    }

    private companion object {
        const val HOUR_MILLIS = 3_600_000L
    }
}
