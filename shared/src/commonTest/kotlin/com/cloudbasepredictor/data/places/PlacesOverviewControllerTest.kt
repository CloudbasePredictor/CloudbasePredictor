package com.cloudbasepredictor.data.places

import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

class PlacesOverviewControllerTest {
    private var now = START
    private val model = ForecastModel.ICON_SEAMLESS

    @Test
    fun openingTheListOnlyReadsTheSavedForecasts() = runTest {
        val source = FakeSource(saved = fresh(near + far))
        val controller = PlacesOverviewController(source, nowMillis = { now })

        controller.show(current, near + far, model)

        assertEquals(emptyList(), source.loads)
        assertEquals((listOf(current) + near + far).map { it.id }.toSet(), controller.state.value.entries.keys)
    }

    @Test
    fun atMostTheSixNearestOutOfDatePlacesLoadByThemselvesOneAfterAnother() = runTest {
        val source = FakeSource(saved = outdated(near + far))
        val controller = PlacesOverviewController(source, nowMillis = { now })

        controller.show(current, (near + far).shuffled(kotlin.random.Random(1)), model)

        assertEquals(near.take(MAX_PLACES_LOADED_BY_THEMSELVES).map { it.id }, source.loads)
        assertEquals(1, source.mostAtOnce)
        assertTrue(far.none { it.id in source.loads })

        // The seventh and eighth stay out of date until a tap.
        controller.show(current, near + far, model)
        assertEquals(MAX_PLACES_LOADED_BY_THEMSELVES, source.loads.size)
    }

    @Test
    fun aPlaceLoadsByItselfOncePerModelUpdate() = runTest {
        val source = FakeSource(saved = outdated(near.take(1)), failWith = RemoteApiException(503, "Unavailable"))
        val controller = PlacesOverviewController(source, nowMillis = { now })

        controller.show(current, near.take(1), model)
        controller.show(current, near.take(1), model)

        assertEquals(1, source.loads.size)
        assertTrue(controller.state.value.entries.getValue(near.first().id).error is ForecastLoadError.ServerError)
    }

    @Test
    fun anAnswer429StopsThePlacesThatLoadByThemselves() = runTest {
        val answer429 = RemoteApiException(429, "Too many requests", retryAfterMillis = HOUR)
        val source = FakeSource(saved = outdated(near), failWith = answer429)
        val controller = PlacesOverviewController(source, nowMillis = { now })

        controller.show(current, near, model)

        assertEquals(listOf(near.first().id), source.loads)
        assertTrue(controller.state.value.entries.getValue(near.first().id).error is ForecastLoadError.RateLimited)

        // The refused place did not use up its turn of this model update.
        source.failWith = null
        controller.show(current, near, model)

        assertEquals(near.take(MAX_PLACES_LOADED_BY_THEMSELVES).map { it.id }, source.loads.drop(1))
    }

    @Test
    fun aNearPlaceTheAppHoldsBackStaysAsItWas() = runTest {
        val source = FakeSource(saved = outdated(near), failWith = RemoteApiException(429, "Held back"))
        val controller = PlacesOverviewController(source, nowMillis = { now })
        val first = near.first()
        controller.show(current, near, model)

        assertEquals(listOf(first.id), source.loads)
        val entry = controller.state.value.entries.getValue(first.id)
        assertEquals(null, entry.error)
        assertEquals(false, entry.isLoading)

        // A tap tells it, and that message stays while the place is held back again.
        controller.load(first, model)
        val told = controller.state.value.entries.getValue(first.id).error
        assertTrue(told is ForecastLoadError.RateLimited)
        controller.show(current, near, model)
        assertEquals(List(3) { first.id }, source.loads)
        assertEquals(told, controller.state.value.entries.getValue(first.id).error)
    }

    @Test
    fun nothingLoadsByItselfOnDataSaverOrWithoutAForecastOrAPlaceOnScreen() = runTest {
        val saver = FakeSource(saved = outdated(near), mayLoad = false)
        PlacesOverviewController(saver, nowMillis = { now }).show(current, near, model)
        assertEquals(emptyList(), saver.loads)

        val noForecast = FakeSource(saved = emptyMap())
        PlacesOverviewController(noForecast, nowMillis = { now }).show(current, near, model)
        assertEquals(emptyList(), noForecast.loads)

        val noPlace = FakeSource(saved = outdated(near))
        PlacesOverviewController(noPlace, nowMillis = { now }).show(current = null, favorites = near, model = model)
        assertEquals(emptyList(), noPlace.loads)
    }

    @Test
    fun aTapLoadsAPlaceWithoutAForecast() = runTest {
        val source = FakeSource(saved = emptyMap())
        val controller = PlacesOverviewController(source, nowMillis = { now })
        controller.show(current, far, model)

        controller.load(far.first(), model)

        assertEquals(listOf(far.first().id), source.loads)
        assertEquals(now, controller.state.value.entries.getValue(far.first().id).forecast?.fetchedAtMillis)
    }

    /** A late run: the download is the old run again and out of date after half an hour, all through the update. */
    @Test
    fun aListShownAgainDuringADownloadDoesNotAskForThePlaceTwice() = runTest {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val source = FakeSource(saved = outdated(near.take(2)), loadGate = gate)
        val controller = PlacesOverviewController(source, nowMillis = { now })
        val before = launch { controller.show(current, near, model) }
        testScheduler.runCurrent()

        // Such as when the forecast on screen arrives.
        before.cancel()
        val again = launch { controller.show(current, near, model) }
        testScheduler.runCurrent()
        gate.complete(Unit)
        again.join()

        assertEquals(near.take(2).map { it.id }, source.loads)
        assertEquals(1, source.mostAtOnce)
        val entries = controller.state.value.entries
        near.take(2).forEach { assertEquals(now, entries.getValue(it.id).forecast?.fetchedAtMillis) }
    }

    @Test
    fun aClosedListEndsItsDownloadAndStartsNoOther() = runTest {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val source = FakeSource(saved = outdated(near), loadGate = gate)
        val controller = PlacesOverviewController(source, nowMillis = { now })
        val list = launch { controller.show(current, near, model) }
        testScheduler.runCurrent()
        // A second one waits for its turn.
        val waiting = launch { controller.show(current, near, model) }
        testScheduler.runCurrent()

        list.cancel()
        waiting.cancel()
        gate.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertEquals(listOf(near.first().id), source.loads)
        val entry = controller.state.value.entries.getValue(near.first().id)
        assertEquals(now to false, entry.forecast?.fetchedAtMillis to entry.isLoading)
    }

    @Test
    fun aLateModelRunDoesNotLoadThePlacesAgainInTheSameUpdate() = runTest {
        val window = model.updateIntervalMillis
        now = START / window * window + MINUTE_MILLIS
        val source = FakeSource(saved = outdated(near), lateRunMillis = 30 * MINUTE_MILLIS)
        val controller = PlacesOverviewController(source, nowMillis = { now })

        while (now < START / window * window + window - MINUTE_MILLIS) {
            controller.show(current, near, model)
            now += 10 * MINUTE_MILLIS
        }
        assertEquals(MAX_PLACES_LOADED_BY_THEMSELVES, source.loads.size)

        // The next update may try again.
        now = START / window * window + window + MINUTE_MILLIS
        controller.show(current, near, model)
        assertEquals(2 * MAX_PLACES_LOADED_BY_THEMSELVES, source.loads.size)
    }

    /** Moving from place to place within one model update loads at most six places by themselves in all. */
    @Test
    fun placesShownOneAfterAnotherShareTheSixOfAnUpdate() = runTest {
        val alps = (1..25).map { place("alp$it", distanceKm = it * 6.0) }
        val source = FakeSource(saved = outdated(alps))
        val controller = PlacesOverviewController(source, nowMillis = { now })

        listOf(alps[0], alps[8], alps[16], alps[24]).forEach { shown ->
            controller.show(shown, alps, model)
            now += MINUTE_MILLIS
        }

        assertEquals(MAX_PLACES_LOADED_BY_THEMSELVES, source.loads.size)
        assertEquals(source.loads.toSet().size, source.loads.size)
    }

    @Test
    fun aForecastScreenOpenedAgainSharesTheSixOfTheUpdateWithTheOneBefore() = runTest {
        val alps = (1..25).map { place("alp$it", distanceKm = it * 6.0) }
        val source = FakeSource(saved = outdated(alps))

        // Each forecast screen has a controller of its own; the source, and its budget, is the app's.
        listOf(alps[0], alps[8], alps[16], alps[24]).forEach { shown ->
            PlacesOverviewController(source, nowMillis = { now }).show(shown, alps, model)
            now += MINUTE_MILLIS
        }

        assertEquals(MAX_PLACES_LOADED_BY_THEMSELVES, source.loads.size)
        assertEquals(source.loads.toSet().size, source.loads.size)
    }

    @Test
    fun aPlaceExactly200KmAwayIsNearAndOneJustFartherIsNot() = runTest {
        val origin = SavedPlace("origin", "origin", latitude = 47.0, longitude = 11.0, isFavorite = true)
        val atLimit = placeAtMeters("atLimit", origin, NEAR_PLACE_DISTANCE_METERS - 1.0)
        val beyond = placeAtMeters("beyond", origin, NEAR_PLACE_DISTANCE_METERS + 50.0)
        val source = FakeSource(saved = outdated(listOf(atLimit, beyond)))

        PlacesOverviewController(source, nowMillis = { now }).show(origin, listOf(atLimit, beyond), model)

        assertEquals(listOf(atLimit.id), source.loads)
    }

    @Test
    fun aPlaceIsReadingUntilItsSavedForecastWasRead() = runTest {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val source = FakeSource(saved = fresh(far), readGate = gate)
        val controller = PlacesOverviewController(source, nowMillis = { now })

        val shown = launch { controller.show(current, far, model) }
        testScheduler.runCurrent()
        assertTrue(controller.state.value.entries.values.all { it.isReading && it.forecast == null })

        gate.complete(Unit)
        shown.join()
        assertTrue(controller.state.value.entries.values.none { it.isReading })
        assertTrue(far.all { controller.state.value.entries.getValue(it.id).forecast != null })
    }

    @Test
    fun aFailedDownloadOfTheModelBeforeIsNotShownForTheNewOne() = runTest {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val source = FakeSource(saved = emptyMap(), failWith = RemoteApiException(503, "Unavailable"), loadGate = gate)
        val controller = PlacesOverviewController(source, nowMillis = { now })
        controller.show(current, far, model)

        val tap = launch { controller.load(far.first(), model) }
        testScheduler.runCurrent()
        controller.show(current, far, ForecastModel.ECMWF_IFS)
        gate.complete(Unit)
        tap.join()

        assertEquals(null, controller.state.value.entries.getValue(far.first().id).error)
    }

    /**
     * The measure of the task: ten near favourites, a list that stays open all day, a model run every three hours.
     * Six places load per run: 48 forecasts a day, each 15.4 weighted Open-Meteo calls, 739 calls.
     */
    @Test
    fun aListOpenAllDayLoadsAtMostSixPlacesPerModelRun() = runTest {
        val tenNear = (1..10).map { place("near$it", distanceKm = it * 15.0) }
        // Just after a run, with the forecasts of that run: eight runs follow in the day.
        val lastRun = START / THREE_HOURS * THREE_HOURS
        now = lastRun + MINUTE_MILLIS
        val saved = tenNear.associate { it.id to summary(fetchedAt = now, expiresAt = lastRun + THREE_HOURS) }
        val source = FakeSource(saved = saved, runMillis = THREE_HOURS)
        val controller = PlacesOverviewController(source, nowMillis = { now })

        val endOfDay = lastRun + DAY_MILLIS + MINUTE_MILLIS * 5
        while (now < endOfDay) {
            controller.show(current, tenNear, model)
            now += MINUTE_MILLIS * 5
        }

        assertEquals(DAY_MILLIS / THREE_HOURS * MAX_PLACES_LOADED_BY_THEMSELVES, source.loads.size.toLong())
        val weightedCalls = source.loads.size * WEIGHTED_CALLS_PER_FORECAST
        assertTrue(weightedCalls <= MAX_WEIGHTED_CALLS_A_DAY, "$weightedCalls calls")
    }

    private val current = place("current", distanceKm = 0.0)
    private val near = (1..8).map { place("near$it", distanceKm = it * 20.0) }
    private val far = (1..3).map { place("far$it", distanceKm = 200.0 + it * 30.0) }

    private fun fresh(places: List<SavedPlace>) =
        places.associate { it.id to summary(fetchedAt = now, expiresAt = now + HOUR) }
    private fun outdated(places: List<SavedPlace>) =
        places.associate { it.id to summary(fetchedAt = now - 2 * HOUR, expiresAt = now - HOUR) }

    private inner class FakeSource(
        var saved: Map<String, PlaceForecastSummary>,
        var failWith: Throwable? = null,
        private val mayLoad: Boolean = true,
        /** The time between model runs: a download expires at the next one. */
        private val runMillis: Long = HOUR,
        /** When set, the next run is late: a download is out of date so long after it. */
        private val lateRunMillis: Long? = null,
        private val readGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null,
        private val loadGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null,
    ) : PlacesOverviewSource {
        val loads = mutableListOf<String>()
        var mostAtOnce = 0
        private var running = 0

        override suspend fun saved(places: List<SavedPlace>, model: ForecastModel): Map<String, PlaceForecastSummary> {
            readGate?.await()
            return saved.filterKeys { id -> places.any { it.id == id } }
        }

        override suspend fun load(place: SavedPlace, model: ForecastModel): PlaceForecastSummary {
            running++
            mostAtOnce = maxOf(mostAtOnce, running)
            loads += place.id
            try {
                loadGate?.await()
                failWith?.let { throw it }
                val nextRun = lateRunMillis?.let { now + it } ?: ((now / runMillis + 1) * runMillis)
                return summary(fetchedAt = now, expiresAt = nextRun).also { saved = saved + (place.id to it) }
            } finally {
                running--
            }
        }

        override fun mayLoadByItself() = mayLoad

        override val loadBudget = PlacesLoadBudget()
    }

    private fun summary(fetchedAt: Long, expiresAt: Long) = PlaceForecastSummary(
        fetchedAtMillis = fetchedAt,
        resolvedModel = model,
        expiresAtMillis = expiresAt,
        modelRun = null,
        summary = ForecastSummary(version = PLACES_SUMMARY_VERSION, terrainKnown = true, days = emptyList()),
    )

    private companion object {
        const val START = 1_780_000_000_000L
        const val MINUTE_MILLIS = 60_000L
        const val HOUR = 60 * MINUTE_MILLIS
        const val THREE_HOURS = 3 * HOUR
        const val DAY_MILLIS = 24 * HOUR
        const val WEIGHTED_CALLS_PER_FORECAST = 8.5
        const val MAX_WEIGHTED_CALLS_A_DAY = 408.0

        /** A place [meters] north of [origin], by the distance the list measures. */
        fun placeAtMeters(id: String, origin: SavedPlace, meters: Double): SavedPlace {
            var latitude = origin.latitude + meters / 111_195.0
            // Corrects the guess by the distance function itself.
            repeat(3) {
                val measured = SavedPlace(id, id, latitude, origin.longitude)
                    .distanceMetersTo(origin.latitude, origin.longitude)
                latitude += (meters - measured) / 111_195.0
            }
            return SavedPlace(id, id, latitude = latitude, longitude = origin.longitude, isFavorite = true)
        }

        /** A place [distanceKm] north of the current one, about. */
        fun place(id: String, distanceKm: Double) =
            SavedPlace(id, id, latitude = 47.0 + distanceKm / 111.2, longitude = 11.0, isFavorite = true)
    }
}
