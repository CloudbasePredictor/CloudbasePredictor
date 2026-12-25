package com.cloudbasepredictor.data.places

import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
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
        val source = FakeSource(saved = outdated(near), failWith = RemoteApiException(429, "Too many requests"))
        val controller = PlacesOverviewController(source, nowMillis = { now })

        controller.show(current, near, model)
        // Out of date again after the next run, but the service asked to wait.
        now += RATE_LIMIT_PAUSE_MILLIS / 2
        controller.show(current, near, model)
        controller.load(near.last(), model)

        assertEquals(listOf(near.first().id), source.loads)
        assertTrue(controller.state.value.entries.getValue(near.last().id).error is ForecastLoadError.RateLimited)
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
        private val failWith: Throwable? = null,
        private val mayLoad: Boolean = true,
        /** The time between model runs: a download expires at the next one. */
        private val runMillis: Long = HOUR,
    ) : PlacesOverviewSource {
        val loads = mutableListOf<String>()
        var mostAtOnce = 0
        private var running = 0

        override suspend fun saved(places: List<SavedPlace>, model: ForecastModel) =
            saved.filterKeys { id -> places.any { it.id == id } }

        override suspend fun load(place: SavedPlace, model: ForecastModel): PlaceForecastSummary {
            running++
            mostAtOnce = maxOf(mostAtOnce, running)
            loads += place.id
            try {
                failWith?.let { throw it }
                val nextRun = (now / runMillis + 1) * runMillis
                return summary(fetchedAt = now, expiresAt = nextRun).also { saved = saved + (place.id to it) }
            } finally {
                running--
            }
        }

        override fun mayLoadByItself() = mayLoad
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
        const val WEIGHTED_CALLS_PER_FORECAST = 15.4
        const val MAX_WEIGHTED_CALLS_A_DAY = 740.0

        /** A place [distanceKm] north of the current one, about. */
        fun place(id: String, distanceKm: Double) =
            SavedPlace(id, id, latitude = 47.0 + distanceKm / 111.2, longitude = 11.0, isFavorite = true)
    }
}
