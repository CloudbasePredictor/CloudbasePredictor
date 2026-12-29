package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.data.remote.UnaskedLoad
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlinx.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ForecastLoadControllerTest {
    @Test
    fun aCurrentForecastGivenAtTheStartIsShownWithoutARequest() = runTest {
        var calls = 0
        val controller = ForecastLoadController(
            fetch = { _: Boolean -> ++calls },
            refreshAtMillis = { _: Int, _: Long -> 60_000 },
            nowMillis = { testScheduler.currentTime },
            initial = 0,
        )
        assertEquals(ForecastLoadController.State(value = 0), controller.state.value)

        backgroundScope.launch { controller.runAutoRefresh() }
        advanceTimeBy(59_999)
        runCurrent()
        assertEquals(0, calls)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, calls)
        assertEquals(ForecastLoadController.State(value = 1), controller.state.value)
    }

    @Test
    fun anExpiredForecastGivenAtTheStartIsRefreshedAtOnceWithoutALoad() = runTest {
        val forced = mutableListOf<Boolean>()
        val controller = ForecastLoadController(
            fetch = { force: Boolean ->
                forced += force
                "fresh"
            },
            refreshAtMillis = { value: String, now: Long -> if (value == "old") now - 1 else Long.MAX_VALUE },
            nowMillis = { testScheduler.currentTime },
            initial = "old",
        )

        backgroundScope.launch { controller.runAutoRefresh() }
        runCurrent()

        assertEquals(listOf(true), forced)
        assertEquals("fresh", controller.state.value.value)
    }

    @Test
    fun failedAutomaticRefreshKeepsForecastAndRetriesWithoutUserInput() = runTest {
        var calls = 0
        val controller = ForecastLoadController(
            fetch = { _: Boolean ->
                calls++
                if (calls == 2) error("Offline")
                calls
            },
            refreshAtMillis = { _: Int, now: Long -> now + 1_000 },
            nowMillis = { testScheduler.currentTime },
        )
        controller.load()
        backgroundScope.launch { controller.runAutoRefresh() }
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, controller.state.value.value)
        assertTrue(controller.state.value.failed)
        assertFalse(controller.state.value.isLoading)

        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(3, controller.state.value.value)
        assertFalse(controller.state.value.failed)
    }

    @Test
    fun failedDownloadShowsTheSavedForecastWithTheReasonUntilARefreshSucceeds() = runTest {
        var online = false
        val controller = ForecastLoadController(
            fetch = { _: Boolean -> if (online) "fresh" else throw IncompleteForecastDataException() },
            refreshAtMillis = { _: String, _: Long -> Long.MAX_VALUE },
            nowMillis = { testScheduler.currentTime },
            readSaved = { "saved" },
        )
        assertFalse(controller.load())
        assertEquals("saved", controller.state.value.value)
        assertEquals(ForecastLoadError.InvalidData, controller.state.value.error)
        assertFalse(controller.state.value.isLoading)

        online = true
        assertTrue(controller.load(forceRefresh = true))
        assertEquals(ForecastLoadController.State(value = "fresh"), controller.state.value)
    }

    @Test
    fun aReturnOfTheNetworkLoadsOnceWhatFailedWithoutIt() = runTest {
        var failure: Throwable? = IOException("offline")
        val forced = mutableListOf<Boolean>()
        val unasked = mutableListOf<Boolean>()
        val controller = ForecastLoadController(
            fetch = { force: Boolean ->
                forced += force
                unasked += (currentCoroutineContext()[UnaskedLoad] != null)
                failure?.let { throw it }
                "fresh"
            },
            refreshAtMillis = { _: String, _: Long -> Long.MAX_VALUE },
            nowMillis = { testScheduler.currentTime },
        )
        controller.load()
        assertEquals(ForecastLoadError.Offline, controller.state.value.error)

        // The first return is not one yet: the next one tries again, and then there is nothing left to load.
        controller.loadAfterOffline()
        assertEquals(2, forced.size)
        failure = null
        repeat(3) { controller.loadAfterOffline() }

        assertEquals(ForecastLoadController.State(value = "fresh"), controller.state.value)
        assertEquals(listOf(false, false, false), forced, "a forecast that is still current needs no download")
        assertEquals(listOf(false, true, true), unasked)
    }

    @Test
    fun aReturnOfTheNetworkDuringALoadLoadsAgainOnlyWhenThatLoadFails() = runTest {
        for (isFailing in listOf(true, false)) {
            var calls = 0
            val controller = ForecastLoadController(
                fetch = { _: Boolean ->
                    delay(10_000)
                    if (++calls == 1 && isFailing) throw IOException("offline")
                    "fresh"
                },
                refreshAtMillis = { _: String, _: Long -> Long.MAX_VALUE },
                nowMillis = { testScheduler.currentTime },
            )
            launch { controller.load() }
            runCurrent()

            repeat(2) { launch { controller.loadAfterOffline() } }
            advanceUntilIdle()

            assertEquals(ForecastLoadController.State(value = "fresh"), controller.state.value)
            assertEquals(if (isFailing) 2 else 1, calls)
        }
    }

    @Test
    fun aReturnOfTheNetworkChangesNothingAfterAnAnswerOfTheService() = runTest {
        var calls = 0
        val controller = ForecastLoadController<String>(
            fetch = { _ ->
                calls++
                throw RemoteApiException(429, "Refused", retryAfterMillis = 60_000)
            },
            refreshAtMillis = { _, _ -> Long.MAX_VALUE },
            nowMillis = { testScheduler.currentTime },
        )
        controller.load()

        controller.loadAfterOffline()

        assertEquals(1, calls)
    }

    @Test
    fun userRefreshWaitsForTheTimeTheServiceNamed() = runTest {
        var calls = 0
        val controller = ForecastLoadController(
            fetch = { _: Boolean ->
                if (++calls == 1) throw RemoteApiException(503, "Busy", retryAfterMillis = 3_600_000)
                "fresh"
            },
            refreshAtMillis = { _: String, _: Long -> Long.MAX_VALUE },
            nowMillis = { testScheduler.currentTime },
            readSaved = { "saved" },
        )
        val busy = ForecastLoadError.ServerError(503, 3_600_000)
        controller.load()
        backgroundScope.launch { controller.runAutoRefresh() }

        repeat(4) { assertEquals(busy, controller.refresh()) }
        advanceTimeBy(3_599_000)
        runCurrent()
        assertEquals(busy, controller.refresh())
        assertEquals(1, calls)
        assertEquals(busy, controller.state.value.error)

        advanceTimeBy(1_001)
        runCurrent()
        assertEquals(2, calls)
        assertEquals(ForecastLoadController.State(value = "fresh"), controller.state.value)
        assertNull(controller.refresh())
    }

    @Test
    fun clockSetBackDoesNotExtendTheWaitTheServiceNamed() = runTest {
        var calls = 0
        var movedMillis = 0L
        val controller = ForecastLoadController(
            fetch = { _: Boolean ->
                if (++calls == 1) throw RemoteApiException(429, "Too many requests", retryAfterMillis = 3_600_000)
                "fresh"
            },
            refreshAtMillis = { _: String, _: Long -> Long.MAX_VALUE },
            nowMillis = { testScheduler.currentTime + movedMillis },
            readSaved = { "saved" },
            timeSource = testTimeSource,
        )
        controller.load()
        movedMillis = -6 * 3_600_000L
        advanceTimeBy(3_599_999)
        assertEquals(ForecastLoadError.RateLimited(3_600_000), controller.refresh())
        assertEquals(1, calls)

        advanceTimeBy(1)
        runCurrent()
        assertNull(controller.refresh())
        assertEquals(2, calls)
    }

    @Test
    fun correctedClockMakesAForecastDueBeforeItsFirstDeadline() = runTest {
        var calls = 0
        var movedMillis = 3_600_000L
        val nowMillis = { testScheduler.currentTime + movedMillis }
        val controller = ForecastLoadController(
            fetch = { _: Boolean -> calls++; nowMillis() },
            refreshAtMillis = { fetchedAt: Long, now: Long ->
                forecastRefreshAtMillis(fetchedAt, expiresAtMillis = fetchedAt + 10_800_000, nowMillis = now)
            },
            nowMillis = nowMillis,
        )
        controller.load()
        backgroundScope.launch { controller.runAutoRefresh() }
        advanceTimeBy(120_001)
        assertEquals(1, calls)

        movedMillis = 0
        advanceTimeBy(120_001)
        assertEquals(2, calls)
    }

    @Test
    fun forecastStaysMarkedAsNotRefreshedWhileTheNextAttemptRuns() = runTest {
        var calls = 0
        val controller = ForecastLoadController(
            fetch = { _: Boolean ->
                if (++calls == 1) throw IncompleteForecastDataException()
                awaitCancellation()
            },
            refreshAtMillis = { _: String, _: Long -> Long.MAX_VALUE },
            nowMillis = { testScheduler.currentTime },
            readSaved = { "saved" },
        )
        controller.load()
        backgroundScope.launch { controller.refresh() }
        runCurrent()

        val expected = ForecastLoadController.State("saved", isLoading = true, error = ForecastLoadError.InvalidData)
        assertEquals(expected, controller.state.value)
    }

    @Test
    fun slowDownloadShowsTheSavedForecastMeanwhile() = runTest {
        val release = CompletableDeferred<String>()
        val controller = ForecastLoadController(
            fetch = { _: Boolean -> release.await() },
            refreshAtMillis = { _: String, _: Long -> Long.MAX_VALUE },
            nowMillis = { testScheduler.currentTime },
            readSaved = { "saved" },
        )
        val load = launch { controller.load() }
        advanceTimeBy(SAVED_FORECAST_GRACE_MILLIS)
        assertNull(controller.state.value.value)
        runCurrent()
        assertEquals(ForecastLoadController.State(value = "saved", isLoading = true), controller.state.value)

        release.complete("fresh")
        load.join()
        assertEquals(ForecastLoadController.State(value = "fresh"), controller.state.value)
    }

    @Test
    fun forecastThatStaysStaleAfterEachRefreshBacksOff() = runTest {
        var calls = 0
        val controller = ForecastLoadController(
            fetch = { _: Boolean -> ++calls },
            refreshAtMillis = { _: Int, _: Long -> 0 },
            nowMillis = { testScheduler.currentTime },
        )
        controller.load()
        backgroundScope.launch { controller.runAutoRefresh() }
        val callsPerStep = listOf(29_000L, 2_000L, 58_000L, 3_000L).map { step ->
            advanceTimeBy(step)
            runCurrent()
            calls
        }
        assertEquals(listOf(1, 2, 2, 3), callsPerStep)
    }

    @Test
    fun manualSuccessDuringBackoffReplacesOldSchedule() = runTest {
        var calls = 0
        val controller = ForecastLoadController(
            fetch = { _: Boolean ->
                calls++
                if (calls == 2) error("Offline")
                calls
            },
            refreshAtMillis = { value: Int, _: Long -> if (value == 1) 1_000 else 100_000 },
            nowMillis = { testScheduler.currentTime },
        )
        controller.load()
        backgroundScope.launch { controller.runAutoRefresh() }
        advanceTimeBy(1_000)
        runCurrent()
        controller.load(forceRefresh = true)
        runCurrent()
        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(3, calls)
        assertEquals(3, controller.state.value.value)
    }

    @Test
    fun overlappingManualAndAutomaticLoadsDoNotDuplicateFetch() = runTest {
        val release = CompletableDeferred<Int>()
        var calls = 0
        val controller = ForecastLoadController(
            fetch = { _: Boolean -> calls++; release.await() },
            refreshAtMillis = { _: Int, _: Long -> Long.MAX_VALUE },
            nowMillis = { testScheduler.currentTime },
        )
        val first = launch { controller.load() }
        runCurrent()
        assertFalse(controller.load(forceRefresh = true))
        assertEquals(1, calls)
        assertTrue(controller.state.value.isLoading)
        release.complete(7)
        first.join()
        assertEquals(7, controller.state.value.value)
        assertFalse(controller.state.value.isLoading)
    }

    @Test
    fun cancelledLoadDoesNotBecomeAnError() = runTest {
        val controller = ForecastLoadController<Int>(
            fetch = { awaitCancellation() },
            refreshAtMillis = { _, _ -> Long.MAX_VALUE },
            nowMillis = { testScheduler.currentTime },
        )
        val load = launch { controller.load() }
        runCurrent()
        load.cancel()
        load.join()
        assertNull(controller.state.value.value)
        assertFalse(controller.state.value.failed)
        assertFalse(controller.state.value.isLoading)
    }

    @Test
    fun initialFailureCanBeRetriedWithCacheBypassed() = runTest {
        val forceFlags = mutableListOf<Boolean>()
        val controller = ForecastLoadController(
            fetch = { force: Boolean ->
                forceFlags += force
                if (!force) error("Invalid cache")
                7
            },
            refreshAtMillis = { _: Int, _: Long -> Long.MAX_VALUE },
            nowMillis = { testScheduler.currentTime },
        )
        assertFalse(controller.load())
        assertNull(controller.state.value.value)
        assertTrue(controller.state.value.failed)
        assertTrue(controller.load(forceRefresh = true))
        assertEquals(listOf(false, true), forceFlags)
        assertEquals(7, controller.state.value.value)
    }

    @Test
    fun fetchFailingWithAnErrorEndsInARetryableLoadError() = runTest {
        var calls = 0
        val controller = ForecastLoadController(
            fetch = { _: Boolean ->
                calls++
                if (calls == 1) throw BrowserFetchError()
                7
            },
            refreshAtMillis = { _: Int, _: Long -> Long.MAX_VALUE },
            nowMillis = { testScheduler.currentTime },
        )
        assertFalse(controller.load())
        assertTrue(controller.state.value.failed)
        assertFalse(controller.state.value.isLoading)
        assertTrue(controller.load(forceRefresh = true))
        assertEquals(7, controller.state.value.value)
    }

    @Test
    fun failedManualRefreshRetriesBeforeTheNextModelRun() = runTest {
        var calls = 0
        val controller = ForecastLoadController(
            fetch = { _: Boolean ->
                calls++
                if (calls == 2) error("Offline")
                calls
            },
            refreshAtMillis = { _: Int, _: Long -> 1_000_000 },
            nowMillis = { testScheduler.currentTime },
        )
        controller.load()
        backgroundScope.launch { controller.runAutoRefresh() }
        controller.load(forceRefresh = true)
        runCurrent()
        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(3, controller.state.value.value)
        assertFalse(controller.state.value.failed)
    }

    @Test
    fun repeatedControllerFailuresReachTheRetryCapAndStillRecover() = runTest {
        val attempts = mutableListOf<Long>()
        val controller = ForecastLoadController(
            fetch = { _: Boolean ->
                attempts += testScheduler.currentTime
                if (attempts.size in 2..7) error("Offline")
                attempts.size
            },
            refreshAtMillis = { value: Int, _: Long -> if (value == 1) 1_000 else 9_000_000 },
            nowMillis = { testScheduler.currentTime },
        )
        controller.load()
        backgroundScope.launch { controller.runAutoRefresh() }
        advanceTimeBy(1_051_001)
        runCurrent()
        assertEquals(listOf(0L, 1_000L, 31_000L, 91_000L, 211_000L, 451_000L, 751_000L, 1_051_000L), attempts)
        assertEquals(8, controller.state.value.value)
        assertFalse(controller.state.value.failed)
    }

    @Test
    fun unchangedSuccessfulResultStillSchedulesTheNextRefresh() = runTest {
        var calls = 0
        val controller = ForecastLoadController(
            fetch = { _: Boolean -> calls++; "same forecast" },
            refreshAtMillis = { _: String, now: Long -> now + 1_000 },
            nowMillis = { testScheduler.currentTime },
        )
        controller.load()
        backgroundScope.launch { controller.runAutoRefresh() }
        advanceTimeBy(2_001)
        runCurrent()
        assertEquals(3, calls)
        assertEquals("same forecast", controller.state.value.value)
    }
}

// Browser engines report a failed fetch as a Kotlin Error, not an Exception.
private class BrowserFetchError : Error("Fail to fetch")
