package com.cloudbasepredictor.ui.screens.forecast

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.datasource.InMemoryDataSourceRepository
import com.cloudbasepredictor.data.datasource.SimulatedForecastDataSource
import com.cloudbasepredictor.data.foehn.FoehnStateSource
import com.cloudbasepredictor.data.forecast.ForecastCacheGeneration
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.ForecastModeRepository
import com.cloudbasepredictor.data.forecast.ForecastModelRepository
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.forecast.ForecastViewportRepository
import com.cloudbasepredictor.data.forecast.ModelRunLookup
import com.cloudbasepredictor.data.forecast.StuveHourStore
import com.cloudbasepredictor.data.local.AppDatabase
import com.cloudbasepredictor.data.local.DatabaseErrorManager
import com.cloudbasepredictor.data.local.RoomForecastCacheStore
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.map.MapLayerRepository
import com.cloudbasepredictor.data.place.DeviceLocationState
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
import com.cloudbasepredictor.data.remote.GeoPoint
import com.cloudbasepredictor.data.remote.OpenMeteoApi
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.OpenMeteoPressureResponse
import com.cloudbasepredictor.data.remote.OpenMeteoRemoteDataSource
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.UnitSettingsRepository
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.di.ForecastModule
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testutil.RecordedDayFixture
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.ui.text.AppStringResources
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class ForecastViewModelTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val viewModelStore = ViewModelStore()
    private var eventCollectionJob: Job? = null

    @After
    fun tearDown() {
        instrumentation.runOnMainSync {
            eventCollectionJob?.cancel()
            viewModelStore.clear()
        }
    }

    @Test
    fun selectingModelWhileLoadingCancelsPreviousRequestAndStartsNewOne() {
        val forecastRepository = BlockingForecastRepository()
        val networkErrorReceived = CountDownLatch(1)
        lateinit var viewModel: ForecastViewModel

        instrumentation.runOnMainSync {
            viewModel = createForecastViewModel(forecastRepository)
            viewModel.setPlaceLocation(PlaceLocation(47.7181, 12.5497))
            eventCollectionJob = CoroutineScope(Dispatchers.Main.immediate).launch {
                viewModel.networkErrorEvent.collect {
                    networkErrorReceived.countDown()
                }
            }
        }

        assertTrue(
            "Initial model request did not start",
            forecastRepository.initialRequestStarted.await(5, TimeUnit.SECONDS),
        )

        instrumentation.runOnMainSync {
            viewModel.selectModel(ForecastModel.ICON_D2)
        }

        assertTrue(
            "Initial model request was not cancelled",
            forecastRepository.initialRequestCancelled.await(5, TimeUnit.SECONDS),
        )
        assertTrue(
            "New model request did not start",
            forecastRepository.nextRequestStarted.await(5, TimeUnit.SECONDS),
        )
        assertEquals(
            listOf(ForecastModel.ICON_SEAMLESS, ForecastModel.ICON_D2),
            forecastRepository.requestedModels.toList(),
        )
        assertFalse(
            "Cancelling the stale model request should not emit a network error",
            networkErrorReceived.await(300, TimeUnit.MILLISECONDS),
        )
    }

    @Test
    fun savingFavoriteWhileLoadingDoesNotRestartSameLocationRequest() {
        val forecastRepository = SameLocationBlockingForecastRepository()
        val placeRepository = FakePlaceRepository()
        lateinit var viewModel: ForecastViewModel

        instrumentation.runOnMainSync {
            viewModel = createForecastViewModel(
                forecastRepository = forecastRepository,
                placeRepository = placeRepository,
            )
            viewModel.setPlaceLocation(PlaceLocation(47.7181, 12.5497))
        }

        assertTrue(
            "Initial forecast request did not start",
            forecastRepository.initialRequestStarted.await(5, TimeUnit.SECONDS),
        )

        instrumentation.runOnMainSync {
            viewModel.saveFavorite("Saved launch")
        }

        assertFalse(
            "Saving a favorite should not restart an in-flight request for the same forecast location",
            forecastRepository.secondRequestStarted.await(300, TimeUnit.MILLISECONDS),
        )
        assertEquals(1, forecastRepository.requestCount.get())
    }

    private fun createForecastViewModel(
        forecastRepository: ForecastRepository,
        placeRepository: PlaceRepository = FakePlaceRepository(),
    ): ForecastViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: kotlin.reflect.KClass<T>, extras: CreationExtras): T {
                return ForecastViewModel(
                    forecastRepository = forecastRepository,
                    placeRepository = placeRepository,
                    forecastModeRepository = FakeForecastModeRepository(),
                    forecastModelRepository = FakeForecastModelRepository(ForecastModel.ICON_SEAMLESS),
                    forecastViewportRepository = FakeForecastViewportRepository(),
                    stuveHours = StuveHourStore(InMemoryKeyValueStorage()),
                    mapLayerRepository = FakeMapLayerRepository(),
                    unitSettingsRepository = FakeUnitSettingsRepository(),
                    foehnStates = FoehnStateSource { _, _ -> flowOf(null) },
                    stringResources = FakeAppStringResources(),
                    clock = System::currentTimeMillis,
                    savedState = SavedStateHandle(),
                    placesOverviewSource = NoPlacesOverviewSource,
                    deviceLocationState = DeviceLocationState(),
                    terrainMessages = TerrainMessages(),
                ) as T
            }
        }

        return ViewModelProvider.create(viewModelStore, factory)[ForecastViewModel::class]
    }
}

/** The forecast screen with its view model, repository and cache database; only the network is a fake. */
class ForecastRouteInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val healthPrefs = context.getSharedPreferences("offline_test_health", Context.MODE_PRIVATE)

    @After
    fun tearDown() {
        database.close()
        context.deleteSharedPreferences("offline_test_health")
    }

    @Test
    fun restartWithoutNetworkShowsTheSavedForecastAsStale() {
        // The screen identifies a place by its coordinates.
        val place = with(SimulatedTestData.brauneckPlace) { SavedPlace.fromCoordinates(latitude, longitude) }
        runBlocking {
            repository(nowMillis = DOWNLOADED_AT) { savedAnswer() }
                .loadForecast(place, model = ForecastModel.ICON_SEAMLESS, forecastDays = 1)
        }

        val viewModel = viewModel(nowMillis = DOWNLOADED_AT + FIVE_HOURS) { throw IOException("No network") }
        show(viewModel, place)

        composeRule.waitUntil(LOAD_TIMEOUT_MILLIS) {
            (viewModel.uiState.value as? ForecastReadyUiState)?.refreshError != null
        }
        composeRule.onNodeWithTag(ForecastTestTags.THERMIC_VIEW).assertIsDisplayed()
        val state = viewModel.uiState.value as ForecastReadyUiState
        assertTrue(state.isStale)
        assertEquals(ForecastLoadError.Offline, state.refreshError)
        assertEquals(DOWNLOADED_AT, state.forecastUpdatedAtMillis)
    }

    @Test
    fun noNetworkAndNoSavedForecastExplainsTheErrorAndRetryLoads() {
        var online = false
        val viewModel = viewModel(nowMillis = DOWNLOADED_AT) {
            if (online) savedAnswer() else throw IOException("No network")
        }
        show(viewModel, SimulatedTestData.brauneckPlace)

        val message = context.getString(R.string.forecast_error_offline)
        composeRule.waitUntil(LOAD_TIMEOUT_MILLIS) {
            composeRule.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty()
        }
        online = true
        composeRule.onNodeWithText(context.getString(R.string.action_retry)).performClick()

        composeRule.waitUntil(LOAD_TIMEOUT_MILLIS) { viewModel.uiState.value is ForecastReadyUiState }
        composeRule.onNodeWithTag(ForecastTestTags.THERMIC_VIEW).assertIsDisplayed()
    }

    @Test
    fun choosingAModelRequestsItAndShowsItsForecast() {
        val requestedModels = CopyOnWriteArrayList<String?>()
        val viewModel = viewModel(nowMillis = DOWNLOADED_AT) { model ->
            requestedModels += model
            savedAnswer()
        }
        show(viewModel, SimulatedTestData.brauneckPlace)
        waitForChartOf(ForecastModel.ICON_SEAMLESS)

        composeRule.onNodeWithTag(ForecastTestTags.MODEL_SELECTOR_BUTTON).performClick()
        composeRule.onNodeWithTag(ForecastTestTags.MODEL_OPTION_PREFIX + ForecastModel.GFS_SEAMLESS.apiName)
            .performClick()

        waitForChartOf(ForecastModel.GFS_SEAMLESS)
        assertEquals(ForecastModel.GFS_SEAMLESS.apiName, requestedModels.last())
        // A narrow header shows the short code and speaks the full name.
        val name = ForecastModel.GFS_SEAMLESS.displayName
        composeRule.onNodeWithTag(ForecastTestTags.MODEL_SELECTOR_BUTTON)
            .assert(hasText(name, substring = true) or hasContentDescription(name, substring = true))
    }

    private fun waitForChartOf(model: ForecastModel) {
        val chart = hasTestTag(ForecastTestTags.THERMIC_VIEW) and
            SemanticsMatcher.expectValue(ChartRequestedModelKey, model)
        composeRule.waitUntil(LOAD_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(chart).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun show(viewModel: ForecastViewModel, place: SavedPlace) {
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastRoute(
                    placeLocation = PlaceLocation.fromSavedPlace(place),
                    onOpenMap = {},
                    onPlaceLocationChanged = {},
                    viewModel = viewModel,
                )
            }
        }
    }

    private fun viewModel(nowMillis: Long, answer: (String?) -> OpenMeteoHourlyForecastResponse) = ForecastViewModel(
        forecastRepository = repository(nowMillis, answer),
        placeRepository = FakePlaceRepository(),
        forecastModeRepository = FakeForecastModeRepository(),
        forecastModelRepository = FakeForecastModelRepository(ForecastModel.ICON_SEAMLESS),
        forecastViewportRepository = FakeForecastViewportRepository(),
        stuveHours = StuveHourStore(InMemoryKeyValueStorage()),
        mapLayerRepository = FakeMapLayerRepository(),
        unitSettingsRepository = FakeUnitSettingsRepository(),
        foehnStates = FoehnStateSource { _, _ -> flowOf(null) },
        stringResources = FakeAppStringResources(),
        clock = { nowMillis },
        savedState = SavedStateHandle(),
        placesOverviewSource = NoPlacesOverviewSource,
        deviceLocationState = DeviceLocationState(),
        terrainMessages = TerrainMessages(),
    )

    /** A new repository has an empty memory cache, like a restarted app. */
    private fun repository(nowMillis: Long, answer: (model: String?) -> OpenMeteoHourlyForecastResponse) =
        ForecastModule.provideForecastRepository(
            openMeteoRemoteDataSource = OpenMeteoRemoteDataSource(
                object : OpenMeteoApi {
                    override suspend fun getSeaLevelPressure(
                        points: List<GeoPoint>,
                        model: String,
                        forecastDays: Int,
                        timezone: String,
                        withHumidity: Boolean,
                        withTemperature: Boolean,
                    ): List<OpenMeteoPressureResponse> = throw IOException("Unused")

                    override suspend fun getHourlyForecast(
                        latitude: Double,
                        longitude: Double,
                        hourly: String,
                        daily: String,
                        forecastDays: Int,
                        timezone: String,
                        models: String?,
                    ): OpenMeteoHourlyForecastResponse = answer(models)
                },
            ),
            dataSourceRepository = InMemoryDataSourceRepository(),
            simulatedForecastDataSource = SimulatedForecastDataSource(context, json),
            forecastCacheStore = RoomForecastCacheStore(database.forecastCacheDao()),
            terrainHeightsRepository = TerrainHeightsRepository(
                storage = InMemoryKeyValueStorage(),
                fetch = { _, _ -> null },
                favoritePlaces = { emptyList() },
                scope = CoroutineScope(Dispatchers.IO),
                nowMillis = { nowMillis },
            ),
            modelRunLookup = ModelRunLookup.NONE,
            databaseErrorManager = DatabaseErrorManager(context, healthPrefs),
            json = json,
            clock = { nowMillis },
            ioDispatcher = Dispatchers.IO,
        )

    private fun savedAnswer(): OpenMeteoHourlyForecastResponse =
        json.decodeFromString(RecordedDayFixture.read())

    private companion object {
        /** 2026-04-18 08:30 UTC, the morning of the recorded forecast. */
        const val DOWNLOADED_AT = 1_776_501_000_000L
        const val FIVE_HOURS = 5 * 3_600_000L
        const val LOAD_TIMEOUT_MILLIS = 15_000L
        val json = Json { ignoreUnknownKeys = true }
    }
}

private class BlockingForecastRepository : ForecastRepository {
    val initialRequestStarted = CountDownLatch(1)
    val initialRequestCancelled = CountDownLatch(1)
    val nextRequestStarted = CountDownLatch(1)
    val requestedModels = CopyOnWriteArrayList<ForecastModel>()

    override suspend fun loadForecast(
        place: SavedPlace,
        forceRefresh: Boolean,
        model: ForecastModel,
        forecastDays: Int,
    ): ForecastSnapshot {
        requestedModels.add(model)
        if (model == ForecastModel.ICON_SEAMLESS) {
            initialRequestStarted.countDown()
            suspendCancellableCoroutine<Unit> { continuation ->
                continuation.invokeOnCancellation {
                    initialRequestCancelled.countDown()
                }
            }
        } else {
            nextRequestStarted.countDown()
        }
        return ForecastSnapshot(updatedAtUtcMillis = 0)
    }

    override val cacheGeneration: Flow<ForecastCacheGeneration> =
        flowOf(ForecastCacheGeneration(DataSourcePreference.REAL, 0))

    override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null

    override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null

    override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot): Flow<ForecastSnapshot> = flowOf(snapshot)

    override suspend fun clearAllCaches() = Unit
}

private class SameLocationBlockingForecastRepository : ForecastRepository {
    val initialRequestStarted = CountDownLatch(1)
    val secondRequestStarted = CountDownLatch(1)
    val requestCount = AtomicInteger(0)

    override suspend fun loadForecast(
        place: SavedPlace,
        forceRefresh: Boolean,
        model: ForecastModel,
        forecastDays: Int,
    ): ForecastSnapshot {
        val startedRequestCount = requestCount.incrementAndGet()
        if (startedRequestCount == 1) {
            initialRequestStarted.countDown()
            suspendCancellableCoroutine<Unit> { }
        } else {
            secondRequestStarted.countDown()
        }
        return ForecastSnapshot(updatedAtUtcMillis = 0)
    }

    override val cacheGeneration: Flow<ForecastCacheGeneration> =
        flowOf(ForecastCacheGeneration(DataSourcePreference.REAL, 0))

    override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null

    override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null

    override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot): Flow<ForecastSnapshot> = flowOf(snapshot)

    override suspend fun clearAllCaches() = Unit
}

private class FakePlaceRepository : PlaceRepository {
    private val mutableFavoritePlaces = MutableStateFlow<List<SavedPlace>>(emptyList())

    override fun observeFavoritePlaces(): Flow<List<SavedPlace>> = mutableFavoritePlaces.asStateFlow()

    override suspend fun saveFavoritePlace(place: SavedPlace): Boolean {
        mutableFavoritePlaces.value = listOf(place)
        return true
    }

    override suspend fun deleteFavorite(placeId: String) = true
}

private class FakeForecastModeRepository : ForecastModeRepository {
    private val mutableSelectedMode = MutableStateFlow(ForecastMode.THERMIC)

    override val selectedMode: StateFlow<ForecastMode> = mutableSelectedMode.asStateFlow()

    override fun selectMode(mode: ForecastMode) {
        mutableSelectedMode.value = mode
    }
}

private class FakeForecastModelRepository(initialModel: ForecastModel) : ForecastModelRepository {
    private val mutableSelectedModel = MutableStateFlow(initialModel)

    override val selectedModel: StateFlow<ForecastModel> = mutableSelectedModel.asStateFlow()

    override fun selectModel(model: ForecastModel) {
        mutableSelectedModel.value = model
    }
}

private class FakeForecastViewportRepository : ForecastViewportRepository {
    private val mutableVisibleTopAltitudeKm = MutableStateFlow(DEFAULT_TOP_ALTITUDE_KM)

    override val visibleTopAltitudeKm: StateFlow<Float> = mutableVisibleTopAltitudeKm.asStateFlow()

    override fun setVisibleTopAltitudeKm(value: Float) {
        mutableVisibleTopAltitudeKm.value = value
    }
}

private class FakeMapLayerRepository : MapLayerRepository {
    private val mutableSelectedLayer = MutableStateFlow(MapLayerPreference.OPENFREEMAP)

    override val selectedLayer: StateFlow<MapLayerPreference> = mutableSelectedLayer.asStateFlow()

    override fun selectLayer(layer: MapLayerPreference) {
        mutableSelectedLayer.value = layer
    }
}

private class FakeAppStringResources : AppStringResources {
    override fun getString(resId: Int): String = "res:$resId"

    override fun getString(resId: Int, vararg formatArgs: Any): String =
        "res:$resId${formatArgs.joinToString(prefix = "(", postfix = ")")}"

    override fun formatWeekday(date: ForecastDate): String = "weekday:${date.toIsoString()}"

    override fun formatDayMonth(date: ForecastDate): String = "date:${date.toIsoString()}"
}

private class FakeUnitSettingsRepository : UnitSettingsRepository {
    private val mutableUnitPreset = MutableStateFlow(UnitPreset.METRIC_KMH)
    private val mutableDisplayUnits = MutableStateFlow(
        UnitPreset.METRIC_KMH.resolveDisplayUnits(),
    )

    override val unitPreset: StateFlow<UnitPreset> = mutableUnitPreset.asStateFlow()
    override val displayUnits: StateFlow<DisplayUnits> = mutableDisplayUnits.asStateFlow()

    override fun setUnitPreset(unitPreset: UnitPreset) {
        mutableUnitPreset.value = unitPreset
        mutableDisplayUnits.value = unitPreset.resolveDisplayUnits()
    }
}
