package com.cloudbasepredictor.ui.screens.forecast

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastAgeUnit
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.ForecastModelRepository
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.forecast.ForecastViewportRepository
import com.cloudbasepredictor.data.forecast.InMemoryForecastModeRepository
import com.cloudbasepredictor.data.forecast.refreshAtMillis
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.map.MapLayerRepository
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.data.remote.PressureLevelPoint
import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.data.time.AppClock
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.UnitSettingsRepository
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.DailyForecast
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.text.AppStringResources
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.testTimeSource
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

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
    fun dayTapsNeitherRepeatARateLimitedDownloadNorCutTheNamedWaitShort() = runTest {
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

        // The last chip is a day that the stale forecast does not contain.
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

        // A first download has six days, and the restored one is the seventh and last of the model.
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

    /** A wall clock that can be set while the time since the start goes on evenly. */
    private class MovedClock(private val scope: TestScope, var movedMillis: Long = 0) : AppClock {
        override fun nowMillis() = NOW + scope.testScheduler.currentTime + movedMillis
        override val timeSource get() = scope.testTimeSource
    }

    private fun TestScope.createViewModel(
        repository: ForecastRepository,
        favoriteWritesSucceed: Boolean = true,
        clock: AppClock = clock(),
        savedState: SavedStateHandle = SavedStateHandle(),
    ): ForecastViewModel = ForecastViewModel(
        forecastRepository = repository,
        placeRepository = object : PlaceRepository {
            override val selectedPlace = MutableStateFlow<SavedPlace?>(null)
            override fun observeSavedPlaces() = flowOf(emptyList<SavedPlace>())
            override fun observeFavoritePlaces() = flowOf(emptyList<SavedPlace>())
            override suspend fun saveAndSelectPlace(place: SavedPlace) { selectedPlace.value = place }
            override suspend fun saveFavorite(placeId: String, name: String) = favoriteWritesSucceed
            override suspend fun saveFavoritePlace(place: SavedPlace) = favoriteWritesSucceed
            override suspend fun deleteFavorite(placeId: String) = favoriteWritesSucceed
            override suspend fun selectPlace(place: SavedPlace) { selectedPlace.value = place }
        },
        forecastModeRepository = InMemoryForecastModeRepository(),
        forecastModelRepository = object : ForecastModelRepository {
            override val selectedModel = MutableStateFlow(MODEL)
            override fun selectModel(model: ForecastModel) { selectedModel.value = model }
        },
        forecastViewportRepository = object : ForecastViewportRepository {
            override val visibleTopAltitudeKm = MutableStateFlow(4f)
            override fun setVisibleTopAltitudeKm(value: Float) { visibleTopAltitudeKm.value = value }
        },
        mapLayerRepository = object : MapLayerRepository {
            override val selectedLayer = MutableStateFlow(MapLayerPreference.OPENFREEMAP)
            override fun selectLayer(layer: MapLayerPreference) { selectedLayer.value = layer }
        },
        unitSettingsRepository = object : UnitSettingsRepository {
            override val unitPreset = MutableStateFlow(UnitPreset.METRIC_KMH)
            override val displayUnits = MutableStateFlow(UnitPreset.METRIC_KMH.resolveDisplayUnits())
            override fun setUnitPreset(unitPreset: UnitPreset) {
                this.unitPreset.value = unitPreset
                displayUnits.value = unitPreset.resolveDisplayUnits()
            }
        },
        stringResources = object : AppStringResources {
            override fun getString(resId: Int) = "res:$resId"
            override fun getString(resId: Int, vararg formatArgs: Any) = "res:$resId ${formatArgs.joinToString()}"
            override fun formatWeekday(isoDate: String) = "weekday:$isoDate"
            override fun formatDayMonth(isoDate: String) = "date:$isoDate"
        },
        clock = clock,
        savedState = savedState,
    ).also { viewModelStore.put("forecast", it) }

    private class RefreshRepository : ForecastRepository {
        private val snapshots = MutableStateFlow<ForecastSnapshot?>(snapshot(LocalDate.of(2026, 7, 11), NOW))
        val forceRefreshRequests = mutableListOf<Boolean>()
        var successfulRefreshes = 0
            private set

        override fun observeForecast(placeId: String, model: ForecastModel) = snapshots
        // The cached window stays usable throughout the test, including after the failed refresh.
        override fun isCached(placeId: String, model: ForecastModel, minimumForecastDays: Int) = true
        override fun isFullyCached(placeId: String, model: ForecastModel) = true

        override suspend fun loadForecast(
            place: SavedPlace,
            forceRefresh: Boolean,
            model: ForecastModel,
            forecastDays: Int,
        ) {
            forceRefreshRequests += forceRefresh
            if (forceRefreshRequests.size == 1) throw IOException("Offline")
            successfulRefreshes++
            snapshots.value = requireNotNull(snapshots.value).let { snapshot ->
                snapshot.copy(updatedAtUtcMillis = snapshot.updatedAtUtcMillis + 1)
            }
        }

        override suspend fun cleanupOldForecasts(cutoffMillis: Long) = Unit
        override suspend fun clearAllCaches() { snapshots.value = null }
    }

    /** Every load succeeds with a forecast that starts yesterday. */
    private class StaleRepository(private val clock: AppClock) : ForecastRepository {
        private val snapshots = MutableStateFlow<ForecastSnapshot?>(null)
        var requests = 0
            private set

        override fun observeForecast(placeId: String, model: ForecastModel) = snapshots
        override fun isCached(placeId: String, model: ForecastModel, minimumForecastDays: Int) = false
        override fun isFullyCached(placeId: String, model: ForecastModel) = false

        override suspend fun loadForecast(
            place: SavedPlace,
            forceRefresh: Boolean,
            model: ForecastModel,
            forecastDays: Int,
        ) {
            requests++
            snapshots.value = snapshot(LocalDate.of(2026, 7, 10), clock.nowMillis())
        }

        override suspend fun cleanupOldForecasts(cutoffMillis: Long) = Unit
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

        override fun observeForecast(placeId: String, model: ForecastModel) = snapshots
        override fun isCached(placeId: String, model: ForecastModel, minimumForecastDays: Int): Boolean =
            snapshots.value?.let { clock.nowMillis() < it.refreshAtMillis(model, clock.nowMillis()) } ?: false
        override fun isFullyCached(placeId: String, model: ForecastModel) = false

        override suspend fun loadForecast(
            place: SavedPlace,
            forceRefresh: Boolean,
            model: ForecastModel,
            forecastDays: Int,
        ) {
            requestedDays += forecastDays
            onLoad()
        }

        override suspend fun cleanupOldForecasts(cutoffMillis: Long) = Unit
        override suspend fun clearAllCaches() { snapshots.value = null }
    }

    private companion object {
        const val HOUR = 3_600_000L
        /** 2026-07-11 12:00 UTC. */
        const val NOW = 1_783_771_200_000L
        val MODEL = ForecastModel.ICON_SEAMLESS
        val LOCATION = PlaceLocation(46.5582, 7.8354, "Interlaken")

        fun snapshot(firstDate: LocalDate, now: Long): ForecastSnapshot {
            val days = (0L..5L).map { offset ->
                DailyForecast(firstDate.plusDays(offset).toString(), 22.0, 11.0, 1)
            }
            val data = HourlyForecastData(
                latitude = LOCATION.latitude,
                longitude = LOCATION.longitude,
                elevation = 580.0,
                timezone = "UTC",
                dailyForecasts = days,
                hourlyPoints = days.map { day ->
                    HourlyPoint(
                        date = day.date,
                        hour = 12,
                        temperature2mC = 22.0,
                        dewPoint2mC = 11.0,
                        surfacePressureHpa = 950.0,
                        windSpeed10mKmh = 12.0,
                        windDirection10mDeg = 240.0,
                        cloudCoverLowPercent = 20.0,
                        cloudCoverMidPercent = 30.0,
                        cloudCoverHighPercent = 10.0,
                        precipitationMm = 0.0,
                        precipitationProbabilityPercent = 5.0,
                        capeJKg = 250.0,
                        freezingLevelHeightM = 2_800.0,
                        shortwaveRadiationWm2 = 550.0,
                        isDay = 1.0,
                        pressureLevels = listOf(
                            PressureLevelPoint(
                                pressureHpa = 850,
                                temperatureC = 9.0,
                                dewPointC = 4.0,
                                geopotentialHeightM = 1_450.0,
                                windSpeedKmh = 20.0,
                                windDirectionDeg = 250.0,
                            ),
                        ),
                    )
                },
            )
            return ForecastSnapshot(days, now, data, MODEL, forecastDays = days.size)
        }
    }
}
