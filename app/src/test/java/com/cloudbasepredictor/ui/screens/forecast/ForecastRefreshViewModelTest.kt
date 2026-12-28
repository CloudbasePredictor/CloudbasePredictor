package com.cloudbasepredictor.ui.screens.forecast

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.data.foehn.FoehnStateSource
import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastAgeUnit
import com.cloudbasepredictor.data.forecast.ForecastCacheGeneration
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.forecast.refreshAtMillis
import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.data.time.AppClock
import com.cloudbasepredictor.domain.foehn.FoehnRegion
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.HOUR
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.LOCATION
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.MovedClock
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.NOW
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.forecastViewModel
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.snapshot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class ForecastRefreshViewModelTest {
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
    fun failedManualRefreshKeepsFreshForecastAndAutomaticallyRetriesWithCacheBypassed() = runTest {
        val repository = RefreshRepository()
        val viewModel = createViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect {} }
        val errors = mutableListOf<ForecastLoadError>()
        backgroundScope.launch { viewModel.networkErrorEvent.collect { errors += it } }
        viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        assertTrue(viewModel.uiState.value is ForecastReadyUiState)
        assertTrue(repository.forceRefreshRequests.isEmpty())
        val originalChart = (viewModel.uiState.value as ForecastReadyUiState).stuveChart

        viewModel.retryLoad()
        runCurrent()

        assertEquals(listOf(true), repository.forceRefreshRequests)
        assertEquals(listOf<ForecastLoadError>(ForecastLoadError.Offline), errors)
        assertTrue(viewModel.uiState.value is ForecastReadyUiState)
        val retainedState = viewModel.uiState.value as ForecastReadyUiState
        assertEquals(originalChart, retainedState.stuveChart)
        assertFalse(retainedState.isRefreshing)

        assertEquals(ForecastLoadError.Offline, retainedState.refreshError)

        advanceTimeBy(29_000)
        runCurrent()
        assertEquals(listOf(true), repository.forceRefreshRequests)
        advanceTimeBy(2_000)
        runCurrent()

        assertEquals(listOf(true, true), repository.forceRefreshRequests)
        assertEquals(1, repository.successfulRefreshes)
        assertTrue(viewModel.uiState.value is ForecastReadyUiState)
        assertFalse((viewModel.uiState.value as ForecastReadyUiState).isRefreshing)
        assertNull((viewModel.uiState.value as ForecastReadyUiState).refreshError)
        advanceTimeBy(120_000)
        runCurrent()
        assertEquals("Success should restore the future model deadline", 2, repository.forceRefreshRequests.size)
    }

    @Test
    fun aForecastFromMemoryNeverShowsTheFoehnOfThePlaceBefore() = runTest {
        val innsbruck = PlaceLocation(47.2692, 11.4041, "Innsbruck")
        val altdorf = PlaceLocation(46.8804, 8.6444, "Altdorf")
        val viewModel = createViewModel(
            RefreshRepository(),
            foehnStates = { latitude, longitude ->
                flow {
                    // The foehn of the second place comes late.
                    if (latitude == altdorf.latitude) delay(5_000)
                    emit(FoehnState.Unavailable(requireNotNull(FoehnRegion.locate(latitude, longitude))))
                }
            },
        )
        val states = mutableListOf<ForecastReadyUiState>()
        backgroundScope.launch { viewModel.uiState.collect { if (it is ForecastReadyUiState) states += it } }
        viewModel.setPlaceLocation(innsbruck)
        runCurrent()
        viewModel.selectForecastMode(ForecastMode.WIND)
        runCurrent()
        assertTrue("the same place keeps its foehn", states.size > 1 && states.all { it.foehn != null })

        states.clear()
        viewModel.setPlaceLocation(altdorf)
        advanceTimeBy(4_000)
        val early = states.filter { it.selectedPlace?.id == altdorf.toSavedPlace().id }
        assertTrue("the forecast does not wait for the foehn", early.isNotEmpty())
        assertTrue(early.all { state -> state.foehn == null && state.dayChips.all { it.foehnMark == null } })

        advanceTimeBy(2_000)
        assertNotNull(states.last().foehn)
    }

    @Test
    fun aRefreshTheUserAsksForAlsoAsksForAFoehnThatFailed() = runTest {
        var foehnRetries = 0
        val viewModel = createViewModel(
            RefreshRepository(),
            foehnStates = object : FoehnStateSource {
                override fun observe(latitude: Double, longitude: Double) = flowOf(null)
                override fun retryFailed() {
                    foehnRetries++
                }
            },
        )
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        assertEquals(0, foehnRetries)

        viewModel.retryLoad()

        assertEquals(1, foehnRetries)
    }

    @Test
    fun outOfMemoryErrorDuringALoadIsNotShownAsALoadError() {
        // runTest rethrows what the view model scope leaves uncaught.
        assertThrows(OutOfMemoryError::class.java) {
            runTest {
                val repository = ScriptedRepository(clock()) { throw OutOfMemoryError("test") }
                val viewModel = createViewModel(repository)
                backgroundScope.launch { viewModel.uiState.collect {} }
                val errors = mutableListOf<ForecastLoadError>()
                backgroundScope.launch { viewModel.networkErrorEvent.collect { errors += it } }
                viewModel.setPlaceLocation(LOCATION)
                runCurrent()
                viewModel.retryLoad()
                runCurrent()

                assertEquals(emptyList<ForecastLoadError>(), errors)
            }
        }
    }

    @Test
    fun clearingViewModelCancelsPendingRetryAfterManualFailure() = runTest {
        val repository = RefreshRepository()
        val viewModel = createViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        viewModel.retryLoad()
        runCurrent()
        assertEquals(listOf(true), repository.forceRefreshRequests)

        viewModelStore.clear()
        runCurrent()
        advanceTimeBy(120_000)
        runCurrent()

        assertEquals(listOf(true), repository.forceRefreshRequests)
        assertEquals(0, repository.successfulRefreshes)
    }

    @Test
    fun failedFavoriteWrites_emitFailureEvents() = runTest {
        val viewModel = createViewModel(RefreshRepository(), favoriteWritesSucceed = false)
        backgroundScope.launch { viewModel.uiState.collect {} }
        val failures = mutableListOf<Unit>()
        backgroundScope.launch { viewModel.favoriteUpdateFailedEvent.collect { failures += it } }
        viewModel.setPlaceLocation(LOCATION)
        runCurrent()

        viewModel.saveFavorite("Interlaken")
        runCurrent()
        viewModel.deleteFavorite()
        runCurrent()

        assertEquals(2, failures.size)
    }

    @Test
    fun forecastThatStaysStaleIsRefreshedAtMostOncePerBackoffInterval() = runTest {
        val repository = StaleRepository(clock())
        val viewModel = createViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.setPlaceLocation(LOCATION)

        // The device clock is a day ahead of the data: each answer is stale as soon as it arrives.
        val requestsPerStep = listOf(0L, 29_000L, 2_000L, 58_000L, 3_000L).map { step ->
            advanceTimeBy(step)
            runCurrent()
            repository.requests
        }

        assertEquals(listOf(1, 1, 2, 2, 3), requestsPerStep)
    }

    @Test
    fun nothingIsRefreshedWhileTheScreenIsHidden() = runTest {
        val repository = StaleRepository(clock())
        val viewModel = createViewModel(repository)
        val screen = backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        assertEquals(1, repository.requests)

        screen.cancel()
        advanceTimeBy(3_600_000)
        runCurrent()
        assertEquals(1, repository.requests)

        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        assertEquals(2, repository.requests)
    }

    @Test
    fun dayLabelsMoveOnAtMidnightOfTheForecastLocationWithoutARefresh() = runTest {
        val repository = RefreshRepository()
        val viewModel = createViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        fun firstChip() = (viewModel.uiState.value as ForecastReadyUiState).dayChips.first()
        val today = "res:${R.string.forecast_summary_today}"
        assertEquals(ForecastDayChipUiModel(today, "date:2026-07-11", "2026-07-11"), firstChip())

        advanceTimeBy(12 * 3_600_000L - 1)
        runCurrent()
        assertEquals("date:2026-07-11", firstChip().subtitle)
        advanceTimeBy(1)
        runCurrent()

        assertEquals(ForecastDayChipUiModel(today, "date:2026-07-12", "2026-07-12"), firstChip())
        assertTrue((viewModel.uiState.value as ForecastReadyUiState).isStale)
    }

    @Test
    fun selectedDayStaysOnItsDateAfterMidnightAndBecomesTodayWhenItIsOver() = runTest {
        val viewModel = createViewModel(RefreshRepository())
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        fun state() = viewModel.uiState.value as ForecastReadyUiState
        fun selectedDate() = state().dayChips[state().selectedDayIndex].date
        viewModel.selectDay(state().dayChips[1].date)
        runCurrent()
        assertEquals("2026-07-12", selectedDate())

        advanceTimeBy(12 * 3_600_000L)
        runCurrent()
        assertEquals("2026-07-12", selectedDate())
        assertEquals(0, state().selectedDayIndex)

        advanceTimeBy(24 * 3_600_000L)
        runCurrent()
        assertEquals("2026-07-13", selectedDate())
        assertEquals(0, state().selectedDayIndex)
    }

    @Test
    fun dayTapsMakeNoRequestAndARefreshDoesNotCutTheNamedWaitShort() = runTest {
        val repository = ScriptedRepository(clock()) {
            snapshots.value = snapshot(LocalDate.of(2026, 7, 11), NOW - 10 * HOUR)
            throw RemoteApiException(429, "Too many requests", retryAfterMillis = HOUR)
        }
        val viewModel = createViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect {} }
        val errors = mutableListOf<ForecastLoadError>()
        backgroundScope.launch { viewModel.networkErrorEvent.collect { errors += it } }
        viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        val chips = (viewModel.uiState.value as ForecastReadyUiState).dayChips

        for (chip in listOf(chips[1], chips[2], chips.last(), chips[0])) {
            viewModel.selectDay(chip.date)
            runCurrent()
        }
        assertEquals(1, repository.requests)
        assertEquals("An automatic failure shows no message", emptyList<ForecastLoadError>(), errors)

        val busy = ForecastLoadError.RateLimited(HOUR)
        viewModel.retryLoad()
        advanceTimeBy(HOUR - 1)
        runCurrent()
        assertEquals(1, repository.requests)
        assertEquals(listOf<ForecastLoadError>(busy), errors)
        assertEquals(busy, (viewModel.uiState.value as ForecastReadyUiState).refreshError)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(2, repository.requests)
    }

    @Test
    fun tappingADayOfTheStaleForecastKeepsTheRunningDownload() = runTest {
        var completed = 0
        val repository = ScriptedRepository(clock()) {
            snapshots.value = snapshot(LocalDate.of(2026, 7, 11), NOW - 10 * HOUR)
            delay(20_000)
            completed++
            snapshots.value = snapshot(LocalDate.of(2026, 7, 11), NOW)
        }
        val viewModel = createViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.setPlaceLocation(LOCATION)
        advanceTimeBy(5_000)
        val chips = (viewModel.uiState.value as ForecastReadyUiState).dayChips

        for (index in 1..4) {
            viewModel.selectDay(chips[index].date)
            advanceTimeBy(1_000)
        }
        assertTrue((viewModel.uiState.value as ForecastReadyUiState).isRefreshing)
        advanceTimeBy(20_000)

        assertEquals(1, repository.requests)
        assertEquals(1, completed)
        assertFalse((viewModel.uiState.value as ForecastReadyUiState).isStale)
    }

    @Test
    fun forecastHeldInMemoryIsShownForThreeDaysAtMost() = runTest {
        var online = true
        val repository = ScriptedRepository(clock()) {
            if (!online) throw IOException("Offline")
            snapshots.value = snapshot(LocalDate.of(2026, 7, 11), clock().nowMillis())
        }
        val viewModel = createViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        online = false

        advanceTimeBy(72 * HOUR)
        runCurrent()
        assertTrue(viewModel.uiState.value is ForecastReadyUiState)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(ForecastLoadError.Offline, (viewModel.uiState.value as ForecastErrorUiState).error)

        val requests = repository.requests
        advanceTimeBy(301_000)
        runCurrent()
        assertTrue("The refresh goes on", repository.requests > requests)
    }

    @Test
    fun ageMovesOnWhileTheScreenIsVisibleWithoutRequests() = runTest {
        val repository = RefreshRepository()
        val viewModel = createViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        fun state() = viewModel.uiState.value as ForecastReadyUiState
        assertEquals(ForecastAge(1, ForecastAgeUnit.MINUTES), state().age)
        val chart = state().thermicChart

        advanceTimeBy(7 * 60_000L)
        runCurrent()
        assertEquals(ForecastAge(7, ForecastAgeUnit.MINUTES), state().age)
        advanceTimeBy(HOUR)
        runCurrent()
        assertEquals(ForecastAge(1, ForecastAgeUnit.HOURS), state().age)
        assertSame("The charts are not prepared again", chart, state().thermicChart)
        assertFalse(state().isOutdated)
        assertTrue(repository.forceRefreshRequests.isEmpty())

        viewModel.retryLoad()
        runCurrent()
        assertTrue("A failed refresh marks the forecast", state().isOutdated)
    }

    @Test
    fun tappedDayIsSelectedWhileTheDeviceClockIsBehindTheForecast() = runTest {
        // Just after midnight at the location, with a device clock that is a few minutes slow.
        val clock = MovedClock(this, movedMillis = 12 * HOUR - 120_000)
        val repository = ScriptedRepository(clock) {
            snapshots.value = snapshot(LocalDate.of(2026, 7, 12), clock.nowMillis())
        }
        val viewModel = createViewModel(repository, clock = clock)
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        fun state() = viewModel.uiState.value as ForecastReadyUiState

        val tapped = listOf(2, 1, 0).map { index ->
            viewModel.selectDay(state().dayChips[index].date)
            runCurrent()
            state().dayChips[state().selectedDayIndex].date
        }

        assertEquals(listOf("2026-07-14", "2026-07-13", "2026-07-12"), tapped)
    }

    @Test
    fun forecastFromAClockThatWasAheadIsOutdatedAndRefreshed() = runTest {
        val clock = MovedClock(this, movedMillis = HOUR)
        var online = true
        val repository = ScriptedRepository(clock) {
            if (!online) throw IOException("Offline")
            snapshots.value = snapshot(LocalDate.of(2026, 7, 11), clock.nowMillis())
        }
        val viewModel = createViewModel(repository, clock = clock)
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        fun state() = viewModel.uiState.value as ForecastReadyUiState

        clock.movedMillis = HOUR - 5 * 60_000L
        advanceTimeBy(60_001)
        assertEquals("Five minutes are tolerated", 1, repository.requests)
        assertFalse(state().isOutdated)

        online = false
        clock.movedMillis = 0
        advanceTimeBy(60_001)
        assertEquals(2, repository.requests)
        assertTrue(state().isStale)

        online = true
        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(3, repository.requests)
        assertFalse(state().isOutdated)
    }

    @Test
    fun clockSetBackDoesNotExtendTheWaitTheServiceNamed() = runTest {
        val clock = MovedClock(this)
        val repository = ScriptedRepository(clock) {
            snapshots.value = snapshot(LocalDate.of(2026, 7, 11), NOW - 10 * HOUR)
            throw RemoteApiException(503, "Busy", retryAfterMillis = HOUR)
        }
        val viewModel = createViewModel(repository, clock = clock)
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.setPlaceLocation(LOCATION)
        runCurrent()

        clock.movedMillis = -6 * HOUR
        advanceTimeBy(HOUR - 1)
        viewModel.retryLoad()
        runCurrent()
        assertEquals(1, repository.requests)

        advanceTimeBy(2)
        assertEquals(2, repository.requests)
    }

    @Test
    fun restoredDay_isInTheFirstDownload() = runTest {
        val savedState = SavedStateHandle()
        val repository = ScriptedRepository(clock()) { snapshots.value = snapshot(LocalDate.of(2026, 7, 11), NOW) }
        createViewModel(repository, savedState = savedState).selectDay("2026-07-17")

        // Every download asks all days of the model, whichever day is restored.
        createViewModel(repository, savedState = savedState).setPlaceLocation(LOCATION)
        runCurrent()

        assertEquals(listOf(7), repository.requestedDays)
    }

    @Test
    fun restoredDayThatIsOver_becomesToday() = runTest {
        val savedState = SavedStateHandle()
        val repository = ScriptedRepository(clock()) { snapshots.value = snapshot(LocalDate.of(2026, 7, 11), NOW) }
        createViewModel(repository, savedState = savedState).selectDay("2026-07-10")

        val restored = createViewModel(repository, savedState = savedState)
        backgroundScope.launch { restored.uiState.collect {} }
        restored.setPlaceLocation(LOCATION)
        runCurrent()

        val state = restored.uiState.value as ForecastReadyUiState
        assertEquals("2026-07-11", state.dayChips[state.selectedDayIndex].date)
    }

    private fun TestScope.clock(): AppClock = MovedClock(this)

    private fun TestScope.createViewModel(
        repository: ForecastRepository,
        favoriteWritesSucceed: Boolean = true,
        clock: AppClock = clock(),
        savedState: SavedStateHandle = SavedStateHandle(),
        foehnStates: FoehnStateSource = FoehnStateSource { _, _ -> flowOf(null) },
    ): ForecastViewModel = forecastViewModel(
        repository = repository,
        clock = clock,
        savedState = savedState,
        favoriteWritesSucceed = favoriteWritesSucceed,
        foehnStates = foehnStates,
    ).also { viewModelStore.put("forecast", it) }

    private class RefreshRepository : ForecastRepository {
        private val snapshots = MutableStateFlow<ForecastSnapshot?>(snapshot(LocalDate.of(2026, 7, 11), NOW))
        val forceRefreshRequests = mutableListOf<Boolean>()
        var successfulRefreshes = 0
            private set


        override suspend fun loadForecast(
            place: SavedPlace,
            forceRefresh: Boolean,
            model: ForecastModel,
            forecastDays: Int,
        ): ForecastSnapshot {
            forceRefreshRequests += forceRefresh
            if (forceRefreshRequests.size == 1) throw IOException("Offline")
            successfulRefreshes++
            snapshots.value = requireNotNull(snapshots.value).let { snapshot ->
                snapshot.copy(updatedAtUtcMillis = snapshot.updatedAtUtcMillis + 1)
            }
            return requireNotNull(snapshots.value)
        }

        override val cacheGeneration: Flow<ForecastCacheGeneration> =
            flowOf(ForecastCacheGeneration(DataSourcePreference.REAL, 0))

        override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = snapshots.value

        override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = snapshots.value

        override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot): Flow<ForecastSnapshot> =
            flowOf(snapshot)
        override suspend fun clearAllCaches() { snapshots.value = null }
    }

    /** Every load succeeds with a forecast that starts yesterday. */
    private class StaleRepository(private val clock: AppClock) : ForecastRepository {
        private val snapshots = MutableStateFlow<ForecastSnapshot?>(null)
        var requests = 0
            private set


        override suspend fun loadForecast(
            place: SavedPlace,
            forceRefresh: Boolean,
            model: ForecastModel,
            forecastDays: Int,
        ): ForecastSnapshot {
            requests++
            snapshots.value = snapshot(LocalDate.of(2026, 7, 10), clock.nowMillis())
            return requireNotNull(snapshots.value)
        }

        override val cacheGeneration: Flow<ForecastCacheGeneration> =
            flowOf(ForecastCacheGeneration(DataSourcePreference.REAL, 0))

        override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = snapshots.value

        override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = snapshots.value

        override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot): Flow<ForecastSnapshot> =
            flowOf(snapshot)
        override suspend fun clearAllCaches() { snapshots.value = null }
    }

    /** Counts the downloads; [onLoad] publishes a forecast or fails. */
    private class ScriptedRepository(
        private val clock: AppClock,
        private val onLoad: suspend ScriptedRepository.() -> Unit,
    ) : ForecastRepository {
        val snapshots = MutableStateFlow<ForecastSnapshot?>(null)
        val requestedDays = mutableListOf<Int>()
        val requests get() = requestedDays.size


        override suspend fun loadForecast(
            place: SavedPlace,
            forceRefresh: Boolean,
            model: ForecastModel,
            forecastDays: Int,
        ): ForecastSnapshot {
            requestedDays += forecastDays
            onLoad()
            return requireNotNull(snapshots.value)
        }

        override val cacheGeneration: Flow<ForecastCacheGeneration> =
            flowOf(ForecastCacheGeneration(DataSourcePreference.REAL, 0))

        override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = snapshots.value

        override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = snapshots.value

        override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot): Flow<ForecastSnapshot> =
            flowOf(snapshot)
        override suspend fun clearAllCaches() { snapshots.value = null }
    }
}
