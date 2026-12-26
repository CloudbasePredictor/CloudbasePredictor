package com.cloudbasepredictor.data.terrain

import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository.Companion.MAX_PLACES
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class TerrainHeightsRepositoryTest {
    private val storage = InMemoryKeyValueStorage()
    private val favorites = mutableListOf<SavedPlace>()
    private var requests = 0
    private var answer: suspend () -> List<Double>? = { HEIGHTS }

    @Test
    fun heightsOfANewPlaceFollowOnceAndAreKeptForGood() = runTest {
        val repository = repository()
        val seen = mutableListOf<List<Double>?>()
        backgroundScope.launch { repository.observe(LATITUDE, LONGITUDE).toList(seen) }
        runCurrent()
        assertEquals(listOf(null, HEIGHTS), seen)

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
        assertEquals(FLAT_TERRAIN_HEIGHTS, repository.observe(52.4, 13.1).first())
        repository.askWithForecast(52.4, 13.1)
        assertNull(repository.saved(84.5, 13.1))
        assertNull(repository.observe(84.5, 13.1).first())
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
    fun failureIsRepeatedOnlyWithTheNextForecast() = runTest {
        answer = { null }
        val repository = repository()

        repository.askWithForecast(LATITUDE, LONGITUDE)
        show(repository)
        show(repository)
        assertNull(repository.awaitHeights(LATITUDE, LONGITUDE))
        assertEquals(1, requests)

        answer = { HEIGHTS }
        repository.askWithForecast(LATITUDE, LONGITUDE)
        runCurrent()
        assertEquals(2, requests)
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

    private fun TestScope.repository() = TerrainHeightsRepository(
        storage = storage,
        fetch = { _, _ ->
            requests += 1
            answer()
        },
        favoritePlaces = { favorites },
        scope = backgroundScope,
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
