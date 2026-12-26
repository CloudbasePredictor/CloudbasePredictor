package com.cloudbasepredictor.ui.screens.forecast

import android.content.ContextWrapper
import androidx.lifecycle.ViewModelStore
import com.cloudbasepredictor.data.datasource.InMemoryDataSourceRepository
import com.cloudbasepredictor.data.datasource.SimulatedForecastDataSource
import com.cloudbasepredictor.data.forecast.InMemoryForecastCacheStore
import com.cloudbasepredictor.data.forecast.InMemoryForecastRepository
import com.cloudbasepredictor.data.forecast.ModelRunLookup
import com.cloudbasepredictor.data.forecast.toSavedForecast
import com.cloudbasepredictor.data.local.DatabaseErrorManager
import com.cloudbasepredictor.data.places.AppPlacesOverviewSource
import com.cloudbasepredictor.data.places.ForecastSummary
import com.cloudbasepredictor.data.places.summarizeForecast
import com.cloudbasepredictor.data.remote.GeoPoint
import com.cloudbasepredictor.data.remote.OpenMeteoApi
import com.cloudbasepredictor.data.remote.OpenMeteoElevationResponse
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.OpenMeteoPressureResponse
import com.cloudbasepredictor.data.remote.OpenMeteoRemoteDataSource
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.data.time.AppClock
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testing.FakeSharedPreferences
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The list of places through the view model, the forecast repository and the source the app injects; only
 * Open-Meteo is a fake, which answers with the recorded Brauneck forecast.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlacesOverviewViewModelTest {
    private val viewModelStore = ViewModelStore()
    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun theOpenListLoadsTheOutOfDateNearPlaceAndKeepsItsSummary() = runTest {
        val app = App(this)
        // Saved the day before, so out of date now; the farther place was saved too.
        app.clock.wallMillis = NOW - DAY
        app.repository.loadForecast(NEAR, model = MODEL)
        app.repository.loadForecast(FAR, model = MODEL)
        app.clock.wallMillis = NOW
        val viewModel = app.viewModel()
        val overview = backgroundScope.launch { viewModel.placesOverview.collect {} }
        viewModel.setPlaceLocation(PlaceLocation.fromSavedPlace(CURRENT))
        app.settle()
        app.api.requests.clear()

        viewModel.setScreenStarted(true)
        viewModel.setPlacesListShown(true)
        app.settle(
            describe = { "${viewModel.placesOverview.value.state} ${app.api.requests} ${viewModel.uiState.value}" },
        ) { (viewModel.placesOverview.value.state.entries[NEAR.id]?.forecast?.fetchedAtMillis ?: 0L) >= NOW }

        // The near place loaded by itself, the farther one did not; the screen may load its own place.
        assertEquals(listOf(NEAR.latitude), app.api.requests.filter { it != CURRENT.latitude })
        val entries = viewModel.placesOverview.value.state.entries
        assertTrue(requireNotNull(entries.getValue(FAR.id).forecast).isOutdated(app.clock.nowMillis()))
        // The repository saved the summary with the download, and it is what a fresh calculation gives.
        val record = requireNotNull(app.store.read(NEAR.id, MODEL.apiName))
        val stored = json.decodeFromString(ForecastSummary.serializer(), requireNotNull(record.summaryJson))
        val heights = requireNotNull(app.terrainHeights(NEAR))
        val forecast = requireNotNull(record.toSavedForecast(json)).hourlyData
        val fresh = summarizeForecast(forecast.copy(terrainHeightsM = heights))
        assertTrue(fresh.terrainKnown && fresh.days.isNotEmpty())
        assertEquals(fresh, stored)
        assertEquals(fresh, requireNotNull(entries.getValue(NEAR.id).forecast).summary)
        overview.cancel()
    }

    @Test
    fun nothingLoadsWhileTheScreenIsStopped() = runTest {
        val app = App(this)
        app.clock.wallMillis = NOW - DAY
        app.repository.loadForecast(NEAR, model = MODEL)
        app.clock.wallMillis = NOW
        val viewModel = app.viewModel()
        viewModel.setPlaceLocation(PlaceLocation.fromSavedPlace(CURRENT))
        app.settle()
        app.api.requests.clear()

        // The list stays open, the app goes to the background.
        viewModel.setPlacesListShown(true)
        viewModel.setScreenStarted(false)
        advanceTimeBy(MODEL.updateIntervalMillis * 2)
        app.settle()

        assertEquals(emptyList<Double>(), app.api.requests.filter { it == NEAR.latitude })
    }

    /** A wall clock that the test sets, and the virtual time of the test for the delays. */
    private class SetClock(private val scope: TestScope) : AppClock {
        var wallMillis = NOW
        override fun nowMillis() = wallMillis + scope.testScheduler.currentTime
    }

    private inner class App(private val scope: TestScope) {
        val clock = SetClock(scope)
        val store = InMemoryForecastCacheStore()
        val api = RecordedApi()
        private val sources = InMemoryDataSourceRepository()
        private val context = ContextWrapper(null)
        private val terrain = TerrainHeightsRepository(
            storage = InMemoryKeyValueStorage(),
            fetch = OpenMeteoRemoteDataSource(api)::getTerrainHeights,
            favoritePlaces = { listOf(CURRENT, NEAR, FAR) },
            scope = CoroutineScope(Dispatchers.Unconfined),
        )
        val repository = InMemoryForecastRepository(
            openMeteoRemoteDataSource = OpenMeteoRemoteDataSource(api),
            dataSourceRepository = sources,
            simulatedForecastDataSource = SimulatedForecastDataSource(context, Json),
            forecastCacheStore = store,
            terrainHeightsRepository = terrain,
            modelRunLookup = ModelRunLookup.NONE,
            databaseErrorManager = DatabaseErrorManager(context, FakeSharedPreferences()),
            json = Json,
            clock = clock,
            ioDispatcher = Dispatchers.Unconfined,
        )

        fun terrainHeights(place: SavedPlace) = terrain.saved(place.latitude, place.longitude)

        suspend fun viewModel(): ForecastViewModel {
            // The terrain of the near place is known, as after its first chart.
            terrain.awaitHeights(NEAR.latitude, NEAR.longitude, clock.nowMillis())
            return ForecastViewModelFixtures.forecastViewModel(
                repository = repository,
                clock = clock,
                models = ForecastViewModelFixtures.SelectedModel(MODEL),
                favorites = listOf(CURRENT, NEAR, FAR),
                placesOverviewSource = AppPlacesOverviewSource(
                    forecastRepository = repository,
                    dataSourceRepository = sources,
                    cacheStore = store,
                    terrainHeightsRepository = terrain,
                    json = json,
                    allowsBackgroundData = { true },
                ),
            ).also { viewModelStore.put("forecast-${System.identityHashCode(it)}", it) }
        }

        /** Runs the test until [done]; the summaries are calculated on threads of their own. */
        fun settle(describe: () -> String = { "" }, done: () -> Boolean = { true }) {
            repeat(SETTLE_ROUNDS) {
                scope.runCurrent()
                if (done()) {
                    Thread.sleep(SETTLE_PAUSE_MILLIS)
                    scope.runCurrent()
                    return
                }
                Thread.sleep(SETTLE_PAUSE_MILLIS)
            }
            error("Not settled: ${describe()}")
        }
    }

    /** Open-Meteo answering every place with the recorded forecast; it notes the latitude of each forecast asked. */
    private class RecordedApi : OpenMeteoApi {
        val requests = mutableListOf<Double>()
        private val recorded = Json { ignoreUnknownKeys = true }.decodeFromString(
            OpenMeteoHourlyForecastResponse.serializer(),
            File("src/main/assets/simulated/brauneck_icon_seamless_20260418.json").readText(),
        )

        override suspend fun getElevations(points: List<GeoPoint>) = OpenMeteoElevationResponse(HEIGHTS)

        override suspend fun getSeaLevelPressure(
            points: List<GeoPoint>,
            model: String,
            forecastDays: Int,
            timezone: String,
        ): List<OpenMeteoPressureResponse> = throw IOException("Unused")

        override suspend fun getHourlyForecast(
            latitude: Double,
            longitude: Double,
            hourly: String,
            daily: String,
            forecastDays: Int,
            timezone: String,
            models: String?,
        ): OpenMeteoHourlyForecastResponse {
            requests += latitude
            return recorded.copy(latitude = latitude, longitude = longitude)
        }
    }

    private companion object {
        val MODEL = ForecastModel.ICON_SEAMLESS

        /** 2026-04-18 07:00 UTC, the morning of the recorded day. */
        const val NOW = 1_776_495_600_000L
        const val DAY = 24 * 3_600_000L
        const val SETTLE_ROUNDS = 400
        const val SETTLE_PAUSE_MILLIS = 10L
        val HEIGHTS = List(25) { 1_400.0 + it * 10 }
        val CURRENT = SavedPlace("current", "Brauneck", 47.6635, 11.5237, isFavorite = true)
        val NEAR = SavedPlace("near", "Blomberg", 47.7400, 11.5050, isFavorite = true)
        val FAR = SavedPlace("far", "Bassano", 45.8040, 11.7660, isFavorite = true)
    }
}
