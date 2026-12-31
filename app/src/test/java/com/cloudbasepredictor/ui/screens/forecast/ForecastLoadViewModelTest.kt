package com.cloudbasepredictor.ui.screens.forecast

import androidx.lifecycle.ViewModelStore
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.forecast.ForecastCacheGeneration
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.forecast.SupersededForecastException
import com.cloudbasepredictor.data.forecast.refreshAtMillis
import com.cloudbasepredictor.data.place.DeviceLocationState
import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.data.time.AppClock
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.forecastHorizonDays
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.HOUR
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.LOCATION
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.MODEL
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.MovedClock
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.NOW
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.forecastViewModel
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.preferencesWithModel
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.snapshot
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** What the forecast screen asks of the repository when it loads through the shared controller. */
@OptIn(ExperimentalCoroutinesApi::class)
class ForecastLoadViewModelTest {
    private val viewModelStore = ViewModelStore()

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
    fun everyModelIsAskedForAllItsDaysInOneRequestAndDayTapsAskNothing() = runTest {
        for (model in ForecastModel.entries) {
            val repository = LoadRepository(clock())
            val screen = Screen(this, model = model, repository = repository)
            screen.viewModel.setPlaceLocation(LOCATION)
            runCurrent()

            assertEquals(model.name, listOf(Request(LOCATION, model, model.forecastHorizonDays)), repository.requests)
            val chips = screen.ready().dayChips
            assertEquals(model.name, model.forecastHorizonDays, chips.size)
            chips.reversed().forEach { chip ->
                screen.viewModel.selectDay(chip.date)
                runCurrent()
            }
            assertEquals(model.name, 1, repository.requests.size)
            screen.close()
        }
    }

    @Test
    fun allFourModesReuseTheChartsWithoutRequestingTheForecastAgain() = runTest {
        val repository = LoadRepository(clock())
        val screen = Screen(this, repository = repository)
        screen.viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        val initial = screen.ready()

        for (mode in ForecastMode.entries.drop(1) + ForecastMode.THERMIC) {
            screen.viewModel.selectForecastMode(mode)
            runCurrent()
            val shown = screen.ready()
            assertEquals(mode, shown.selectedForecastMode)
            assertSame(initial.thermicChart, shown.thermicChart)
            assertSame(initial.stuveChart, shown.stuveChart)
            assertSame(initial.windChart, shown.windChart)
            assertSame(initial.cloudChart, shown.cloudChart)
        }
        assertEquals(listOf(Request(LOCATION, MODEL, MODEL.forecastHorizonDays)), repository.requests)
    }

    @Test
    fun changingTheChartHeightOnlyRebuildsTheWindChart() = runTest {
        val screen = Screen(this, repository = LoadRepository(clock()))
        screen.viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        val initial = screen.ready()

        screen.viewModel.updateChartTopAltitude(5f)
        runCurrent()

        val zoomed = screen.ready()
        assertEquals(5f, zoomed.chartViewport.visibleTopAltitudeKm)
        assertSame(initial.thermicChart, zoomed.thermicChart)
        assertSame(initial.stuveChart, zoomed.stuveChart)
        assertNotSame(initial.windChart, zoomed.windChart)
        assertSame(initial.cloudChart, zoomed.cloudChart)
    }

    @Test
    fun forecastInMemoryIsShownAtOnceWithoutARequest() = runTest {
        val repository = LoadRepository(clock())
        val screen = Screen(this, repository = repository)
        screen.viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        screen.preferences.selectForecastModel(OTHER_MODEL)
        runCurrent()
        assertEquals(2, repository.requests.size)

        screen.states.clear()
        screen.preferences.selectForecastModel(MODEL)
        runCurrent()
        screen.viewModel.setPlaceLocation(OTHER_PLACE)
        runCurrent()
        val otherPlace = screen.states.size
        screen.viewModel.setPlaceLocation(LOCATION)
        runCurrent()

        assertEquals(3, repository.requests.size)
        assertEquals(Request(OTHER_PLACE, MODEL, MODEL.forecastHorizonDays), repository.requests.last())
        val shownFromMemory = screen.states.take(1) + screen.states.drop(otherPlace)
        assertTrue(shownFromMemory.isNotEmpty())
        shownFromMemory.forEach { state ->
            assertTrue("$state", state is ForecastReadyUiState && !state.isRefreshing)
        }
    }

    @Test
    fun changingTheModelOrThePlaceDuringALoadCancelsItAndShowsOnlyTheNewOne() = runTest {
        val repository = LoadRepository(clock())
        val screen = Screen(this, repository = repository)
        repository.gate = CompletableDeferred()
        screen.viewModel.setPlaceLocation(LOCATION)
        runCurrent()

        screen.preferences.selectForecastModel(OTHER_MODEL)
        runCurrent()
        assertEquals(listOf(Request(LOCATION, MODEL, MODEL.forecastHorizonDays)), repository.cancelled)
        repository.gate?.complete(Unit)
        runCurrent()
        assertEquals(OTHER_MODEL, screen.ready().selectedModel)
        assertEquals(OTHER_MODEL.forecastHorizonDays, screen.ready().dayChips.size)
        assertNull("the cancelled answer is not kept", repository.peek(LOCATION.toPlace(), MODEL))

        repository.gate = CompletableDeferred()
        screen.viewModel.setPlaceLocation(OTHER_PLACE)
        runCurrent()
        screen.viewModel.setPlaceLocation(LOCATION)
        runCurrent()

        assertEquals(Request(OTHER_PLACE, OTHER_MODEL, OTHER_MODEL.forecastHorizonDays), repository.cancelled.last())
        assertEquals("the forecast in memory needs no request", 3, repository.requests.size)
        assertFalse(screen.ready().isRefreshing)
    }

    @Test
    fun anotherPlaceIsShownAtOnceWhileTheOldLoadFinishesWhatItCannotStop() = runTest {
        val repository = LoadRepository(clock())
        val screen = Screen(this, repository = repository)
        screen.viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        repository.uninterruptibleMillis = 5_000
        screen.viewModel.retryLoad()
        runCurrent()

        screen.states.clear()
        screen.viewModel.setPlaceLocation(OTHER_PLACE)
        runCurrent()
        assertTrue("${screen.states}", screen.states.isNotEmpty() && screen.states.none { it is ForecastReadyUiState })
        val loading = screen.viewModel.uiState.value as ForecastLoadingUiState
        assertEquals(OTHER_PLACE.toPlace().id, loading.selectedPlace?.id)

        repository.uninterruptibleMillis = 0
        advanceTimeBy(6_000)
        runCurrent()
        assertEquals(OTHER_PLACE.toPlace().id, repository.requests.last().placeId)
        assertEquals(OTHER_PLACE.toPlace().id, screen.ready().selectedPlace?.id)
    }

    @Test
    fun theModelLabelBelongsToTheShownChartsWhileTheOldLoadFinishes() = runTest {
        val repository = LoadRepository(clock())
        val screen = Screen(this, repository = repository)
        screen.viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        screen.preferences.selectForecastModel(OTHER_MODEL)
        runCurrent()
        screen.preferences.selectForecastModel(MODEL)
        runCurrent()
        repository.uninterruptibleMillis = 5_000
        screen.viewModel.retryLoad()
        runCurrent()

        screen.states.clear()
        screen.preferences.selectForecastModel(OTHER_MODEL)
        runCurrent()
        screen.preferences.selectForecastModel(MODEL)
        runCurrent()
        repository.uninterruptibleMillis = 0
        advanceTimeBy(6_000)
        runCurrent()

        val ready = screen.states.filterIsInstance<ForecastReadyUiState>()
        assertTrue("${screen.states}", ready.isNotEmpty())
        ready.forEach { state -> assertEquals("$state", state.chartRequestedModel, state.selectedModel) }
        assertEquals(MODEL, screen.ready().selectedModel)
    }

    @Test
    fun aRefreshCancelledAfterItsDownloadWasKeptIsNotDownloadedAgain() = runTest {
        val repository = LoadRepository(clock())
        val screen = Screen(this, repository = repository)
        screen.viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        repository.afterCommitMillis = 60_000
        while (repository.requests.size < 2 && testScheduler.currentTime < 24 * HOUR) {
            advanceTimeBy(10_000)
            runCurrent()
        }
        assertEquals("the automatic refresh started", 2, repository.requests.size)

        screen.hide()
        advanceTimeBy(6_000)
        runCurrent()
        screen.show()
        advanceTimeBy(5 * 60_000L)
        runCurrent()

        assertEquals(2, repository.requests.size)
        assertEquals(
            "the forecast kept by the cancelled refresh is shown",
            repository.peek(LOCATION.toPlace(), MODEL)?.updatedAtUtcMillis,
            screen.ready().forecastUpdatedAtMillis,
        )
    }

    @Test
    fun hidingTheScreenDuringTheFirstLoadDoesNotLeaveItLoading() = runTest {
        val repository = LoadRepository(clock())
        val screen = Screen(this, repository = repository)
        repository.gate = CompletableDeferred()
        screen.viewModel.setPlaceLocation(LOCATION)
        runCurrent()

        screen.hide()
        advanceTimeBy(10_000)
        repository.gate?.complete(Unit)
        runCurrent()
        screen.show()
        runCurrent()

        assertFalse(screen.ready().isRefreshing)
        assertEquals(1, repository.requests.size)
    }

    @Test
    fun hidingAndShowingTheScreenDuringAServerWaitMakesNoRequestBeforeItEnds() = runTest {
        val repository = LoadRepository(clock())
        repository.saved = snapshot(LocalDate.of(2026, 7, 11), NOW - 10 * HOUR)
        repository.failure = { RemoteApiException(429, "Too many requests", retryAfterMillis = HOUR) }
        val screen = Screen(this, repository = repository)
        screen.viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        assertEquals(1, repository.requests.size)

        screen.hide()
        advanceTimeBy(10 * 60_000L)
        screen.show()
        runCurrent()
        screen.viewModel.retryLoad()
        advanceTimeBy(HOUR - 10 * 60_000L - 1)
        runCurrent()
        assertEquals(1, repository.requests.size)
        assertEquals(ForecastLoadError.RateLimited(HOUR), screen.ready().refreshError)

        advanceTimeBy(2)
        runCurrent()
        assertEquals(2, repository.requests.size)
    }

    @Test
    fun aRefreshAskedRightAfterAPlaceChangeIsForTheNewPlace() = runTest {
        val repository = LoadRepository(clock())
        val screen = Screen(this, repository = repository)
        screen.viewModel.setPlaceLocation(LOCATION)
        runCurrent()

        screen.viewModel.setPlaceLocation(OTHER_PLACE)
        screen.viewModel.retryLoad()
        runCurrent()
        screen.viewModel.retryLoad()
        runCurrent()

        val later = repository.requests.drop(1)
        assertEquals(listOf(OTHER_PLACE.toPlace().id), later.map { it.placeId }.distinct())
        assertTrue("the second refresh ran", later.last().forceRefresh)
    }

    @Test
    fun aSourceSwitchDuringADownloadShowsNoErrorAndLoadsTheNewSourceAtOnceWhileShown() = runTest {
        val repository = LoadRepository(clock())
        val screen = Screen(this, repository = repository)
        repository.gate = CompletableDeferred()
        screen.viewModel.setPlaceLocation(LOCATION)
        runCurrent()

        repository.switchSource(DataSourcePreference.SIMULATED)
        runCurrent()
        assertEquals(2, repository.requests.size)
        assertEquals(DataSourcePreference.SIMULATED, repository.requests.last().source)
        repository.gate?.complete(Unit)
        runCurrent()

        assertEquals(1, repository.cancelled.size)
        assertFalse(screen.ready().isRefreshing)
        assertTrue(screen.states.none { it is ForecastErrorUiState })
        assertTrue(screen.errors.isEmpty())
    }

    @Test
    fun aDownloadThatACacheClearMadeObsoleteShowsNoError() = runTest {
        val repository = LoadRepository(clock())
        val screen = Screen(this, repository = repository)
        repository.supersededOnce = true
        screen.viewModel.setPlaceLocation(LOCATION)
        runCurrent()

        assertTrue(screen.states.none { it is ForecastErrorUiState })
        assertTrue(screen.errors.isEmpty())
    }

    @Test
    fun afterACacheClearWhileHiddenTheForecastLoadsWhenItIsShownAgain() = runTest {
        val repository = LoadRepository(clock())
        val screen = Screen(this, repository = repository)
        screen.viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        screen.hide()
        advanceTimeBy(10_000)

        repository.clearAllCaches()
        advanceTimeBy(HOUR)
        assertEquals(1, repository.requests.size)

        screen.show()
        runCurrent()
        assertEquals(2, repository.requests.size)
        assertFalse(screen.ready().isRefreshing)
    }

    @Test
    fun aFailedFirstDownloadWithoutASavedForecastShowsItsError() = runTest {
        val repository = LoadRepository(clock())
        repository.failure = { IOException("Offline") }
        val screen = Screen(this, repository = repository)
        screen.viewModel.setPlaceLocation(LOCATION)
        advanceTimeBy(10_000)

        assertEquals(ForecastLoadError.Offline, (screen.viewModel.uiState.value as ForecastErrorUiState).error)
        assertEquals(1, repository.requests.size)
    }

    @Test
    fun theListOfPlacesMeasuresFromTheDevice_onceTheMapHasFoundIt() = runTest {
        val device = DeviceLocationState()
        val viewModel = forecastViewModel(LoadRepository(clock()), MovedClock(this), deviceLocationState = device)
            .also { viewModelStore.put("forecast-device", it) }
        backgroundScope.launch { viewModel.placesOverview.collect {} }
        runCurrent()
        assertNull(viewModel.placesOverview.value.deviceLocation)

        val found = PlaceLocation(latitude = 47.70, longitude = 11.56)
        device.update(found)
        runCurrent()

        assertEquals(found, viewModel.placesOverview.value.deviceLocation)
    }

    private fun TestScope.clock(): AppClock = MovedClock(this)

    /** A view model and a screen that shows its state. */
    private inner class Screen(
        private val scope: TestScope,
        model: ForecastModel = MODEL,
        repository: ForecastRepository,
    ) {
        val preferences = preferencesWithModel(model)
        val viewModel = forecastViewModel(repository, MovedClock(scope), preferences = preferences)
            .also { viewModelStore.put("forecast-${System.identityHashCode(it)}", it) }
        val states = mutableListOf<ForecastUiState>()
        val errors = mutableListOf<ForecastLoadError>()
        private var shown: Job? = null
        private val errorJob = scope.backgroundScope.launch { viewModel.networkErrorEvent.collect { errors += it } }

        init {
            show()
        }

        fun show() {
            shown = scope.backgroundScope.launch { viewModel.uiState.collect { states += it } }
        }

        fun hide() {
            shown?.cancel()
        }

        fun ready() = viewModel.uiState.value as ForecastReadyUiState

        fun close() {
            hide()
            errorJob.cancel()
            viewModelStore.clear()
        }
    }

    private data class Request(
        val placeId: String,
        val model: ForecastModel,
        val days: Int,
        val forceRefresh: Boolean = false,
        val source: DataSourcePreference = DataSourcePreference.REAL,
    ) {
        constructor(location: PlaceLocation, model: ForecastModel, days: Int) :
            this(location.toPlace().id, model, days)
    }

    /** Memory like the real repository; [gate] holds the downloads, [failure] fails them. */
    private class LoadRepository(private val clock: AppClock) : ForecastRepository {
        val requests = mutableListOf<Request>()
        val cancelled = mutableListOf<Request>()
        var gate: CompletableDeferred<Unit>? = null
        var failure: (() -> Throwable)? = null
        var saved: ForecastSnapshot? = null
        var supersededOnce = false
        /** How long a download goes on after it was cancelled, like the decoding and saving of the real one. */
        var uninterruptibleMillis = 0L
        /** A cancellable wait after the download was kept in memory. */
        var afterCommitMillis = 0L
        private val memory = mutableMapOf<Pair<String, ForecastModel>, ForecastSnapshot>()
        private val generation = MutableStateFlow(ForecastCacheGeneration(DataSourcePreference.REAL, 0))
        override val cacheGeneration: Flow<ForecastCacheGeneration> = generation

        @Suppress("ThrowsCount")
        override suspend fun loadForecast(
            place: SavedPlace,
            forceRefresh: Boolean,
            model: ForecastModel,
            forecastDays: Int,
        ): ForecastSnapshot {
            val now = clock.nowMillis()
            val inMemory = memory[place.id to model]
            if (!forceRefresh && inMemory != null && now < inMemory.refreshAtMillis(model, now)) return inMemory
            val startedIn = generation.value
            val request = Request(place.id, model, forecastDays, forceRefresh, startedIn.source)
            requests += request
            try {
                gate?.await()
            } catch (exception: CancellationException) {
                cancelled += request
                throw exception
            }
            if (uninterruptibleMillis > 0) withContext(NonCancellable) { delay(uninterruptibleMillis) }
            failure?.let { throw it() }
            if (supersededOnce) {
                supersededOnce = false
                clearAllCaches()
            }
            if (generation.value != startedIn) throw SupersededForecastException()
            val loaded = snapshot(LocalDate.of(2026, 7, 11), clock.nowMillis(), model, forecastDays)
            memory[place.id to model] = loaded
            delay(afterCommitMillis)
            return loaded
        }

        override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = memory[place.id to model]

        override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = saved

        override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot): Flow<ForecastSnapshot> =
            flowOf(snapshot)

        override suspend fun clearAllCaches() {
            memory.clear()
            generation.update { it.copy(clears = it.clears + 1) }
        }

        fun switchSource(source: DataSourcePreference) {
            memory.clear()
            generation.update { it.copy(source = source) }
        }
    }

    private companion object {
        val OTHER_MODEL = ForecastModel.ECMWF_IFS
        val OTHER_PLACE = PlaceLocation(46.0, 8.0, "Other")

        fun PlaceLocation.toPlace(): SavedPlace = toSavedPlace()
    }
}
