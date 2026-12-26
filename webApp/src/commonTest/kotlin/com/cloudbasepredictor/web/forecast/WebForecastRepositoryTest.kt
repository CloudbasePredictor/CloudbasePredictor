package com.cloudbasepredictor.web.forecast

import com.cloudbasepredictor.data.forecast.ForecastCacheRecord
import com.cloudbasepredictor.data.forecast.IncompleteForecastDataException
import com.cloudbasepredictor.data.forecast.InMemoryForecastCacheStore
import com.cloudbasepredictor.data.forecast.KeyModel
import com.cloudbasepredictor.data.forecast.ModelRun
import com.cloudbasepredictor.data.forecast.ModelRunLookup
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.model.DailyForecast
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class WebForecastRepositoryTest {
    @Test
    fun freshForecastIsPersistedAndReused() = kotlinx.coroutines.test.runTest {
        var fetchCount = 0
        val cache = InMemoryForecastCacheStore()
        val repository = WebForecastRepository(
            source = WebForecastSource { _, requestedModel, forecastDays ->
                fetchCount++
                requestedModel to sampleHourlyData(forecastDays)
            },
            cacheStore = cache,
            json = Json,
            nowMillis = { NOW_MILLIS },
        )

        val first = repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 2)
        val second = repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 2)

        assertEquals(1, fetchCount)
        assertFalse(first.fromCache)
        assertTrue(second.fromCache)
        assertEquals(first.hourlyData, second.hourlyData)
    }

    @Test
    fun aDownloadAsksForTheTerrainFirstAndASavedForecastDoesNot() = kotlinx.coroutines.test.runTest {
        val steps = mutableListOf<String>()
        val repository = WebForecastRepository(
            source = WebForecastSource { _, requestedModel, forecastDays ->
                steps += "forecast"
                requestedModel to sampleHourlyData(forecastDays)
            },
            cacheStore = InMemoryForecastCacheStore(),
            json = Json,
            nowMillis = { NOW_MILLIS },
            askForTerrain = { latitude, longitude -> steps += "terrain $latitude $longitude" },
        )

        repeat(2) { repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 1) }

        assertEquals(listOf("terrain ${TEST_LOCATION.latitude} ${TEST_LOCATION.longitude}", "forecast"), steps)
    }

    @Test
    fun forceRefreshBypassesFreshCache() = kotlinx.coroutines.test.runTest {
        var fetchCount = 0
        val repository = WebForecastRepository(
            source = WebForecastSource { _, requestedModel, forecastDays ->
                fetchCount++
                requestedModel to sampleHourlyData(forecastDays)
            },
            cacheStore = InMemoryForecastCacheStore(),
            json = Json,
            nowMillis = { NOW_MILLIS },
        )

        repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 1)
        val refreshed = repository.load(
            TEST_LOCATION,
            ForecastModel.ICON_SEAMLESS,
            forecastDays = 1,
            forceRefresh = true,
        )

        assertEquals(2, fetchCount)
        assertFalse(refreshed.fromCache)
    }

    @Test
    fun invalidForcedRefreshPreservesTheUsableDurableForecast() = kotlinx.coroutines.test.runTest {
        val valid = sampleHourlyData(dayCount = 2)
        var response = valid
        val cache = InMemoryForecastCacheStore()
        val repository = WebForecastRepository(
            source = WebForecastSource { _, model, _ -> model to response },
            cacheStore = cache,
            json = Json,
            nowMillis = { NOW_MILLIS },
        )
        repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 2)
        val placeId = SavedPlace.fromCoordinates(TEST_LOCATION.latitude, TEST_LOCATION.longitude).id
        val saved = cache.read(placeId, ForecastModel.ICON_SEAMLESS.apiName)
        val invalidResponses = listOf(
            valid.copy(hourlyPoints = emptyList()),
            valid.copy(dailyForecasts = emptyList()),
            valid.copy(hourlyPoints = valid.hourlyPoints.map { it.copy(temperature2mC = null) }),
            valid.copy(hourlyPoints = valid.hourlyPoints.map { it.copy(dewPoint2mC = null) }),
            valid.copy(hourlyPoints = valid.hourlyPoints.map {
                it.copy(windSpeed10mKmh = null, windDirection10mDeg = null)
            }),
            valid.copy(hourlyPoints = valid.hourlyPoints.filter { it.date == "2026-07-11" }),
        )

        invalidResponses.forEach { incomplete ->
            response = incomplete
            assertFailsWith<IncompleteForecastDataException> {
                repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 2, forceRefresh = true)
            }
            assertEquals(saved, cache.read(placeId, ForecastModel.ICON_SEAMLESS.apiName))
        }

        val restored = repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 2)
        assertTrue(restored.fromCache)
        assertEquals(valid, restored.hourlyData)
    }

    @Test
    fun partialHourRefreshPreservesTheUsableDurableForecast() = kotlinx.coroutines.test.runTest {
        val valid = sampleHourlyData(dayCount = 1)
        var response = valid
        val cache = InMemoryForecastCacheStore()
        val repository = WebForecastRepository(
            source = WebForecastSource { _, model, _ -> model to response },
            cacheStore = cache,
            json = Json,
            nowMillis = { NOW_MILLIS },
        )
        repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 1)
        val placeId = SavedPlace.fromCoordinates(TEST_LOCATION.latitude, TEST_LOCATION.longitude).id
        val saved = cache.read(placeId, ForecastModel.ICON_SEAMLESS.apiName)
        val incompleteHours = listOf(
            valid.hourlyPoints.map { if (it.hour == 18) it.copy(temperature2mC = null) else it },
            valid.hourlyPoints.map { if (it.hour == 18) it.copy(dewPoint2mC = null) else it },
        )

        incompleteHours.forEach { hourlyPoints ->
            response = valid.copy(hourlyPoints = hourlyPoints)
            assertFailsWith<IncompleteForecastDataException> {
                repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 1, forceRefresh = true)
            }
            assertEquals(saved, cache.read(placeId, ForecastModel.ICON_SEAMLESS.apiName))
            val restored = repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 1)
            assertTrue(restored.fromCache)
            assertEquals(valid, restored.hourlyData)
        }
    }

    @Test
    fun aGapInALaterDayKeepsTheDaysBeforeItUnlessMoreDaysAreShown() = kotlinx.coroutines.test.runTest {
        val complete = sampleHourlyData(dayCount = 3)
        val withGap = complete.copy(
            hourlyPoints = complete.hourlyPoints.map { point ->
                if (point.date == "2026-07-13") point.copy(dewPoint2mC = null) else point
            },
        )
        var response = withGap
        val cache = InMemoryForecastCacheStore()
        val repository = WebForecastRepository(
            source = WebForecastSource { _, model, _ -> model to response },
            cacheStore = cache,
            json = Json,
            nowMillis = { NOW_MILLIS },
        )

        val first = repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 3)
        assertEquals(listOf("2026-07-11", "2026-07-12"), first.hourlyData.dailyForecasts.map { it.date })
        val placeId = SavedPlace.fromCoordinates(TEST_LOCATION.latitude, TEST_LOCATION.longitude).id
        assertEquals(3, cache.read(placeId, ForecastModel.ICON_SEAMLESS.apiName)?.forecastDays)
        assertTrue(repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 3).fromCache)

        response = complete
        repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 3, forceRefresh = true)
        response = withGap
        assertFailsWith<IncompleteForecastDataException> {
            repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 3, forceRefresh = true)
        }
        assertEquals(complete, repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 3).hourlyData)
    }

    @Test
    fun legacyPartialHourCacheIsRefetchedAndReplaced() = kotlinx.coroutines.test.runTest {
        val valid = sampleHourlyData(dayCount = 2)
        val cache = InMemoryForecastCacheStore()
        val placeId = SavedPlace.fromCoordinates(TEST_LOCATION.latitude, TEST_LOCATION.longitude).id
        cache.upsert(
            ForecastCacheRecord(
                placeId = placeId,
                requestedModelApiName = ForecastModel.ICON_SEAMLESS.apiName,
                resolvedModelApiName = ForecastModel.ICON_SEAMLESS.apiName,
                forecastDays = 2,
                hourlyDataJson = Json.encodeToString(
                    HourlyForecastData.serializer(),
                    valid.copy(hourlyPoints = valid.hourlyPoints.map {
                        if (it.hour == 18) it.copy(dewPoint2mC = null) else it
                    }),
                ),
                fetchedAtMillis = NOW_MILLIS,
                nextExpectedUpdateMillis = NOW_MILLIS + 60_000L,
            ),
        )
        var fetchCount = 0
        val repository = WebForecastRepository(
            source = WebForecastSource { _, model, _ ->
                fetchCount++
                model to valid
            },
            cacheStore = cache,
            json = Json,
            nowMillis = { NOW_MILLIS },
        )

        val replacement = repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 2)
        val cached = repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 2)

        assertEquals(1, fetchCount)
        assertFalse(replacement.fromCache)
        assertTrue(cached.fromCache)
        assertEquals(valid, cached.hourlyData)
    }

    @Test
    fun expiredForecastIsKeptForOfflineUseUntilItsLastDayEnds() = kotlinx.coroutines.test.runTest {
        var now = NOW_MILLIS
        var offline = false
        val repository = WebForecastRepository(
            source = WebForecastSource { _, model, forecastDays ->
                if (offline) error("offline") else model to sampleHourlyData(forecastDays)
            },
            cacheStore = InMemoryForecastCacheStore(),
            json = Json,
            nowMillis = { now },
        )
        val model = ForecastModel.ICON_SEAMLESS
        repository.load(TEST_LOCATION, model, forecastDays = 2)

        offline = true
        now += 30 * HOUR_MILLIS
        assertFailsWith<IllegalStateException> { repository.load(TEST_LOCATION, model, forecastDays = 2) }
        val saved = assertNotNull(repository.savedForecast(TEST_LOCATION, model))
        assertTrue(saved.fromCache)
        assertEquals(NOW_MILLIS, saved.fetchedAtMillis)
        assertTrue(saved.expiresAtMillis < now)

        now = NOW_MILLIS + 36 * HOUR_MILLIS
        assertNull(repository.savedForecast(TEST_LOCATION, model))
    }

    @Test
    fun forecastExpiresAtMidnightOfTheLocation() = kotlinx.coroutines.test.runTest {
        // 21:30 UTC is 23:30 in Berlin, before the next model update at 00:00 UTC.
        val lateEvening = NOW_MILLIS + 9 * HOUR_MILLIS + HOUR_MILLIS / 2
        val repository = WebForecastRepository(
            source = WebForecastSource { _, model, forecastDays ->
                model to sampleHourlyData(forecastDays).copy(timezone = "Europe/Berlin", utcOffsetSeconds = 7_200)
            },
            cacheStore = InMemoryForecastCacheStore(),
            json = Json,
            nowMillis = { lateEvening },
        )

        val result = repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 2)

        assertEquals(NOW_MILLIS + 10 * HOUR_MILLIS, result.expiresAtMillis)
    }

    @Test
    fun theModelRunIsSavedWithTheForecastAndDecidesWhenItIsOutdated() = kotlinx.coroutines.test.runTest {
        var now = NOW_MILLIS
        val run = ModelRun(
            keyModel = KeyModel.ICON_D2,
            initialisedAtMillis = NOW_MILLIS - 3 * HOUR_MILLIS,
            availableAtMillis = NOW_MILLIS - HOUR_MILLIS,
            updateIntervalMillis = 3 * HOUR_MILLIS,
        )
        val asked = mutableListOf<ForecastModel>()
        val repository = WebForecastRepository(
            source = WebForecastSource { _, model, forecastDays -> model to sampleHourlyData(forecastDays) },
            cacheStore = InMemoryForecastCacheStore(),
            json = Json,
            nowMillis = { now },
            modelRuns = ModelRunLookup { model, _, _ -> asked += model; run },
        )

        val downloaded = repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 2)
        now += HOUR_MILLIS
        val cached = repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 2)

        assertEquals(listOf(ForecastModel.ICON_SEAMLESS), asked)
        assertEquals(run, downloaded.modelRun)
        assertTrue(cached.fromCache)
        assertEquals(run, cached.modelRun)
        val due = run.nextRunExpectedAtMillis(NOW_MILLIS)
        assertEquals(due, cached.expiresAtMillis)
        assertFalse(cached.isOutdatedFor(dayIndex = 0, nowMillis = due - 1))
        assertTrue(cached.isOutdatedFor(dayIndex = 1, nowMillis = due))
        assertFalse(cached.isOutdatedFor(dayIndex = 2, nowMillis = due))
    }

    @Test
    fun aForecastSavedWithoutARunStillOpens() = kotlinx.coroutines.test.runTest {
        val cache = InMemoryForecastCacheStore()
        cache.upsert(
            ForecastCacheRecord(
                placeId = SavedPlace.fromCoordinates(TEST_LOCATION.latitude, TEST_LOCATION.longitude).id,
                requestedModelApiName = ForecastModel.ICON_SEAMLESS.apiName,
                resolvedModelApiName = ForecastModel.ICON_SEAMLESS.apiName,
                forecastDays = 2,
                hourlyDataJson = Json.encodeToString(HourlyForecastData.serializer(), sampleHourlyData(dayCount = 2)),
                fetchedAtMillis = NOW_MILLIS,
                nextExpectedUpdateMillis = NOW_MILLIS + HOUR_MILLIS,
            ),
        )
        val repository = WebForecastRepository(
            source = WebForecastSource { _, _, _ -> error("offline") },
            cacheStore = cache,
            json = Json,
            nowMillis = { NOW_MILLIS },
        )

        val cached = repository.load(TEST_LOCATION, ForecastModel.ICON_SEAMLESS, forecastDays = 2)

        assertTrue(cached.fromCache)
        assertNull(cached.modelRun)
        assertEquals(NOW_MILLIS + HOUR_MILLIS, cached.expiresAtMillis)
    }

    private fun sampleHourlyData(dayCount: Int): HourlyForecastData {
        return HourlyForecastData(
            latitude = TEST_LOCATION.latitude,
            longitude = TEST_LOCATION.longitude,
            elevation = 890.0,
            hourlyPoints = List(dayCount) { index ->
                HourlyPoint(
                    date = "2026-07-${(11 + index).toString().padStart(2, '0')}",
                    hour = 12,
                    temperature2mC = 20.0,
                    dewPoint2mC = 9.0,
                    cloudCoverLowPercent = 20.0,
                    cloudCoverMidPercent = 10.0,
                    cloudCoverHighPercent = 5.0,
                    precipitationMm = 0.0,
                    precipitationProbabilityPercent = 5.0,
                    windSpeed10mKmh = 12.0,
                    windDirection10mDeg = 220.0,
                    capeJKg = 400.0,
                    freezingLevelHeightM = 3_000.0,
                    surfacePressureHpa = 910.0,
                    shortwaveRadiationWm2 = 600.0,
                    sunshineDurationS = 2_700.0,
                    isDay = 1.0,
                    pressureLevels = emptyList(),
                )
            }.flatMap { noon ->
                listOf(noon, noon.copy(hour = 18, temperature2mC = 17.0, shortwaveRadiationWm2 = 150.0))
            },
            dailyForecasts = List(dayCount) { index ->
                DailyForecast(
                    date = "2026-07-${(11 + index).toString().padStart(2, '0')}",
                    maxTemperatureCelsius = 20.0,
                    minTemperatureCelsius = 9.0,
                    weatherCode = 1,
                )
            },
        )
    }

    private companion object {
        /** 2026-07-11 12:00 UTC, the first day of the sample data. */
        const val NOW_MILLIS = 1_783_771_200_000L
        const val HOUR_MILLIS = 3_600_000L
        val TEST_LOCATION = PlaceLocation(47.67, 11.56, "Brauneck")
    }
}
