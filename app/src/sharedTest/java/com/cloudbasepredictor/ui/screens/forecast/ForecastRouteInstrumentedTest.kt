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
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.datasource.InMemoryDataSourceRepository
import com.cloudbasepredictor.data.datasource.SimulatedForecastDataSource
import com.cloudbasepredictor.data.foehn.FoehnStateSource
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.ModelRunLookup
import com.cloudbasepredictor.data.forecast.StuveHourStore
import com.cloudbasepredictor.data.local.AppDatabase
import com.cloudbasepredictor.data.local.DatabaseErrorManager
import com.cloudbasepredictor.data.local.RoomForecastCacheStore
import com.cloudbasepredictor.data.place.DeviceLocationState
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.remote.KtorOpenMeteoApi
import com.cloudbasepredictor.data.remote.OpenMeteoCallBudget
import com.cloudbasepredictor.data.remote.OpenMeteoRemoteDataSource
import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.di.ForecastModule
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testutil.RecordedDayFixture
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.milliseconds

/**
 * The forecast screen with its view model, repository, call budget and cache database; only the network and the clock
 * are fakes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ForecastRouteInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** All work off the main thread. It runs in [waitFor], where the pauses between repeated requests take no time. */
    private val background = StandardTestDispatcher()
    private val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .setQueryCoroutineContext(background)
        .build()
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
        runTest(background) {
            repository(nowMillis = DOWNLOADED_AT) { RecordedDayFixture.read() }
                .loadForecast(place, model = ForecastModel.ICON_SEAMLESS, forecastDays = 1)
        }

        val viewModel = viewModel(nowMillis = DOWNLOADED_AT + FIVE_HOURS) { throw IOException("No network") }
        show(viewModel, place)

        waitFor {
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
            if (online) RecordedDayFixture.read() else throw IOException("No network")
        }
        show(viewModel, SimulatedTestData.brauneckPlace)

        val message = context.getString(R.string.forecast_error_offline)
        waitFor {
            composeRule.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty()
        }
        online = true
        composeRule.onNodeWithText(context.getString(R.string.action_retry)).performClick()

        waitFor { viewModel.uiState.value is ForecastReadyUiState }
        composeRule.onNodeWithTag(ForecastTestTags.THERMIC_VIEW).assertIsDisplayed()
    }

    @Test
    fun choosingAModelRequestsItAndShowsItsForecast() {
        val requestedModels = CopyOnWriteArrayList<String?>()
        val viewModel = viewModel(nowMillis = DOWNLOADED_AT) { model ->
            requestedModels += model
            RecordedDayFixture.read()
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

    /**
     * Runs what is due in the background and on the main thread before each look at [condition]. On the host the test
     * is the main thread: what a load posts there waits until the test lets it run.
     */
    private fun waitFor(condition: () -> Boolean) = composeRule.waitUntil(LOAD_TIMEOUT_MILLIS) {
        background.scheduler.advanceTimeBy(BACKGROUND_STEP)
        composeRule.waitForIdle()
        condition()
    }

    private fun waitForChartOf(model: ForecastModel) {
        val chart = hasTestTag(ForecastTestTags.THERMIC_VIEW) and
            SemanticsMatcher.expectValue(ChartRequestedModelKey, model)
        waitFor {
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

    private fun viewModel(nowMillis: Long, answer: (String?) -> String) = ForecastViewModel(
        forecastRepository = repository(nowMillis, answer),
        placeRepository = FakePlaceRepository(),
        forecastModeRepository = FakeForecastModeRepository(),
        userPreferences = UserPreferences(InMemoryKeyValueStorage()),
        forecastViewportRepository = FakeForecastViewportRepository(),
        stuveHours = StuveHourStore(InMemoryKeyValueStorage()),
        foehnStates = FoehnStateSource { _, _ -> flowOf(null) },
        stringResources = FakeAppStringResources(),
        clock = { nowMillis },
        savedState = SavedStateHandle(),
        placesOverviewSource = NoPlacesOverviewSource,
        deviceLocationState = DeviceLocationState(),
        terrainMessages = TerrainMessages(),
        recentPlaces = RecentPlacesStore(InMemoryKeyValueStorage(), System::currentTimeMillis),
        networkConnection = { flowOf(true) },
    )

    /** A new repository has an empty memory cache, like a restarted app. */
    private fun repository(nowMillis: Long, answer: (model: String?) -> String) =
        ForecastModule.provideForecastRepository(
            openMeteoRemoteDataSource = OpenMeteoRemoteDataSource(KtorOpenMeteoApi(httpClient(nowMillis, answer))),
            dataSourceRepository = InMemoryDataSourceRepository(),
            simulatedForecastDataSource = SimulatedForecastDataSource(context, json),
            forecastCacheStore = RoomForecastCacheStore(database.forecastCacheDao()),
            terrainHeightsRepository = TerrainHeightsRepository(
                storage = InMemoryKeyValueStorage(),
                fetch = { _, _ -> null },
                favoritePlaces = { emptyList() },
                scope = CoroutineScope(background),
                nowMillis = { nowMillis },
            ),
            modelRunLookup = ModelRunLookup.NONE,
            databaseErrorManager = DatabaseErrorManager(context, healthPrefs),
            json = json,
            clock = { nowMillis },
            ioDispatcher = background,
        )

    private fun httpClient(nowMillis: Long, answer: (model: String?) -> String) = createCloudbaseHttpClient(
        engine = MockEngine.create {
            dispatcher = background
            addHandler { request ->
                respond(
                    content = answer(request.url.parameters["models"]),
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        },
        jsonConfiguration = json,
        openMeteoBudget = OpenMeteoCallBudget(InMemoryKeyValueStorage(), { nowMillis }, background),
    )

    private companion object {
        /** 2026-04-18 08:30 UTC, the morning of the recorded forecast. */
        const val DOWNLOADED_AT = 1_776_501_000_000L
        const val FIVE_HOURS = 5 * 3_600_000L
        const val LOAD_TIMEOUT_MILLIS = 15_000L
        val BACKGROUND_STEP = 100.milliseconds
        val json = Json { ignoreUnknownKeys = true }
    }
}
