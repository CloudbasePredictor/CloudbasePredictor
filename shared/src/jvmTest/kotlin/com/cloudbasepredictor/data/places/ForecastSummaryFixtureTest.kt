package com.cloudbasepredictor.data.places

import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.forecast.DefaultForecastRepository
import com.cloudbasepredictor.data.forecast.ForecastCacheRecord
import com.cloudbasepredictor.data.forecast.InMemoryForecastCacheStore
import com.cloudbasepredictor.data.forecast.ModelRunLookup
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.toHourlyForecastData
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.measureTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json

/** The summary of the recorded Brauneck day of the test fixture, the day the simulated data source showed before. */
class ForecastSummaryFixtureTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val place = SavedPlace("place:brauneck", "Brauneck", LATITUDE, LONGITUDE, isFavorite = true)
    private val forecast = readForecast()
    private val terrain = readTerrain()

    @Test
    fun theRecordedDayIsAShortDayAtTheHeightTheChartDraws() {
        val summary = summarizeForecast(forecast.copy(terrainHeightsM = terrain))

        assertEquals(PLACES_SUMMARY_VERSION, summary.version)
        assertTrue(summary.terrainKnown)
        val day = summary.days.single()
        assertEquals("2026-04-18", day.date)
        assertEquals(DayKind.SHORT, day.kind)
        assertNull(day.reason)
        assertTrue(day.goodHours.all { it.hour in SUMMARY_FIRST_HOUR..SUMMARY_LAST_HOUR })
        assertTrue(day.goodHours.all { it.climbMps >= GOOD_HOUR_MIN_CLIMB_MPS })
        assertTrue(requireNotNull(day.bestHeightM) >= GOOD_HOUR_MIN_HEIGHT_M)
        assertEquals(EXPECTED_GOOD_HOURS, day.goodHours.map(GoodHour::hour))
        assertEquals(EXPECTED_BEST_HEIGHT_M, day.bestHeightM)
    }

    @Test
    fun rainWindAndGustsTakeTheHoursAndNameTheReason() {
        val rainy = summarizeForecast(forecast.withEveryHour { it.copy(precipitationMm = 0.4) }).days.single()
        assertEquals(NoFlyingReason.RAIN, rainy.reason)
        assertEquals(DayKind.NONE, rainy.kind)

        val windy = summarizeForecast(
            forecast.withEveryHour { it.copy(windSpeed10mKmh = 26.4, windGusts10mKmh = null) },
        ).days.single()
        assertEquals(NoFlyingReason.WIND, windy.reason)
        assertEquals(26, windy.windKmh)

        val gusty = summarizeForecast(forecast.withEveryHour { it.copy(windGusts10mKmh = 38.0) }).days.single()
        assertEquals(NoFlyingReason.WIND, gusty.reason)
        assertEquals(38, gusty.windKmh)
    }

    /**
     * A December day: light from 10:00 to 13:00 only, all of it too windy. The dark hours have no thermals; they
     * must not make it a "low" day.
     */
    @Test
    fun onADecemberDayOnlyTheDaylightHoursNameTheReason() {
        val daylight = 10..13
        val december = forecast.copy(
            dailyForecasts = forecast.dailyForecasts.map { it.copy(date = DECEMBER_DAY) },
            hourlyPoints = forecast.hourlyPoints.map { point ->
                val isDay = point.hour in daylight
                point.copy(
                    date = DECEMBER_DAY,
                    isDay = if (isDay) 1.0 else 0.0,
                    shortwaveRadiationWm2 = if (isDay) point.shortwaveRadiationWm2 else 0.0,
                    windSpeed10mKmh = if (isDay) 26.0 else 5.0,
                    windGusts10mKmh = if (isDay) 34.0 else 8.0,
                    precipitationMm = 0.0,
                )
            },
        )

        val day = summarizeForecast(december).days.single()
        assertEquals(DECEMBER_DAY, day.date)
        assertEquals(DayKind.NONE, day.kind)
        assertEquals(NoFlyingReason.WIND, day.reason)
        assertEquals(34, day.windKmh)

        // Counted over all hours the dark ones would win.
        val unmarked = december.withEveryHour { it.copy(isDay = null) }
        assertNotEquals(NoFlyingReason.WIND, summarizeForecast(unmarked).days.single().reason)
    }

    @Test
    fun aMissingGustDoesNotCountAgainstAnHour() {
        val withoutGusts = summarizeForecast(forecast.withEveryHour { it.copy(windGusts10mKmh = null) }).days.single()

        // The recorded gusts take 16:00 alone.
        val withGusts = summarizeForecast(forecast).days.single()
        val expected = (withGusts.goodHours.map(GoodHour::hour) + 16).sorted()
        assertEquals(expected, withoutGusts.goodHours.map(GoodHour::hour))
    }

    /** Without levels the thermals are unknown: the day is not "low". Rain and wind still name themselves. */
    @Test
    fun aDayWithoutTheDataForThermalsIsLeftOut() {
        val withoutLevels = forecast.withEveryHour {
            it.copy(pressureLevels = emptyList(), windSpeed10mKmh = 5.0, windGusts10mKmh = 8.0, precipitationMm = 0.0)
        }
        assertEquals(emptyList(), summarizeForecast(withoutLevels).days)

        val rainy = withoutLevels.withEveryHour { it.copy(precipitationMm = 0.4) }
        assertEquals(NoFlyingReason.RAIN, summarizeForecast(rainy).days.single().reason)
    }

    @Test
    fun theStoredSummaryEqualsAFreshCalculation() = runTest {
        val store = InMemoryForecastCacheStore()
        store.upsert(record(fetchedAtMillis = FETCHED_AT))
        val summaries = ForecastSummaryStore(store, json) { _, _ -> terrain }

        val first = summaries.saved(listOf(place), ForecastModel.ICON_SEAMLESS).getValue(place.id)
        val stored = requireNotNull(store.read(place.id, ForecastModel.ICON_SEAMLESS.apiName)?.summaryJson)
        val fresh = summarizeForecast(forecast.copy(terrainHeightsM = terrain))

        assertEquals(fresh, json.decodeFromString(ForecastSummary.serializer(), stored))
        assertEquals(fresh, first.summary)
        // Read again, the kept summary is used and still equals the calculation.
        assertEquals(fresh, summaries.saved(listOf(place), ForecastModel.ICON_SEAMLESS).getValue(place.id).summary)
    }

    @Test
    fun aSummaryWithoutTheTerrainIsCalculatedAgainOnceTheTerrainIsKnown() = runTest {
        val store = InMemoryForecastCacheStore()
        store.upsert(record(fetchedAtMillis = FETCHED_AT))
        var knownTerrain: List<Double>? = null
        val summaries = ForecastSummaryStore(store, json) { _, _ -> knownTerrain }

        val withoutTerrain = summaries.saved(listOf(place), ForecastModel.ICON_SEAMLESS).getValue(place.id).summary
        assertFalse(withoutTerrain.terrainKnown)
        assertEquals(summarizeForecast(forecast), withoutTerrain)

        knownTerrain = terrain
        val withTerrain = summaries.saved(listOf(place), ForecastModel.ICON_SEAMLESS).getValue(place.id).summary
        assertEquals(summarizeForecast(forecast.copy(terrainHeightsM = terrain)), withTerrain)
    }

    @Test
    fun aForecastThatBringsItsTerrainKeepsItWhenNoneIsKnown() = runTest {
        val summaries = ForecastSummaryStore(InMemoryForecastCacheStore(), json) { _, _ -> null }
        val withTerrain = forecast.copy(terrainHeightsM = terrain)
        val loaded = LoadedForecast(withTerrain, ForecastModel.ICON_SEAMLESS, FETCHED_AT, modelRun = null)

        val summary = summaries.summarize(place, ForecastModel.ICON_SEAMLESS, loaded, keep = false).summary

        assertEquals(summarizeForecast(withTerrain), summary)
        assertTrue(summary.terrainKnown)
    }

    @Test
    fun aSummaryOfAnotherCalculationOrAnotherDownloadIsNotUsed() = runTest {
        val store = InMemoryForecastCacheStore()
        val old = summarizeForecast(forecast.copy(terrainHeightsM = terrain)).copy(version = PLACES_SUMMARY_VERSION - 1)
        store.upsert(
            record(fetchedAtMillis = FETCHED_AT).copy(
                summaryJson = json.encodeToString(ForecastSummary.serializer(), old.copy(days = emptyList())),
            ),
        )
        val summaries = ForecastSummaryStore(store, json) { _, _ -> terrain }

        val read = summaries.saved(listOf(place), ForecastModel.ICON_SEAMLESS).getValue(place.id)
        assertEquals(PLACES_SUMMARY_VERSION, read.summary.version)
        assertEquals(1, read.summary.days.size)

        // A summary written for an older download does not land on a newer one.
        store.upsert(record(fetchedAtMillis = FETCHED_AT + 1))
        store.writeSummary(place.id, ForecastModel.ICON_SEAMLESS.apiName, FETCHED_AT, "{}")
        assertNull(store.read(place.id, ForecastModel.ICON_SEAMLESS.apiName)?.summaryJson)
    }

    @Test
    fun aForecastSavedUnderTheFormerNameOfTheModelIsListedAsOutdated() = runTest {
        val model = ForecastModel.METEOFRANCE_AROME
        val store = InMemoryForecastCacheStore()
        // A favorite outside the area of AROME, answered by its fallback model.
        val former = record(fetchedAtMillis = FETCHED_AT).copy(
            requestedModelApiName = requireNotNull(model.formerApiName),
            resolvedModelApiName = ForecastModel.METEOFRANCE_ARPEGE.apiName,
        )
        store.upsert(former)
        val summaries = ForecastSummaryStore(store, json) { _, _ -> terrain }

        val listed = summaries.saved(listOf(place), model).getValue(place.id)
        assertEquals(summarizeForecast(forecast.copy(terrainHeightsM = terrain)), listed.summary)
        assertEquals(ForecastModel.METEOFRANCE_ARPEGE, listed.resolvedModel)
        assertTrue((0..3).all { dayIndex -> listed.isOutdated(FETCHED_AT + 1, dayIndex) })

        store.upsert(former.copy(requestedModelApiName = model.apiName, fetchedAtMillis = FETCHED_AT + 1))
        assertFalse(summaries.saved(listOf(place), model).getValue(place.id).isOutdated(FETCHED_AT + 1))
    }

    @Test
    fun aForecastOfTheModelItselfUnderItsFormerNameIsNotListed() = runTest {
        val model = ForecastModel.METEOFRANCE_AROME
        val formerApiName = requireNotNull(model.formerApiName)
        val store = InMemoryForecastCacheStore()
        store.upsert(
            record(fetchedAtMillis = FETCHED_AT)
                .copy(requestedModelApiName = formerApiName, resolvedModelApiName = formerApiName),
        )

        // The list then offers to load a forecast.
        assertEquals(emptyMap(), ForecastSummaryStore(store, json) { _, _ -> terrain }.saved(listOf(place), model))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aPlaceLoadedFromTheListKeepsTheSummaryOfItsDownload() = runTest {
        val store = InMemoryForecastCacheStore()
        val terrainHeights = TerrainHeightsRepository(
            storage = InMemoryKeyValueStorage(),
            fetch = { _, _ -> terrain },
            favoritePlaces = { emptyList() },
            scope = backgroundScope,
            nowMillis = { FETCHED_AT },
        )
        val repository = DefaultForecastRepository(
            source = MutableStateFlow(DataSourcePreference.REAL),
            fetch = { _, _, model, _ -> model to forecast },
            madeUp = { _, _, _, _ -> error("Unused") },
            store = store,
            modelRuns = ModelRunLookup.NONE,
            terrain = terrainHeights,
            json = json,
            nowMillis = { FETCHED_AT },
            dispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        val source = AppPlacesOverviewSource(
            forecastRepository = repository,
            isReal = { true },
            cacheStore = store,
            terrainHeightsRepository = terrainHeights,
            json = json,
            allowsBackgroundData = { true },
        )

        val loaded = source.load(place, ForecastModel.ICON_SEAMLESS)
        val stored = assertNotNull(store.read(place.id, ForecastModel.ICON_SEAMLESS.apiName)?.summaryJson)

        assertEquals(loaded.summary, json.decodeFromString(ForecastSummary.serializer(), stored))
        assertEquals(summarizeForecast(forecast.copy(terrainHeightsM = terrain)), loaded.summary)
        assertNotEquals(Long.MAX_VALUE, loaded.expiresAtMillis)
    }

    /** Not a limit, a record: the summary of one day runs the thermal calculation of one thermic chart. */
    @Test
    fun theTimeOfOneSummaryIsPrinted() {
        val data = forecast.copy(terrainHeightsM = terrain)
        summarizeForecast(data)
        val time = measureTime { repeat(TIMED_RUNS) { summarizeForecast(data) } } / TIMED_RUNS
        println("Summary of one recorded day on the JVM: $time")
    }

    private fun record(fetchedAtMillis: Long) = ForecastCacheRecord(
        placeId = place.id,
        requestedModelApiName = ForecastModel.ICON_SEAMLESS.apiName,
        resolvedModelApiName = ForecastModel.ICON_SEAMLESS.apiName,
        forecastDays = 1,
        hourlyDataJson = json.encodeToString(HourlyForecastData.serializer(), forecast),
        fetchedAtMillis = fetchedAtMillis,
        nextExpectedUpdateMillis = fetchedAtMillis + HOUR_MILLIS,
    )

    private fun readForecast(): HourlyForecastData = json.decodeFromString(
        OpenMeteoHourlyForecastResponse.serializer(),
        File(FIXTURE_DIR, "brauneck_icon_seamless_20260418.json").readText(),
    ).toHourlyForecastData()

    private fun readTerrain(): List<Double> = json.decodeFromString(
        File(SIMULATED_DIR, "brauneck_terrain_heights.json").readText(),
    )

    private fun HourlyForecastData.withEveryHour(
        change: (com.cloudbasepredictor.data.remote.HourlyPoint) -> com.cloudbasepredictor.data.remote.HourlyPoint,
    ) = copy(hourlyPoints = hourlyPoints.map(change))

    private companion object {
        /** The recorded day the tests pin, and the terrain of the place, which the simulated source shares. */
        val FIXTURE_DIR = File("../app/src/fixtures/simulated")
        val SIMULATED_DIR = File("../app/src/main/assets/simulated")
        const val LATITUDE = 47.66347
        const val LONGITUDE = 11.52365
        const val FETCHED_AT = 1_776_495_600_000L
        const val HOUR_MILLIS = 3_600_000L
        const val TIMED_RUNS = 20
        const val DECEMBER_DAY = "2026-12-18"
        /**
         * The terrain makes a crest of the place; its thermals climb 2.0 m/s at 15:00 only. When a change of the
         * thermal calculation moves these numbers, raise PLACES_SUMMARY_VERSION too: saved summaries are kept by it.
         */
        val EXPECTED_GOOD_HOURS = listOf(15)
        const val EXPECTED_BEST_HEIGHT_M = 1138
    }
}
