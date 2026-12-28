package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.remote.GeoPoint
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.OpenMeteoApi
import com.cloudbasepredictor.data.remote.OpenMeteoDailyResponse
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyResponse
import com.cloudbasepredictor.data.remote.OpenMeteoPressureResponse
import com.cloudbasepredictor.data.remote.OpenMeteoRemoteDataSource
import com.cloudbasepredictor.data.remote.toHourlyForecastData
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.data.storage.KeyValueStorage
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.WeatherCode
import com.cloudbasepredictor.model.WeatherCondition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.Json

@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LargeClass")
class ForecastRepositoryTest {
    @Test
    fun savedForecastIsTheUsableRecordOfTheRealSourceOnly() = runTest {
        val fixture = fixture()
        fixture.store.upsert(record())
        fixture.nowMillis = NOW + 11 * HOUR

        assertEquals(NOW, fixture.repository.savedForecast(PLACE, MODEL)?.updatedAtUtcMillis)
        fixture.source.value = DataSourcePreference.SIMULATED
        assertNull(fixture.repository.savedForecast(PLACE, MODEL))
    }

    @Test
    fun loadReturnsTheForecastItPublishesAndPeekShowsItForItsSourceOnly() = runTest {
        val fixture = fixture()

        val loaded = fixture.repository.loadForecast(PLACE, forceRefresh = true, model = MODEL, forecastDays = 1)

        assertEquals(loaded, fixture.repository.peek(PLACE, MODEL)?.copy(
            hourlyData = loaded.hourlyData,
        ))
        assertEquals(loaded, fixture.repository.peek(PLACE, MODEL))
        fixture.source.value = DataSourcePreference.SIMULATED
        assertNull(fixture.repository.peek(PLACE, MODEL))
    }

    @Test
    fun cacheGenerationChangesWithTheSourceAndEveryClear() = runTest {
        val fixture = fixture()
        val first = fixture.repository.cacheGeneration.first()

        fixture.repository.clearAllCaches()
        val cleared = fixture.repository.cacheGeneration.first()
        fixture.source.value = DataSourcePreference.FAKE
        val switched = fixture.repository.cacheGeneration.first()

        assertEquals(listOf(0L, 1L, 1L), listOf(first.clears, cleared.clears, switched.clears))
        assertEquals(DataSourcePreference.FAKE, switched.source)
    }

    @Test
    fun undecodableCachedRowIsACacheMissNotADatabaseFailure() = runTest {
        val fixture = fixture()
        fixture.store.upsert(
            ForecastCacheRecord(
                placeId = PLACE.id,
                requestedModelApiName = MODEL.apiName,
                resolvedModelApiName = MODEL.apiName,
                forecastDays = 1,
                hourlyDataJson = "{not json",
                fetchedAtMillis = NOW,
                nextExpectedUpdateMillis = Long.MAX_VALUE,
            ),
        )

        fixture.load(forceRefresh = false)

        assertNotNull(fixture.repository.peek(PLACE, MODEL))
        assertEquals(2, fixture.store.writes)
    }

    @Test
    fun terrainHeightsJoinTheShownForecastAndOutliveItsRecord() = runTest {
        val terrain = InMemoryKeyValueStorage()
        val fixture = fixture(terrain = terrain)
        // The forecast asks for the terrain and does not wait for it.
        fixture.load()
        runCurrent()
        assertEquals(1, fixture.terrainRequests)
        assertNull(fixture.shownHeights())

        fixture.terrainAnswer.complete(HEIGHTS)
        val shown = requireNotNull(fixture.repository.peek(PLACE, MODEL))
        fixture.repository.withTerrain(PLACE, shown).first { it.hourlyData?.terrainHeightsM != null }
        assertEquals(1, fixture.terrainRequests)

        fixture.repository.clearAllCaches()
        fixture.load()
        assertEquals(HEIGHTS, fixture.shownHeights())
        val restarted = fixture(terrain = terrain)
        restarted.load()
        runCurrent()
        assertEquals(HEIGHTS, restarted.shownHeights())
        assertEquals(0, restarted.terrainRequests)
    }

    @Test
    fun onlyARealForecastSaysThatItsTerrainIsMissing() = runTest {
        val fixture = fixture()
        fixture.terrainAnswer.complete(null)
        fixture.load()
        runCurrent()
        val snapshot = requireNotNull(fixture.repository.peek(PLACE, MODEL))

        assertEquals(true, fixture.repository.withTerrain(PLACE, snapshot).first().hourlyData?.isTerrainMissing)
        fixture.source.value = DataSourcePreference.SIMULATED
        assertEquals(false, fixture.repository.withTerrain(PLACE, snapshot).first().hourlyData?.isTerrainMissing)
    }

    @Test
    fun clearDuringNetworkLoadPreventsMemoryAndDatabaseRepopulation() = runTest {
        val gate = Gate()
        val fixture = fixture(networkGate = gate)
        val load = launch { assertSuperseded { fixture.load() } }
        gate.entered.await()

        fixture.repository.clearAllCaches()
        gate.release.complete(Unit)
        load.join()

        fixture.assertEmpty()
        fixture.load()
        assertNotNull(fixture.repository.peek(PLACE, MODEL))
        assertNotNull(fixture.store.read(PLACE.id, MODEL.apiName))
    }

    @Test
    fun clearDuringDatabaseReadPreventsPublishingTheOldRecord() = runTest {
        val fixture = fixture()
        fixture.store.upsert(record())
        val gate = Gate()
        fixture.store.readGate = gate
        val load = launch { assertSuperseded { fixture.load(forceRefresh = false) } }
        gate.entered.await()

        fixture.repository.clearAllCaches()
        gate.release.complete(Unit)
        load.join()

        fixture.assertEmpty()
    }

    @Test
    fun clearWaitsForAnAlreadyStartedDatabaseWriteThenDeletesIt() = runTest {
        val fixture = fixture()
        val gate = Gate()
        fixture.store.writeGate = gate
        val load = launch { fixture.load() }
        gate.entered.await()

        val clear = launch(UnconfinedTestDispatcher(testScheduler)) { fixture.repository.clearAllCaches() }
        gate.release.complete(Unit)
        load.join()
        clear.join()

        fixture.assertEmpty()
    }

    @Test
    fun sourceChangeDuringNetworkLoadDiscardsTheOldSourceResult() = runTest {
        val gate = Gate()
        val fixture = fixture(networkGate = gate)
        val load = launch { assertSuperseded { fixture.load() } }
        gate.entered.await()

        fixture.source.value = DataSourcePreference.FAKE
        gate.release.complete(Unit)
        load.join()

        fixture.assertEmpty()
    }

    @Test
    fun sourceChangeDuringDatabaseMissDoesNotPublishAnotherSourceUnderTheOldRequest() = runTest {
        val fixture = fixture()
        val gate = Gate()
        fixture.store.readGate = gate
        val load = launch { assertSuperseded { fixture.load(forceRefresh = false) } }
        gate.entered.await()

        fixture.source.value = DataSourcePreference.FAKE
        gate.release.complete(Unit)
        load.join()

        fixture.assertEmpty()
    }

    @Test
    fun sourceChangeDuringDatabaseWritePreventsPublishingTheOldSource() = runTest {
        val fixture = fixture()
        val gate = Gate()
        fixture.store.writeGate = gate
        val load = launch { assertSuperseded { fixture.load() } }
        gate.entered.await()

        fixture.source.value = DataSourcePreference.FAKE
        gate.release.complete(Unit)
        load.join()

        assertNull(fixture.repository.peek(PLACE, MODEL))
    }

    @Test
    fun differentKeysCanFetchConcurrentlyAndBothRemainCached() = runTest {
        val gate = Gate(expectedEntries = 2)
        val fixture = fixture(networkGate = gate)
        val other = PLACE.copy(id = "other", latitude = 48.0)
        val first = launch { fixture.load() }
        val second = launch { fixture.load(place = other) }
        gate.entered.await()
        gate.release.complete(Unit)
        first.join()
        second.join()

        assertNotNull(fixture.repository.peek(PLACE, MODEL))
        assertNotNull(fixture.repository.peek(other, MODEL))
        assertNotNull(fixture.store.read(PLACE.id, MODEL.apiName))
        assertNotNull(fixture.store.read(other.id, MODEL.apiName))
    }

    @Test
    fun newSourceRequestDoesNotReuseThePreviousSourcesMemoryCache() = runTest {
        val fixture = fixture()
        fixture.source.value = DataSourcePreference.FAKE
        fixture.load()
        fixture.source.value = DataSourcePreference.REAL

        fixture.load(forceRefresh = false)

        val snapshot = fixture.repository.peek(PLACE, MODEL)
        assertNotNull(snapshot?.hourlyData)
        assertNotNull(fixture.store.read(PLACE.id, MODEL.apiName))
    }

    @Test
    fun refreshMissingSurfaceDataRetainsPreviousMemoryAndDatabaseCache() = runTest {
        val valid = response()
        assertRejectedRefresh(valid.copy(hourly = valid.hourly.copy(dewPoint2m = null)))
    }

    @Test
    fun refreshWithIncompleteEveningHourRetainsPreviousMemoryAndDatabaseCache() = runTest {
        val base = response()
        val valid = base.copy(hourly = base.hourly.copy(
            time = listOf("2099-01-01T12:00", "2099-01-01T18:00"),
            temperature2m = listOf(18.0, 16.0),
            dewPoint2m = listOf(9.0, 8.0),
            windSpeed10m = listOf(12.0, 14.0),
            windDirection10m = listOf(180.0, 190.0),
        ))
        val incompleteHours = listOf(
            valid.hourly.copy(temperature2m = listOf(18.0, null)),
            valid.hourly.copy(dewPoint2m = listOf(9.0, null)),
        )

        for (hourly in incompleteHours) {
            assertRejectedRefresh(valid.copy(hourly = hourly), initialResponse = valid)
        }
    }

    @Test
    fun refreshMissingWindDataRetainsPreviousMemoryAndDatabaseCache() = runTest {
        val valid = response()
        assertRejectedRefresh(valid.copy(hourly = valid.hourly.copy(windDirection10m = null)))
    }

    @Test
    fun refreshWithEmptyDataRetainsPreviousMemoryAndDatabaseCache() = runTest {
        assertRejectedRefresh(response().copy(daily = null, hourly = OpenMeteoHourlyResponse(emptyList())))
    }

    @Test
    fun refreshThatEndsBeforeTheShownDaysRetainsPreviousMemoryAndDatabaseCache() = runTest {
        assertRejectedRefresh(responseWithUnmatchedSecondDay(), forecastDays = 2, initialResponse = twoDayResponse())
    }

    @Test
    fun firstDownloadWithAGapInALaterDayKeepsTheDaysBeforeIt() = runTest {
        val fixture = fixture()
        fixture.api.nextResponse = responseWithUnmatchedSecondDay()

        fixture.load(forecastDays = 2)

        val shown = requireNotNull(fixture.repository.peek(PLACE, MODEL))
        assertEquals(listOf("2099-01-01"), requireNotNull(shown.hourlyData).dailyForecasts.map { it.date })
        assertEquals(2, shown.forecastDays)
        assertTrue(fixture.isCurrent(forecastDays = 2), "the days asked for are there")
    }

    @Test
    fun validShorterReturnedHorizonCanBeCached() = runTest {
        val fixture = fixture()

        fixture.load(forecastDays = 7)

        assertEquals(7, fixture.repository.peek(PLACE, MODEL)?.forecastDays)
        assertEquals(7, fixture.store.read(PLACE.id, MODEL.apiName)?.forecastDays)
        // The days asked for were asked: the next load is served without a request.
        fixture.load(forceRefresh = false, forecastDays = 7)
        assertEquals(1, fixture.api.forecastRequests)
    }

    @Test
    fun aromeHdWithMissingWeatherCodesPublishesAndCachesBothDays() = runTest {
        val model = ForecastModel.METEOFRANCE_AROME
        val fixture = fixture(model = model)
        val valid = twoDayResponse()
        fixture.api.nextResponse = valid.copy(
            daily = requireNotNull(valid.daily).copy(weatherCodes = listOf(null, null)),
        )

        fixture.load(forecastDays = 2)

        val snapshot = requireNotNull(fixture.repository.peek(PLACE, model))
        val days = requireNotNull(snapshot.hourlyData).dailyForecasts
        assertEquals(model, snapshot.resolvedModel)
        assertEquals(2, snapshot.forecastDays)
        assertEquals(listOf("2099-01-01", "2099-01-02"), days.map { it.date })
        assertEquals(List(2) { WeatherCondition.UNKNOWN }, days.map { WeatherCode.condition(it.weatherCode) })
        val cached = requireNotNull(fixture.store.read(PLACE.id, model.apiName))
        assertEquals(2, cached.forecastDays)
        assertEquals(snapshot.hourlyData, Json.decodeFromString<HourlyForecastData>(cached.hourlyDataJson))
    }

    @Test
    fun aForecastSavedUnderTheFormerNameIsShownUntilTheDownloadThatReplacesIt() = runTest {
        val model = ForecastModel.METEOFRANCE_AROME
        val formerName = requireNotNull(model.formerApiName)
        val fixture = fixture(model = model)
        fixture.store.upsert(record().copy(requestedModelApiName = formerName, resolvedModelApiName = formerName))

        val saved = assertNotNull(fixture.repository.savedForecast(PLACE, model))
        assertEquals(model, saved.resolvedModel)

        fixture.load(forceRefresh = false)
        assertEquals(1, fixture.api.forecastRequests, "a current record of the former name is not kept")
        fixture.load(forceRefresh = false)
        assertEquals(1, fixture.api.forecastRequests)
        assertNotNull(fixture.store.read(PLACE.id, model.apiName))
    }

    @Test
    fun validationChecksOnlyTheRequestedPartOfALongerResponse() = runTest {
        val fixture = fixture()
        fixture.api.nextResponse = responseWithUnmatchedSecondDay()

        fixture.load(forecastDays = 1)

        assertEquals(1, fixture.repository.peek(PLACE, MODEL)?.forecastDays)
        assertEquals(1, fixture.store.read(PLACE.id, MODEL.apiName)?.forecastDays)
    }

    @Test
    fun incompleteDatabaseRecordIsReplacedByANetworkForecast() = runTest {
        val fixture = fixture()
        val valid = response()
        val incompleteData = valid.copy(hourly = valid.hourly.copy(dewPoint2m = null)).toHourlyForecastData()
        fixture.store.upsert(
            record().copy(hourlyDataJson = Json.encodeToString(HourlyForecastData.serializer(), incompleteData)),
        )

        fixture.load(forceRefresh = false)

        assertEquals(
            valid.toHourlyForecastData(),
            fixture.repository.peek(PLACE, MODEL)?.hourlyData,
        )
        val repaired = requireNotNull(fixture.store.read(PLACE.id, MODEL.apiName))
        assertEquals(valid.toHourlyForecastData(), Json.decodeFromString<HourlyForecastData>(repaired.hourlyDataJson))
    }

    @Test
    fun databaseRecordForFewerDaysIsReplacedByANetworkForecast() = runTest {
        val fixture = fixture()
        fixture.store.upsert(record().copy(forecastDays = 1))
        val twoDays = twoDayResponse()
        fixture.api.nextResponse = twoDays

        fixture.load(forceRefresh = false, forecastDays = 2)

        assertEquals(
            twoDays.toHourlyForecastData(),
            fixture.repository.peek(PLACE, MODEL)?.hourlyData,
        )
        val repaired = requireNotNull(fixture.store.read(PLACE.id, MODEL.apiName))
        assertEquals(twoDays.toHourlyForecastData(), Json.decodeFromString<HourlyForecastData>(repaired.hourlyDataJson))
        assertEquals(1, fixture.api.forecastRequests)

        assertEquals(2, repaired.forecastDays, "the saved row now covers the days asked")

        fixture.load(forceRefresh = false, forecastDays = 2)
        assertEquals(1, fixture.api.forecastRequests, "none until it is due")
    }

    @Test
    fun failedDownloadLeavesTheExpiredSavedForecastAndReportsTheReason() = runTest {
        for (forceRefresh in listOf(false, true)) {
            val fixture = fixture()
            fixture.store.upsert(record())
            fixture.nowMillis = NOW + 11 * HOUR
            fixture.api.failure = IOException("Unable to resolve host")

            val error = runCatching { fixture.load(forceRefresh = forceRefresh) }.exceptionOrNull()

            assertEquals(ForecastLoadError.Offline, error?.toForecastLoadError())
            assertNull(fixture.repository.peek(PLACE, MODEL), "nothing is put in memory")
            val shown = requireNotNull(fixture.repository.savedForecast(PLACE, MODEL))
            assertEquals(NOW, shown.updatedAtUtcMillis)
            assertTrue(fixture.nowMillis >= shown.expiresAtMillis(MODEL), "must be marked stale")

            fixture.api.failure = null
            fixture.load(forceRefresh = forceRefresh)
            assertEquals(
                fixture.nowMillis,
                fixture.repository.peek(PLACE, MODEL)?.updatedAtUtcMillis,
            )
        }
    }

    @Test
    fun savedForecastIsNothingWhenAllSavedDaysAreOver() = runTest {
        val fixture = fixture()
        fixture.store.upsert(record())
        fixture.nowMillis = NOW + 12 * HOUR
        fixture.api.failure = IOException("Unable to resolve host")

        runCatching { fixture.load(forceRefresh = false) }

        assertNull(fixture.repository.savedForecast(PLACE, MODEL))
    }

    @Test
    fun forecastFromAClockThatWasAheadIsLoadedAgain() = runTest {
        val fixture = fixture()
        fixture.load()

        fixture.nowMillis = NOW - 5 * 60_000L
        assertTrue(fixture.isCurrent(), "five minutes are tolerated")
        fixture.nowMillis = NOW - HOUR
        assertFalse(fixture.isCurrent())

        fixture.load(forceRefresh = false)
        val shown = fixture.repository.peek(PLACE, MODEL)
        assertEquals(NOW - HOUR, shown?.updatedAtUtcMillis)
    }

    @Test
    fun memoryKeepsTheLatestForecasts() = runTest {
        val fixture = fixture()
        fixture.load()
        val others = List(MAX_FORECASTS_IN_MEMORY + 3) { PLACE.copy(id = "place-$it") }

        others.forEach { fixture.load(place = it) }

        val cached = others.filter { fixture.repository.peek(it, MODEL) != null }
        assertEquals(others.takeLast(MAX_FORECASTS_IN_MEMORY), cached)
        assertNull(fixture.repository.peek(PLACE, MODEL))
    }

    @Test
    fun aDownloadIsSavedAndOpensAfterARestartWithoutARequest() = runTest {
        val fixture = fixture()
        fixture.load()
        val downloaded = fixture.repository.peek(PLACE, MODEL)
        val restarted = fixture(store = fixture.store)

        restarted.load(forceRefresh = false)
        runCurrent()

        assertEquals(downloaded, restarted.repository.peek(PLACE, MODEL))
        assertEquals(0, restarted.api.forecastRequests)
        assertEquals(0, restarted.terrainRequests)
    }

    @Test
    fun aRefreshDownloadsAForecastWhoseRunIsUnknown() = runTest {
        val fixture = fixture()

        repeat(2) { fixture.load(forceRefresh = true) }

        assertEquals(2, fixture.api.forecastRequests)
    }

    @Test
    fun forecastExpiresAtMidnightOfTheLocation() = runTest {
        val fixture = fixture()
        // 21:30 UTC is 22:30 in Berlin, before the next model update at 00:00 UTC.
        fixture.nowMillis = NOW + 9 * HOUR + HOUR / 2
        fixture.api.nextResponse = response().copy(timezone = "Europe/Berlin", utcOffsetSeconds = 3_600)

        fixture.load()

        assertEquals(NOW + 11 * HOUR, fixture.repository.peek(PLACE, MODEL)?.expiresAtMillis(MODEL))
    }

    @Test
    fun theModelRunIsSavedWithTheForecastAndDecidesWhenItIsOutdated() = runTest {
        val asked = mutableListOf<ForecastModel>()
        val lookup = ModelRunLookup { model, _, _ -> asked += model; D2_RUN }
        val fixture = fixture(modelRuns = lookup)
        fixture.load()
        val restarted = fixture(store = fixture.store, modelRuns = lookup)
        restarted.nowMillis = NOW + HOUR

        restarted.load(forceRefresh = false)

        assertEquals(listOf(MODEL), asked)
        val opened = requireNotNull(restarted.repository.peek(PLACE, MODEL))
        assertEquals(D2_RUN, opened.modelRun)
        val due = D2_RUN.nextRunExpectedAtMillis(NOW)
        assertEquals(due, opened.expiresAtMillis(MODEL))
        assertFalse(opened.isOutdatedFor(MODEL, dayIndex = 0, nowMillis = due - 1))
        assertTrue(opened.isOutdatedFor(MODEL, dayIndex = 1, nowMillis = due))
        assertFalse(opened.isOutdatedFor(MODEL, dayIndex = 2, nowMillis = due))
    }

    @Test
    fun aForecastSavedWithoutARunStillOpens() = runTest {
        val fixture = fixture()
        fixture.store.upsert(record())
        fixture.api.failure = IOException("offline")

        fixture.load(forceRefresh = false)

        val opened = requireNotNull(fixture.repository.peek(PLACE, MODEL))
        assertNull(opened.modelRun)
        assertEquals(nextExpectedModelUpdateMillis(NOW, MODEL), opened.expiresAtMillis(MODEL))
    }

    @Test
    fun aRefreshWithoutANewerRunOfAnyMemberKeepsTheForecastAndStartsItsAgeAgain() = runTest {
        val runs = Runs()
        val fixture = fixture(runs = runs)
        fixture.load()
        val downloaded = requireNotNull(fixture.repository.peek(PLACE, MODEL))
        val summary = requireNotNull(fixture.store.read(PLACE.id, MODEL.apiName)?.summaryJson)

        repeat(2) { round ->
            fixture.nowMillis = NOW + (round + 1) * 20 * MINUTE
            fixture.load(forceRefresh = true)
        }

        assertEquals(1, fixture.api.forecastRequests)
        val kept = downloaded.copy(updatedAtUtcMillis = NOW + 40 * MINUTE)
        assertEquals(kept, fixture.repository.peek(PLACE, MODEL))
        val record = requireNotNull(fixture.store.read(PLACE.id, MODEL.apiName))
        assertEquals(kept.updatedAtUtcMillis, record.fetchedAtMillis)
        assertEquals(kept.expiresAtMillis(MODEL), record.nextExpectedUpdateMillis)
        assertEquals(summary, record.summaryJson)
        assertEquals(kept, fixture.repository.savedForecast(PLACE, MODEL))
    }

    @Test
    fun aNewerRunOfAnyMemberDownloads() = runTest {
        for (member in requireNotNull(memberModelsFor(MODEL, PLACE.latitude, PLACE.longitude))) {
            val runs = Runs()
            val fixture = fixture(runs = runs)
            fixture.load()
            runs.publish(member, availableAtMillis = NOW + 5 * MINUTE)
            fixture.nowMillis = NOW + 20 * MINUTE

            fixture.load(forceRefresh = true)

            assertEquals(2, fixture.api.forecastRequests, "a newer run of $member")
        }
    }

    @Test
    fun aMemberThatCannotBeReadDownloads() = runTest {
        for (member in requireNotNull(memberModelsFor(MODEL, PLACE.latitude, PLACE.longitude))) {
            val runs = Runs()
            val fixture = fixture(runs = runs)
            fixture.load()
            runs.byModel -= member
            fixture.nowMillis = NOW + 20 * MINUTE

            fixture.load(forceRefresh = true)

            assertEquals(2, fixture.api.forecastRequests, "no run of $member")
        }
    }

    @Test
    fun aRunThatWasAvailableLessThanTheSpreadBeforeTheDownloadDownloads() = runTest {
        for (member in listOf(KeyModel.ICON_D2, KeyModel.ICON_GLOBAL)) {
            for ((age, requests) in listOf(RUN_SPREAD_MILLIS to 1, RUN_SPREAD_MILLIS - 1 to 2)) {
                val runs = Runs()
                runs.publish(member, availableAtMillis = NOW - age)
                val fixture = fixture(runs = runs)
                fixture.load()
                fixture.nowMillis = NOW + 20 * MINUTE

                fixture.load(forceRefresh = true)

                assertEquals(requests, fixture.api.forecastRequests, "$member available $age ms before")
            }
        }
    }

    @Test
    fun bestMatchDownloadsOnEveryRefresh() = runTest {
        val fixture = fixture(model = ForecastModel.BEST_MATCH, runs = Runs())

        repeat(2) { fixture.load(forceRefresh = true) }

        assertEquals(2, fixture.api.forecastRequests)
    }

    @Test
    fun theSameRunAfterLocalMidnightDownloads() = runTest {
        val runs = Runs()
        val fixture = fixture(runs = runs)
        val evening = NOW + 11 * HOUR + 50 * MINUTE
        KeyModel.entries.forEach { runs.publish(it, availableAtMillis = evening - HOUR) }
        fixture.nowMillis = evening
        fixture.load()
        fixture.nowMillis = NOW + 12 * HOUR

        fixture.load(forceRefresh = true)

        assertEquals(2, fixture.api.forecastRequests)
        assertEquals(listOf(KeyModel.ICON_D2), runs.asked, "no run check before a download that is certain")
    }

    @Test
    fun onlyAWholeForecastOfAKnownRunAndTimeIsKept() = runTest {
        val whole = record().copy(modelRun = D2_RUN)
        val valid = response()
        val gap = valid.copy(hourly = valid.hourly.copy(dewPoint2m = null)).toHourlyForecastData()
        val daysAgo = 73 * HOUR
        val oldRun = D2_RUN.copy(
            initialisedAtMillis = D2_RUN.initialisedAtMillis - daysAgo,
            availableAtMillis = D2_RUN.availableAtMillis - daysAgo,
        )
        val records = mapOf(
            "whole" to whole,
            "of a fallback model" to whole.copy(resolvedModelApiName = ForecastModel.ICON_D2.apiName),
            "without a run" to whole.copy(modelRun = null),
            "from a clock that was ahead" to whole.copy(fetchedAtMillis = NOW + HOUR),
            "for fewer days" to whole.copy(forecastDays = 0),
            "with a gap" to whole.copy(hourlyDataJson = Json.encodeToString(HourlyForecastData.serializer(), gap)),
            "of 73 hours ago" to whole.copy(fetchedAtMillis = NOW - daysAgo, modelRun = oldRun),
            "older than its run" to whole.copy(modelRun = D2_RUN.copy(availableAtMillis = NOW + HOUR)),
        )
        for ((name, record) in records) {
            val runs = Runs()
            if (record.modelRun == oldRun) KeyModel.entries.forEach { runs.byModel[it] = oldRun.copy(keyModel = it) }
            val fixture = fixture(runs = runs)
            fixture.store.upsert(record)
            fixture.nowMillis = NOW + 20 * MINUTE

            fixture.load(forceRefresh = true)

            assertEquals(if (name == "whole") 0 else 1, fixture.api.forecastRequests, "a forecast $name")
            // A download asks for the run of the key model only.
            if (name != "whole") assertEquals(listOf(KeyModel.ICON_D2), runs.asked, "the runs for a forecast $name")
        }
    }

    @Test
    fun aDayThatEndsDuringTheRunCheckDownloads() = runTest {
        val runs = Runs()
        val fixture = fixture(runs = runs)
        fixture.load()
        val gate = Gate()
        runs.gate = gate
        fixture.nowMillis = NOW + 12 * HOUR - 1
        val load = launch { fixture.load(forceRefresh = true) }
        gate.entered.await()

        fixture.nowMillis = NOW + 12 * HOUR
        gate.release.complete(Unit)
        load.join()

        assertEquals(2, fixture.api.forecastRequests)
    }

    @Test
    fun aForecastThatAnotherTabSavedWithTheNewestRunIsTakenFromTheStore() = runTest {
        val runs = Runs()
        val store = GatedStore()
        val thisTab = fixture(store = store, runs = runs)
        val otherTab = fixture(store = store, runs = runs)
        thisTab.load()
        KeyModel.entries.forEach { runs.publish(it, availableAtMillis = NOW + HOUR) }
        otherTab.nowMillis = NOW + 2 * HOUR
        otherTab.load(forceRefresh = true)
        thisTab.nowMillis = NOW + 2 * HOUR + 20 * MINUTE

        thisTab.load(forceRefresh = true)

        assertEquals(listOf(1, 1), listOf(thisTab, otherTab).map { it.api.forecastRequests })
        val shown = requireNotNull(thisTab.repository.peek(PLACE, MODEL))
        assertEquals(runs.byModel[KeyModel.ICON_D2], shown.modelRun)
    }

    @Test
    fun aForecastSavedDuringTheRunCheckIsNotReplacedByTheOlderOne() = runTest {
        val runs = Runs()
        val fixture = fixture(runs = runs)
        fixture.load()
        val gate = Gate()
        runs.gate = gate
        fixture.nowMillis = NOW + 20 * MINUTE
        val load = launch { fixture.load(forceRefresh = true) }
        gate.entered.await()

        fixture.store.upsert(record().copy(fetchedAtMillis = NOW + 19 * MINUTE, modelRun = D2_RUN))
        gate.release.complete(Unit)
        load.join()

        assertEquals(2, fixture.api.forecastRequests)
    }

    @Test
    fun clearDuringTheRunCheckKeepsNothing() = runTest {
        val runs = Runs()
        val fixture = fixture(runs = runs)
        fixture.load()
        val gate = Gate()
        runs.gate = gate
        fixture.nowMillis = NOW + 20 * MINUTE
        val load = launch { assertSuperseded { fixture.load(forceRefresh = true) } }
        gate.entered.await()

        fixture.repository.clearAllCaches()
        gate.release.complete(Unit)
        load.join()

        fixture.assertEmpty()
        assertEquals(1, fixture.api.forecastRequests)
    }

    @Test
    fun anExpiredForecastWithTheSameRunLoadsWithoutARequest() = runTest {
        val fixture = fixture(runs = Runs())
        fixture.load()
        fixture.nowMillis = requireNotNull(fixture.repository.peek(PLACE, MODEL)).expiresAtMillis(MODEL)

        fixture.load(forceRefresh = false)

        assertEquals(1, fixture.api.forecastRequests)
        assertTrue(fixture.isCurrent())
    }

    @Test
    fun aDownloadDeletesTheForecastsTooOldToStandIn() = runTest {
        val fixture = fixture()
        val old = record().copy(placeId = "old", fetchedAtMillis = NOW - FORECAST_CACHE_RETENTION_MILLIS - 1)
        val kept = record().copy(placeId = "kept", fetchedAtMillis = NOW - FORECAST_CACHE_RETENTION_MILLIS)
        fixture.store.upsert(old)
        fixture.store.upsert(kept)

        fixture.load()

        assertNull(fixture.store.read("old", MODEL.apiName))
        assertEquals(kept, fixture.store.read("kept", MODEL.apiName))
    }

    /** A download that a source change or a cleared cache made obsolete fails and keeps nothing. */
    private suspend fun assertSuperseded(load: suspend () -> Unit) {
        val error = runCatching { load() }.exceptionOrNull()
        assertTrue(error is SupersededForecastException, "expected a superseded request, got $error")
    }

    private suspend fun TestScope.assertRejectedRefresh(
        incompleteResponse: OpenMeteoHourlyForecastResponse,
        forecastDays: Int = 1,
        initialResponse: OpenMeteoHourlyForecastResponse = response(),
    ) {
        val fixture = fixture()
        fixture.api.nextResponse = initialResponse
        fixture.load()
        val previousSnapshot = fixture.repository.peek(PLACE, MODEL)
        val previousRecord = fixture.store.read(PLACE.id, MODEL.apiName)
        fixture.api.nextResponse = incompleteResponse

        val error = runCatching { fixture.load(forecastDays = forecastDays) }.exceptionOrNull()

        assertTrue(error is IncompleteForecastDataException, "Incomplete refresh must signal failure")
        assertNotNull(previousSnapshot)
        assertNotNull(previousRecord)
        assertEquals(previousSnapshot, fixture.repository.peek(PLACE, MODEL))
        assertEquals(previousRecord, fixture.store.read(PLACE.id, MODEL.apiName))
    }

    private fun TestScope.fixture(
        networkGate: Gate? = null,
        model: ForecastModel = MODEL,
        terrain: KeyValueStorage = InMemoryKeyValueStorage(),
        store: GatedStore = GatedStore(),
        modelRuns: ModelRunLookup = ModelRunLookup.NONE,
        runs: Runs? = null,
    ) = Fixture(this, networkGate, model, terrain, store, modelRuns, runs)

    private class Fixture(
        scope: TestScope,
        networkGate: Gate?,
        private val model: ForecastModel,
        terrain: KeyValueStorage,
        val store: GatedStore,
        modelRuns: ModelRunLookup,
        runs: Runs?,
    ) {
        private val dispatcher = UnconfinedTestDispatcher(scope.testScheduler)
        val source = MutableStateFlow(DataSourcePreference.REAL)
        val api = FakeApi(networkGate, model)
        var nowMillis = NOW
        var terrainRequests = 0
        val terrainAnswer = CompletableDeferred<List<Double>?>()
        val repository = DefaultForecastRepository(
            source = source,
            fetch = OpenMeteoRemoteDataSource(api)::getHourlyForecastWithFallback,
            madeUp = { _, _, model, days ->
                ForecastSnapshot(nowMillis, resolvedModel = model, forecastDays = days)
            },
            store = store,
            modelRuns = runs?.let { ModelRunRepository(it::read) { nowMillis } } ?: modelRuns,
            terrain = TerrainHeightsRepository(
                storage = terrain,
                fetch = { _, _ ->
                    terrainRequests += 1
                    terrainAnswer.await()
                },
                favoritePlaces = { emptyList() },
                scope = scope.backgroundScope,
                nowMillis = { nowMillis },
            ),
            json = Json,
            nowMillis = { nowMillis },
            dispatcher = dispatcher,
        )

        suspend fun load(place: SavedPlace = PLACE, forceRefresh: Boolean = true, forecastDays: Int = 1) {
            api.expectedForecastDays = forecastDays
            repository.loadForecast(place, forceRefresh, model, forecastDays)
        }

        fun isCurrent(forecastDays: Int = 1): Boolean =
            repository.peek(PLACE, model)?.isCurrent(model, forecastDays, nowMillis) == true

        suspend fun shownHeights(): List<Double>? =
            requireNotNull(repository.peek(PLACE, model)?.let { repository.withTerrain(PLACE, it).first() }?.hourlyData)
                .terrainHeightsM

        suspend fun assertEmpty() {
            assertNull(repository.peek(PLACE, model))
            assertNull(store.read(PLACE.id, model.apiName))
        }
    }

    /** What Open-Meteo names as the latest run of each model: at first the one of 09:00, available since 11:00. */
    private class Runs {
        val byModel = KeyModel.entries.associateWith { D2_RUN.copy(keyModel = it) }.toMutableMap()
        val asked = mutableListOf<KeyModel>()
        var gate: Gate? = null

        fun publish(model: KeyModel, availableAtMillis: Long) {
            byModel[model] = ModelRun(model, availableAtMillis - 2 * HOUR, availableAtMillis, 3 * HOUR)
        }

        suspend fun read(model: KeyModel): ModelRun {
            asked += model
            gate?.await()
            return byModel[model] ?: throw IOException("Unreadable")
        }
    }

    private class Gate(private val expectedEntries: Int = 1) {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        private var entries = 0

        suspend fun await() {
            entries += 1
            if (entries == expectedEntries) entered.complete(Unit)
            release.await()
        }
    }

    private class GatedStore : ForecastCacheStore {
        private val delegate = InMemoryForecastCacheStore()
        var readGate: Gate? = null
        var writeGate: Gate? = null
        var writes = 0

        override suspend fun read(placeId: String, requestedModelApiName: String): ForecastCacheRecord? {
            val record = delegate.read(placeId, requestedModelApiName)
            readGate?.await()
            return record
        }

        override suspend fun upsert(record: ForecastCacheRecord) {
            writes += 1
            writeGate?.await()
            delegate.upsert(record)
        }

        override suspend fun deleteOlderThan(cutoffMillis: Long) = delegate.deleteOlderThan(cutoffMillis)

        override suspend fun deleteAll() = delegate.deleteAll()
    }

    private class FakeApi(private val gate: Gate?, private val model: ForecastModel) : OpenMeteoApi {
        var nextResponse = response()
        var expectedForecastDays = 1
        var failure: Exception? = null

        var forecastRequests = 0

        override suspend fun getSeaLevelPressure(
            points: List<GeoPoint>,
            model: String,
            forecastDays: Int,
            timezone: String,
            withHumidity: Boolean,
            withTemperature: Boolean,
        ): List<OpenMeteoPressureResponse> = throw IOException("Unused")

        override suspend fun getHourlyForecast(
            latitude: Double,
            longitude: Double,
            hourly: String,
            daily: String,
            forecastDays: Int,
            timezone: String,
            models: String?,
        ): OpenMeteoHourlyForecastResponse {
            forecastRequests += 1
            assertEquals(expectedForecastDays, forecastDays)
            assertEquals(model.apiName, models ?: ForecastModel.BEST_MATCH.apiName)
            gate?.await()
            failure?.let { throw it }
            return nextResponse.copy(latitude = latitude, longitude = longitude)
        }
    }

    companion object {
        private val MODEL = ForecastModel.ICON_SEAMLESS
        /** Noon UTC of the first day in the responses below. */
        private const val NOW = 4_070_952_000_000L
        private const val MINUTE = 60_000L
        private const val HOUR = 60 * MINUTE
        /** ICON D2 of 09:00 UTC, available since 11:00. */
        private val D2_RUN = ModelRun(KeyModel.ICON_D2, NOW - 3 * HOUR, NOW - HOUR, updateIntervalMillis = 3 * HOUR)
        private val HEIGHTS = List(25) { 100.0 + it }
        private val PLACE = SavedPlace("brauneck", "Brauneck", 47.663, 11.523)

        private fun response() = OpenMeteoHourlyForecastResponse(
            latitude = PLACE.latitude,
            longitude = PLACE.longitude,
            timezone = "UTC",
            daily = OpenMeteoDailyResponse(
                time = listOf("2099-01-01"),
                temperatureMaxCelsius = listOf(18.0),
                temperatureMinCelsius = listOf(9.0),
                weatherCodes = listOf(1),
            ),
            hourly = OpenMeteoHourlyResponse(
                time = listOf("2099-01-01T12:00"),
                temperature2m = listOf(18.0),
                dewPoint2m = listOf(9.0),
                surfacePressure = listOf(950.0),
                windSpeed10m = listOf(12.0),
                windDirection10m = listOf(180.0),
                temperature850hPa = listOf(8.0),
                dewPoint850hPa = listOf(3.0),
                geopotentialHeight850hPa = listOf(1_500.0),
            ),
        )

        private fun responseWithUnmatchedSecondDay(): OpenMeteoHourlyForecastResponse {
            val valid = response()
            return valid.copy(
                daily = OpenMeteoDailyResponse(
                    time = listOf("2099-01-01", "2099-01-02"),
                    temperatureMaxCelsius = listOf(18.0, 19.0),
                    temperatureMinCelsius = listOf(9.0, 10.0),
                    weatherCodes = listOf(1, 1),
                ),
            )
        }

        private fun twoDayResponse(): OpenMeteoHourlyForecastResponse {
            val data = responseWithUnmatchedSecondDay()
            return data.copy(
                hourly = data.hourly.copy(
                    time = listOf("2099-01-01T12:00", "2099-01-02T12:00"),
                    temperature2m = listOf(18.0, 19.0),
                    dewPoint2m = listOf(9.0, 10.0),
                    windSpeed10m = listOf(12.0, 14.0),
                    windDirection10m = listOf(180.0, 190.0),
                ),
            )
        }

        private fun record() = ForecastCacheRecord(
            placeId = PLACE.id,
            requestedModelApiName = MODEL.apiName,
            resolvedModelApiName = MODEL.apiName,
            forecastDays = 1,
            hourlyDataJson = Json.encodeToString(HourlyForecastData.serializer(), response().toHourlyForecastData()),
            fetchedAtMillis = NOW,
            nextExpectedUpdateMillis = Long.MAX_VALUE,
        )
    }
}
