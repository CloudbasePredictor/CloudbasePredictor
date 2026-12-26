package com.cloudbasepredictor.data.terrain

import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository.Companion.MAX_PLACES
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository.Companion.SETTLE_MILLIS
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
        backgroundScope.launch { repository.observe(LATITUDE, LONGITUDE, FETCHED_AT).toList(seen) }
        settle()
        assertEquals(listOf(null, HEIGHTS), seen)

        show(repository, fetchedAtMillis = FETCHED_AT + 1)
        // Another start of the app, and a position that rounds to the same place.
        val restarted = repository()
        show(restarted, LATITUDE + 0.00001, fetchedAtMillis = FETCHED_AT + 2)

        assertEquals(HEIGHTS, restarted.saved(LATITUDE, LONGITUDE))
        assertEquals(1, requests)
    }

    @Test
    fun placesThatAMovingMapPassesAreNotAskedFor() = runTest {
        val repository = repository()
        repeat(5) { stop ->
            val shown = backgroundScope.launch { repository.observe(LATITUDE + stop, LONGITUDE, FETCHED_AT).collect {} }
            advanceTimeBy(SETTLE_MILLIS - 100)
            shown.cancel()
        }
        settle()
        assertEquals(0, requests)

        show(repository, LATITUDE + 5)
        assertEquals(1, requests)
    }

    @Test
    fun forecastsOfOnePlaceAtOnceShareTheRequest() = runTest {
        val gate = CompletableDeferred<List<Double>?>()
        answer = { gate.await() }
        val repository = repository()

        show(repository)
        show(repository, fetchedAtMillis = FETCHED_AT + 1)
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
        val shown = backgroundScope.launch { repository.observe(LATITUDE, LONGITUDE, FETCHED_AT).collect {} }
        settle()

        shown.cancel()
        gate.complete(HEIGHTS)
        runCurrent()

        assertEquals(HEIGHTS, repository.saved(LATITUDE, LONGITUDE))
    }

    @Test
    fun anAnswer429ReachesTheListOfPlacesThatWaitsForTheHeights() = runTest {
        answer = { throw RemoteApiException(429, "Too many requests") }
        val repository = repository()

        val failure = assertFailsWith<RemoteApiException> {
            repository.awaitHeights(LATITUDE, LONGITUDE, FETCHED_AT)
        }

        assertEquals(429, failure.statusCode)
        assertEquals(1, requests)
        assertNull(repository.saved(LATITUDE, LONGITUDE))
    }

    @Test
    fun failureIsRepeatedOnlyWithTheNextForecast() = runTest {
        answer = { null }
        val repository = repository()

        show(repository)
        advanceTimeBy(100 * SETTLE_MILLIS)
        show(repository)
        assertEquals(1, requests)

        answer = { HEIGHTS }
        show(repository, fetchedAtMillis = FETCHED_AT + 1)
        assertEquals(2, requests)
        assertEquals(HEIGHTS, repository.saved(LATITUDE, LONGITUDE))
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

    private fun placeLatitude(index: Int) = index / 10.0

    private fun TestScope.repository() = TerrainHeightsRepository(
        storage = storage,
        fetch = { _, _ ->
            requests += 1
            answer()
        },
        favoritePlaces = { favorites },
        scope = backgroundScope,
    )

    /** Shows a forecast of the place long enough for a request, then leaves it. */
    private fun TestScope.show(
        repository: TerrainHeightsRepository,
        latitude: Double = LATITUDE,
        fetchedAtMillis: Long = FETCHED_AT,
    ) {
        val shown = backgroundScope.launch { repository.observe(latitude, LONGITUDE, fetchedAtMillis).collect {} }
        settle()
        shown.cancel()
    }

    private fun TestScope.settle() {
        advanceTimeBy(SETTLE_MILLIS + 1)
        runCurrent()
    }

    private companion object {
        const val LATITUDE = 46.5
        const val LONGITUDE = 7.8
        const val FETCHED_AT = 1_000L
        val HEIGHTS = List(25) { 100.0 + it }
    }
}
