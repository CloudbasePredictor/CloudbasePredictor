package com.cloudbasepredictor.ui.screens.forecast

import androidx.lifecycle.ViewModelStore
import com.cloudbasepredictor.data.foehn.FoehnStateSource
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.LOCATION
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.MovedClock
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.ReadyForecasts
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.forecastViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

/** A forecast that failed without the network loads by itself when the network is back. */
@OptIn(ExperimentalCoroutinesApi::class)
class NetworkReturnViewModelTest {
    private val viewModelStore = ViewModelStore()
    private val isOnline = MutableStateFlow(false)
    private val isWatched get() = isOnline.subscriptionCount.value > 0

    /** Why a load fails now, or null when it works. */
    private var failure: Throwable? = IOException("offline")
    private var loadMillis = 0L
    private var requests = 0
    private var foehnRetries = 0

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
    fun aForecastOpenedOfflineLoadsOnceWhenTheNetworkComes() = runTest {
        val viewModel = openForecast()
        assertEquals(ForecastLoadError.Offline, (viewModel.uiState.value as ForecastErrorUiState).error)
        assertEquals(1, requests)

        failure = null
        isOnline.value = true
        wait(3_000)

        assertTrue(viewModel.uiState.value is ForecastReadyUiState)
        assertEquals(2, requests)
        assertEquals(1, foehnRetries)

        goOffline()
        isOnline.value = true
        wait(60_000)
        assertEquals("nothing is left to load", 2, requests)
    }

    @Test
    fun aFlickeringNetworkSendsNoSeriesOfRequests() = runTest {
        openForecast()

        repeat(20) {
            isOnline.value = true
            wait(1_000)
            goOffline()
        }
        assertEquals("a network that does not stay is no return", 1, requests)

        // For 36 seconds it stays a little longer each time, but every load fails.
        repeat(6) {
            isOnline.value = true
            wait(5_000)
            goOffline()
        }

        assertEquals("at most one load in 30 seconds", 3, requests)
    }

    @Test
    fun withoutALossNothingLoads() = runTest {
        isOnline.value = true
        openForecast()

        wait(120_000)

        assertEquals(1, requests)
        assertEquals(0, foehnRetries)
    }

    @Test
    fun aForecastThatFailedForAnotherReasonDoesNotLoad() = runTest {
        failure = RemoteApiException(503, "Busy", retryAfterMillis = null)
        openForecast()

        isOnline.value = true
        wait(60_000)

        assertEquals(1, requests)
    }

    @Test
    fun aReturnInTheBackgroundIsCaughtUpWhenTheScreenIsShownAgain() = runTest {
        val viewModel = openForecast()
        assertTrue(isWatched)

        viewModel.setScreenStarted(false)
        runCurrent()
        assertTrue("nobody watches the network in the background", !isWatched)
        failure = null
        isOnline.value = true
        wait(60_000)
        assertEquals(1, requests)

        viewModel.setScreenStarted(true)
        wait(3_000)

        assertEquals(2, requests)
    }

    @Test
    fun aFirstLoadThatFailsInTheBackgroundIsCaughtUpToo() = runTest {
        isOnline.value = true
        loadMillis = 10_000
        val viewModel = openForecast()
        viewModel.setScreenStarted(false)
        wait(20_000)
        assertEquals(1, requests)

        failure = null
        viewModel.setScreenStarted(true)
        wait(20_000)

        assertTrue(viewModel.uiState.value is ForecastReadyUiState)
        assertEquals(2, requests)
    }

    @Test
    fun aLoadThatFailsAfterTheReturnIsRepeated() = runTest {
        loadMillis = 10_000
        val viewModel = openForecast()

        isOnline.value = true
        wait(5_000)
        assertEquals(1, requests)
        wait(6_000)
        failure = null
        wait(10_000)

        assertTrue(viewModel.uiState.value is ForecastReadyUiState)
        assertEquals(2, requests)
    }

    @Test
    fun aLossSeenOnlyInTheBackgroundAfterAFailureOnScreenIsCaughtUp() = runTest {
        isOnline.value = true
        val viewModel = openForecast()
        viewModel.setScreenStarted(false)
        runCurrent()
        goOffline()
        failure = null
        isOnline.value = true
        wait(60_000)
        assertEquals(1, requests)

        viewModel.setScreenStarted(true)
        wait(3_000)

        assertTrue(viewModel.uiState.value is ForecastReadyUiState)
        assertEquals(2, requests)
    }

    @Test
    fun aLoadThatFailsOnScreenAfterALossInTheBackgroundIsRepeatedOnce() = runTest {
        isOnline.value = true
        loadMillis = 10_000
        val viewModel = openForecast()
        viewModel.setScreenStarted(false)
        runCurrent()
        goOffline()
        isOnline.value = true
        viewModel.setScreenStarted(true)
        wait(8_000)
        assertEquals("the first load still runs", 1, requests)

        wait(600_000)

        assertEquals("the second load failed too and is not repeated", 2, requests)
    }

    @Test
    fun loadsThatKeepFailingOnlineRepeatOncePerShowingAndInterval() = runTest {
        isOnline.value = true
        val viewModel = openForecast()

        // Within 60 seconds the screen is shown again 12 times.
        repeat(12) {
            viewModel.setScreenStarted(false)
            wait(1_000)
            viewModel.setScreenStarted(true)
            wait(4_000)
        }
        assertEquals("at most one load in 30 seconds", 3, requests)

        wait(600_000)
        val shown = requests
        assertTrue("one more at most for the last showing", shown <= 4)
        wait(600_000)
        assertEquals(shown, requests)
    }

    @Test
    fun afterARunningLoadANewOneStartsOnlyOnScreen() = runTest {
        loadMillis = 10_000
        val viewModel = openForecast()
        isOnline.value = true
        wait(5_000)
        viewModel.setScreenStarted(false)
        wait(60_000)
        assertEquals(1, requests)

        failure = null
        viewModel.setScreenStarted(true)
        wait(20_000)

        assertTrue(viewModel.uiState.value is ForecastReadyUiState)
        assertEquals(2, requests)
    }

    private fun TestScope.openForecast(): ForecastViewModel {
        val viewModel = forecastViewModel(
            repository = object : ForecastRepository by ReadyForecasts {
                override suspend fun loadForecast(
                    place: SavedPlace,
                    forceRefresh: Boolean,
                    model: ForecastModel,
                    forecastDays: Int,
                ): ForecastSnapshot {
                    requests++
                    delay(loadMillis)
                    failure?.let { throw it }
                    return ReadyForecasts.loadForecast(place, forceRefresh, model, forecastDays)
                }
            },
            clock = MovedClock(this),
            foehnStates = object : FoehnStateSource {
                override fun observe(latitude: Double, longitude: Double) = flowOf(null)
                override fun retryFailed() = Unit
                override fun retryAfterOffline() {
                    foehnRetries++
                }
            },
            networkConnection = { isOnline },
        )
        viewModelStore.put("forecast", viewModel)
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.setScreenStarted(true)
        viewModel.setPlaceLocation(LOCATION)
        runCurrent()
        return viewModel
    }

    private fun TestScope.wait(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    private fun TestScope.goOffline() {
        isOnline.value = false
        wait(1_000)
    }
}
