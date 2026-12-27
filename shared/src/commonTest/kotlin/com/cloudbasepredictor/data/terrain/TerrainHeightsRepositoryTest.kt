package com.cloudbasepredictor.data.terrain

import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.data.storage.KeyValueStorage
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository.Companion.MAX_PLACES
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class TerrainHeightsRepositoryTest {
    private val storage = InMemoryKeyValueStorage()
    private val favorites = mutableListOf<SavedPlace>()
    private var requests = 0
    private var answer: suspend () -> List<Double>? = { HEIGHTS }

    @Test
    fun heightsOfANewPlaceFollowOnceAndAreKeptForGood() = runTest {
        val repository = repository()
        val seen = mutableListOf<PlaceTerrain>()
        backgroundScope.launch { repository.observe(LATITUDE, LONGITUDE).toList(seen) }
        runCurrent()
        assertEquals(listOf(PlaceTerrain(null), PlaceTerrain(HEIGHTS)), seen)

        show(repository)
        // Another start of the app, and a position that rounds to the same place.
        val restarted = repository()
        show(restarted, LATITUDE + 0.00001)

        assertEquals(HEIGHTS, restarted.saved(LATITUDE, LONGITUDE))
        assertEquals(1, requests)
    }

    @Test
    fun heightsAreAskedForWhileTheForecastDownloads() = runTest {
        val repository = repository()

        repository.askWithForecast(LATITUDE, LONGITUDE)
        runCurrent()

        assertEquals(HEIGHTS, repository.saved(LATITUDE, LONGITUDE))
        show(repository)
        repository.askWithForecast(LATITUDE, LONGITUDE)
        runCurrent()
        assertEquals(1, requests)
    }

    @Test
    fun flatLandIsKnownWithoutARequestAndUnknownCellsStayUnknown() = runTest {
        val repository = repository()

        assertEquals(FLAT_TERRAIN_HEIGHTS, repository.saved(52.4, 13.1))
        assertEquals(PlaceTerrain(FLAT_TERRAIN_HEIGHTS), repository.observe(52.4, 13.1).first())
        repository.askWithForecast(52.4, 13.1)
        assertNull(repository.saved(84.5, 13.1))
        show(repository, 84.5)
        assertEquals(PlaceTerrain(null), repository.current(84.5, 13.1))
        assertNull(repository.awaitHeights(84.5, 13.1))
        repository.askWithForecast(84.5, 13.1)
        runCurrent()

        assertEquals(0, requests)
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test
    fun heightsSavedFromTheEarlierServiceStayValidAlsoOnFlatLand() = runTest {
        storage.putString(
            "terrain_heights",
            """{"place:46.5000:7.8000":${List(25) { 200.0 }},"place:52.4000:13.1000":${List(25) { 300.0 }}}""",
        )
        val repository = repository()

        assertEquals(List(25) { 200.0 }, repository.saved(LATITUDE, LONGITUDE))
        assertEquals(List(25) { 300.0 }, repository.saved(52.4, 13.1))
        show(repository)
        assertEquals(0, requests)
    }

    @Test
    fun forecastsOfOnePlaceAtOnceShareTheRequest() = runTest {
        val gate = CompletableDeferred<List<Double>?>()
        answer = { gate.await() }
        val repository = repository()

        repository.askWithForecast(LATITUDE, LONGITUDE)
        show(repository)
        repository.askWithForecast(LATITUDE, LONGITUDE)
        runCurrent()
        assertEquals(1, requests)

        gate.complete(HEIGHTS)
        runCurrent()
        assertEquals(HEIGHTS, repository.saved(LATITUDE, LONGITUDE))
        assertEquals(1, requests)
    }

    @Test
    fun answerIsKeptWhenThePlaceIsLeftMeanwhile() = runTest {
        val gate = CompletableDeferred<List<Double>?>()
        answer = { gate.await() }
        val repository = repository()
        val shown = backgroundScope.launch { repository.observe(LATITUDE, LONGITUDE).collect {} }
        runCurrent()

        shown.cancel()
        gate.complete(HEIGHTS)
        runCurrent()

        assertEquals(HEIGHTS, repository.saved(LATITUDE, LONGITUDE))
    }

    @Test
    fun theListOfPlacesGoesOnAtOnceAfterAFailureAndSoonWithoutAnAnswer() = runTest {
        answer = { null }
        val repository = repository()

        assertNull(repository.awaitHeights(LATITUDE, LONGITUDE))
        assertEquals(0L, testScheduler.currentTime)

        answer = { CompletableDeferred<List<Double>?>().await() }
        repository.askWithForecast(LATITUDE, LONGITUDE)
        assertNull(repository.awaitHeights(LATITUDE, LONGITUDE))
        assertEquals(TerrainHeightsRepository.AWAIT_MILLIS, testScheduler.currentTime)
        assertEquals(2, requests)
    }

    @Test
    fun missingFromTheFailureUntilTheHeightsAreThere() = runTest {
        val answers = List(3) { CompletableDeferred<List<Double>?>() }
        answer = { answers[requests - 1].await() }
        val repository = repository()
        val seen = mutableListOf<PlaceTerrain>()
        backgroundScope.launch { repository.observe(LATITUDE, LONGITUDE).toList(seen) }
        runCurrent()
        // The first request is on its way: nothing is wrong yet.
        assertEquals(listOf(PlaceTerrain(null)), seen)

        answers[0].complete(null)
        runCurrent()
        assertEquals(PlaceTerrain(null, isMissing = true), seen.last())

        // The mark stays through the next request and its failure.
        advanceTimeBy(30.seconds)
        runCurrent()
        assertEquals(2, requests)
        answers[1].complete(null)
        advanceTimeBy(1.minutes)
        runCurrent()
        assertEquals(3, requests)
        answers[2].complete(HEIGHTS)
        runCurrent()

        assertEquals(
            listOf(PlaceTerrain(null), PlaceTerrain(null, isMissing = true), PlaceTerrain(HEIGHTS)),
            seen,
        )
        advanceTimeBy(1.hours)
        assertEquals(3, requests)
    }

    @Test
    fun aShownPlaceAsksAgainAfterEachFailureLaterAndLater() = runTest {
        val asked = mutableListOf<Long>()
        answer = {
            asked += testScheduler.currentTime / 1000
            null
        }
        val repository = repository()

        backgroundScope.launch { repository.observe(LATITUDE, LONGITUDE).collect {} }
        advanceTimeBy(20.minutes)

        assertEquals(listOf<Long>(0, 30, 90, 210, 450, 750, 1050), asked)
    }

    @Test
    fun aHiddenForecastAsksForNothingAndTheWaitGoesOn() = runTest {
        answer = { null }
        val repository = repository()
        show(repository)
        assertEquals(1, requests)

        // Shown again too early, also another place of the same cell, by the screen and by the list.
        advanceTimeBy(20.seconds)
        show(repository)
        show(repository, placeLatitude(1))
        assertNull(repository.awaitHeights(LATITUDE, LONGITUDE))
        assertTrue(repository.current(placeLatitude(1), LONGITUDE).isMissing)
        assertEquals(1, requests)

        advanceTimeBy(1.hours)
        assertEquals(1, requests)
        show(repository)
        assertEquals(2, requests)
    }

    @Test
    fun aNewForecastAsksAtOnceAlsoDuringTheWait() = runTest {
        answer = { null }
        val repository = repository()
        backgroundScope.launch { repository.observe(LATITUDE, LONGITUDE).collect {} }
        runCurrent()

        answer = { HEIGHTS }
        repository.askWithForecast(LATITUDE, LONGITUDE)
        runCurrent()

        assertEquals(PlaceTerrain(HEIGHTS), repository.current(LATITUDE, LONGITUDE))
        advanceTimeBy(1.hours)
        assertEquals(2, requests)
    }

    @Test
    fun aShownPlaceGetsItsHeightsAsSoonAsAnotherOneOfItsCellDoes() = runTest {
        answer = { null }
        val repository = repository()
        val seen = mutableListOf<PlaceTerrain>()
        backgroundScope.launch { repository.observe(LATITUDE, LONGITUDE).toList(seen) }
        advanceTimeBy(451.seconds)
        assertEquals(5, requests)

        answer = { HEIGHTS }
        repository.askWithForecast(placeLatitude(1), LONGITUDE)
        runCurrent()

        // Never without both the heights and the mark.
        assertEquals(
            listOf(PlaceTerrain(null), PlaceTerrain(null, isMissing = true), PlaceTerrain(HEIGHTS)),
            seen,
        )
        assertEquals(7, requests)
    }

    @Test
    fun aShownPlaceKeepsAskingWhileAnotherOneOfItsCellFailsToo() = runTest {
        answer = { null }
        val repository = repository()
        backgroundScope.launch { repository.observe(LATITUDE, LONGITUDE).collect {} }
        backgroundScope.launch { repository.observe(placeLatitude(1), LONGITUDE).collect {} }
        advanceTimeBy(1.hours)
        repository.askWithForecast(placeLatitude(1), LONGITUDE)
        runCurrent()

        answer = { HEIGHTS }
        advanceTimeBy(5.minutes)
        runCurrent()

        assertEquals(HEIGHTS, repository.saved(LATITUDE, LONGITUDE))
        assertEquals(HEIGHTS, repository.saved(placeLatitude(1), LONGITUDE))
    }

    @Test
    fun asksOfTheUserDuringTheWaitLeaveItAsItIs() = runTest {
        val asked = mutableListOf<Long>()
        answer = {
            asked += testScheduler.currentTime / 1000
            null
        }
        val repository = repository()
        backgroundScope.launch { repository.observe(LATITUDE, LONGITUDE).collect {} }
        runCurrent()
        repeat(4) {
            repository.askWithForecast(LATITUDE, LONGITUDE)
            runCurrent()
        }
        advanceTimeBy(5.minutes)
        assertEquals(listOf<Long>(0, 0, 0, 0, 0, 30, 90, 210), asked)

        // One that succeeds ends the wait and the asking.
        answer = { HEIGHTS }
        repository.askWithForecast(LATITUDE, LONGITUDE)
        advanceTimeBy(1.hours)
        assertEquals(PlaceTerrain(HEIGHTS), repository.current(LATITUDE, LONGITUDE))
        assertEquals(9, requests)
    }

    @Test
    fun anAskOfTheUserThatOutlastsTheWaitIsTheNextAutomaticOne() = runTest {
        answer = { null }
        val repository = repository()
        backgroundScope.launch { repository.observe(LATITUDE, LONGITUDE).collect {} }
        advanceTimeBy(20.seconds)
        val slow = CompletableDeferred<List<Double>?>()
        answer = { slow.await() }
        repository.askWithForecast(LATITUDE, LONGITUDE)
        advanceTimeBy(20.seconds)
        assertEquals(2, requests)

        answer = { null }
        slow.complete(null)
        advanceTimeBy(59.seconds)
        assertEquals(2, requests)
        advanceTimeBy(2.seconds)
        assertEquals(3, requests)
    }

    @Test
    fun aBrokenDownloadIsAFailureLikeAnyOther() = runTest {
        answer = { throw NotImplementedError("an Error, like one of no memory") }
        val repository = repository(survivingScope())
        val seen = mutableListOf<PlaceTerrain>()
        backgroundScope.launch { repository.observe(LATITUDE, LONGITUDE).toList(seen) }
        advanceTimeBy(20.minutes)

        assertEquals(7, requests)
        assertEquals(PlaceTerrain(null, isMissing = true), seen.last())
    }

    @Test
    fun heightsThatCannotBeSavedAreAFailureToo() = runTest {
        val full = object : KeyValueStorage by storage {
            override fun putString(key: String, value: String): Unit = throw IllegalStateException("full")
        }
        val repository = repository(survivingScope(), full)
        backgroundScope.launch { repository.observe(LATITUDE, LONGITUDE).collect {} }
        advanceTimeBy(20.minutes)

        assertEquals(7, requests)
        assertTrue(repository.current(LATITUDE, LONGITUDE).isMissing)
    }

    @Test
    fun theEndOfTheScopeIsNoFailure() = runTest {
        answer = { CompletableDeferred<List<Double>?>().await() }
        val scope = survivingScope()
        val repository = repository(scope)
        repository.askWithForecast(LATITUDE, LONGITUDE)
        runCurrent()
        scope.cancel()
        runCurrent()

        assertFalse(repository.current(LATITUDE, LONGITUDE).isMissing)
    }

    @Test
    fun aFailedRequestOfTwoPlacesOfACellCountsOnce() = runTest {
        val gate = CompletableDeferred<List<Double>?>()
        answer = { gate.await() }
        val repository = repository()
        repository.askWithForecast(LATITUDE, LONGITUDE)
        repository.askWithForecast(placeLatitude(1), LONGITUDE)
        runCurrent()
        gate.complete(null)
        runCurrent()
        assertEquals(2, requests)

        answer = { HEIGHTS }
        advanceTimeBy(30.seconds)
        show(repository)

        assertEquals(HEIGHTS, repository.saved(LATITUDE, LONGITUDE))
    }

    @Test
    fun aPlaceThatLeftTheFullStoreIsAskedForAgain() = runTest {
        val repository = repository()
        repeat(MAX_PLACES + 1) { show(repository, placeLatitude(it)) }
        assertNull(repository.saved(placeLatitude(0), LONGITUDE))

        show(repository, placeLatitude(0))

        assertNotNull(repository.saved(placeLatitude(0), LONGITUDE))
        assertEquals(MAX_PLACES + 2, requests)
    }

    @Test
    fun oldestPlacesGoFirstButFavoritesStay() = runTest {
        val repository = repository()
        favorites += SavedPlace("any id", "Favorite", placeLatitude(0), LONGITUDE)

        repeat(MAX_PLACES + 2) { show(repository, placeLatitude(it)) }

        assertNotNull(repository.saved(placeLatitude(0), LONGITUDE))
        assertNull(repository.saved(placeLatitude(1), LONGITUDE))
        assertNull(repository.saved(placeLatitude(2), LONGITUDE))
        assertNotNull(repository.saved(placeLatitude(3), LONGITUDE))
        assertNotNull(repository.saved(placeLatitude(MAX_PLACES + 1), LONGITUDE))
    }

    @Test
    fun newPlaceIsKeptAmongFavoritesOnly() = runTest {
        repeat(MAX_PLACES) { favorites += SavedPlace("$it", "Favorite", placeLatitude(it), LONGITUDE) }
        val repository = repository()

        repeat(MAX_PLACES + 1) { show(repository, placeLatitude(it)) }

        assertNull(repository.saved(placeLatitude(0), LONGITUDE))
        assertNotNull(repository.saved(placeLatitude(MAX_PLACES), LONGITUDE))
    }

    @Test
    fun unreadableStorageIsAskedForAgain() = runTest {
        storage.putString("terrain_heights", "{not json")
        val repository = repository()

        show(repository)

        assertEquals(HEIGHTS, repository().saved(LATITUDE, LONGITUDE))
    }

    @Test
    fun incompleteHeightsAreAskedForAgain() = runTest {
        show(repository())
        val stored = assertNotNull(storage.getString("terrain_heights"))
        storage.putString("terrain_heights", stored.replace("[100.0,", "["))
        val repository = repository()
        assertNull(repository.saved(LATITUDE, LONGITUDE))

        show(repository)

        assertEquals(2, requests)
        assertEquals(HEIGHTS, repository.saved(LATITUDE, LONGITUDE))
    }

    /** All in one cell that has a file. */
    private fun placeLatitude(index: Int) = 46 + index / 1000.0

    /** Like the scope of the app: an error of one request ends only that request. */
    private fun TestScope.survivingScope() = CoroutineScope(
        backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext[Job]) +
            CoroutineExceptionHandler { _, _ -> },
    )

    private fun TestScope.repository(
        scope: CoroutineScope = backgroundScope,
        storage: KeyValueStorage = this@TerrainHeightsRepositoryTest.storage,
    ) = TerrainHeightsRepository(
        storage = storage,
        fetch = { _, _ ->
            requests += 1
            answer()
        },
        favoritePlaces = { favorites },
        scope = scope,
        nowMillis = { testScheduler.currentTime },
        timeSource = testScheduler.timeSource,
    )

    /** Shows a forecast of the place, then leaves it. */
    private fun TestScope.show(repository: TerrainHeightsRepository, latitude: Double = LATITUDE) {
        val shown = backgroundScope.launch { repository.observe(latitude, LONGITUDE).collect {} }
        runCurrent()
        shown.cancel()
    }

    private companion object {
        const val LATITUDE = 46.5
        const val LONGITUDE = 7.8
        val HEIGHTS = List(25) { 100.0 + it }
    }
}
