package com.cloudbasepredictor.data.forecast

import android.content.ContextWrapper
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.datasource.InMemoryDataSourceRepository
import com.cloudbasepredictor.data.datasource.SimulatedForecastDataSource
import com.cloudbasepredictor.data.local.DatabaseErrorManager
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
import com.cloudbasepredictor.testing.FakeSharedPreferences
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForecastRepositoryConcurrencyTest {
    @Test
    fun databaseFailureServesFromNetworkAndSkipsTheCacheForTheSession() = runBlocking {
        val fixture = Fixture()
        fixture.store.readFailure = IllegalStateException("database is locked")

        fixture.load(forceRefresh = false)
        fixture.load(forceRefresh = true)

        assertNotNull(fixture.repository.peek(PLACE, MODEL))
        assertEquals(1, fixture.store.reads)
        assertEquals(0, fixture.store.writes)
        assertFalse(fixture.errors.isCacheAvailable)
        assertFalse(fixture.errors.showError.value)
    }

    @Test
    fun savedForecastNeverThrowsAndReportsADatabaseFailure() = runBlocking {
        val fixture = Fixture()
        fixture.store.upsert(record())
        fixture.store.readFailure = IllegalStateException("database is locked")

        assertNull(fixture.repository.savedForecast(PLACE, MODEL))
        assertFalse(fixture.errors.isCacheAvailable)
    }

    @Test
    fun savedForecastIsTheUsableRecordOfTheRealSourceOnly() = runBlocking {
        val fixture = Fixture()
        fixture.store.upsert(record())
        fixture.nowMillis = NOW + 11 * HOUR

        assertEquals(NOW, fixture.repository.savedForecast(PLACE, MODEL)?.updatedAtUtcMillis)
        fixture.sources.setPreference(DataSourcePreference.SIMULATED)
        assertNull(fixture.repository.savedForecast(PLACE, MODEL))
    }

    @Test
    fun loadReturnsTheForecastItPublishesAndPeekShowsItForItsSourceOnly() = runBlocking {
        val fixture = Fixture()

        val loaded = fixture.repository.loadForecast(PLACE, forceRefresh = true, model = MODEL, forecastDays = 1)

        assertEquals(loaded, fixture.repository.peek(PLACE, MODEL)?.copy(
            hourlyData = loaded.hourlyData,
        ))
        assertEquals(loaded, fixture.repository.peek(PLACE, MODEL))
        fixture.sources.setPreference(DataSourcePreference.SIMULATED)
        assertNull(fixture.repository.peek(PLACE, MODEL))
    }

    @Test
    fun cacheGenerationChangesWithTheSourceAndEveryClear() = runBlocking {
        val fixture = Fixture()
        val first = fixture.repository.cacheGeneration.first()

        fixture.repository.clearAllCaches()
        val cleared = fixture.repository.cacheGeneration.first()
        fixture.sources.setPreference(DataSourcePreference.FAKE)
        val switched = fixture.repository.cacheGeneration.first()

        assertEquals(listOf(0L, 1L, 1L), listOf(first.clears, cleared.clears, switched.clears))
        assertEquals(DataSourcePreference.FAKE, switched.source)
    }

    @Test
    fun undecodableCachedRowIsACacheMissNotADatabaseFailure() = runBlocking {
        val fixture = Fixture()
        fixture.store.upsert(
            ForecastCacheRecord(
                placeId = PLACE.id,
                requestedModelApiName = MODEL.apiName,
                resolvedModelApiName = MODEL.apiName,
                forecastDays = 1,
                hourlyDataJson = "{not json",
                fetchedAtMillis = System.currentTimeMillis(),
                nextExpectedUpdateMillis = Long.MAX_VALUE,
            ),
        )

        fixture.load(forceRefresh = false)

        assertNotNull(fixture.repository.peek(PLACE, MODEL))
        assertTrue(fixture.errors.isCacheAvailable)
        assertEquals(2, fixture.store.writes)
    }

    @Test
    fun terrainHeightsJoinTheShownForecastAndOutliveItsRecord() = runBlocking {
        val terrain = InMemoryKeyValueStorage()
        val fixture = Fixture(terrain = terrain)
        // The forecast asks for the terrain and does not wait for it.
        fixture.load()
        assertEquals(1, fixture.terrainRequests)
        assertNull(fixture.shownHeights())

        fixture.terrainAnswer.complete(HEIGHTS)
        withTimeout(10_000) {
            val shown = requireNotNull(fixture.repository.peek(PLACE, MODEL))
            fixture.repository.withTerrain(PLACE, shown).first { it.hourlyData?.terrainHeightsM != null }
        }
        assertEquals(1, fixture.terrainRequests)

        fixture.repository.clearAllCaches()
        fixture.load()
        assertEquals(HEIGHTS, fixture.shownHeights())
        val restarted = Fixture(terrain = terrain)
        restarted.load()
        assertEquals(HEIGHTS, restarted.shownHeights())
        assertEquals(0, restarted.terrainRequests)
    }

    @Test
    fun clearDuringNetworkLoadPreventsMemoryAndDatabaseRepopulation() = runBlocking {
        withTimeout(5_000) {
            val gate = Gate()
            val fixture = Fixture(networkGate = gate)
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
    }

    @Test
    fun clearDuringDatabaseReadPreventsPublishingTheOldRecord() = runBlocking {
        withTimeout(5_000) {
            val fixture = Fixture()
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
    }

    @Test
    fun clearWaitsForAnAlreadyStartedDatabaseWriteThenDeletesIt() = runBlocking {
        withTimeout(5_000) {
            val fixture = Fixture()
            val gate = Gate()
            fixture.store.writeGate = gate
            val load = launch { fixture.load() }
            gate.entered.await()

            val clear = launch(Dispatchers.Unconfined) { fixture.repository.clearAllCaches() }
            gate.release.complete(Unit)
            load.join()
            clear.join()

            fixture.assertEmpty()
        }
    }

    @Test
    fun sourceChangeDuringNetworkLoadDiscardsTheOldSourceResult() = runBlocking {
        withTimeout(5_000) {
            val gate = Gate()
            val fixture = Fixture(networkGate = gate)
            val load = launch { assertSuperseded { fixture.load() } }
            gate.entered.await()

            fixture.sources.setPreference(DataSourcePreference.FAKE)
            gate.release.complete(Unit)
            load.join()

            fixture.assertEmpty()
        }
    }

    @Test
    fun sourceChangeDuringDatabaseMissDoesNotPublishAnotherSourceUnderTheOldRequest() = runBlocking {
        withTimeout(5_000) {
            val fixture = Fixture()
            val gate = Gate()
            fixture.store.readGate = gate
            val load = launch { assertSuperseded { fixture.load(forceRefresh = false) } }
            gate.entered.await()

            fixture.sources.setPreference(DataSourcePreference.FAKE)
            gate.release.complete(Unit)
            load.join()

            fixture.assertEmpty()
        }
    }

    @Test
    fun sourceChangeDuringDatabaseWritePreventsPublishingTheOldSource() = runBlocking {
        withTimeout(5_000) {
            val fixture = Fixture()
            val gate = Gate()
            fixture.store.writeGate = gate
            val load = launch { assertSuperseded { fixture.load() } }
            gate.entered.await()

            fixture.sources.setPreference(DataSourcePreference.FAKE)
            gate.release.complete(Unit)
            load.join()

            assertNull(fixture.repository.peek(PLACE, MODEL))
        }
    }

    @Test
    fun differentKeysCanFetchConcurrentlyAndBothRemainCached() = runBlocking {
        withTimeout(5_000) {
            val gate = Gate(expectedEntries = 2)
            val fixture = Fixture(networkGate = gate)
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
    }

    @Test
    fun fakeSourceHasEveryRequestedDayWithTheDataForTheCharts() = runBlocking {
        val fixture = Fixture()
        fixture.sources.setPreference(DataSourcePreference.FAKE)

        fixture.load(forecastDays = 6)

        val data = requireNotNull(fixture.repository.peek(PLACE, MODEL)?.hourlyData)
        assertEquals(6, data.dailyForecasts.size)
        assertEquals(data.localDateAt(NOW), data.dailyForecasts.first().date)
        assertTrue(data.hasRequiredForecastWindow(forecastDays = 6))
        assertTrue(data.dailyForecasts.indices.all { data.hasRequiredForecastInputs(it, stuveHour = 12) })
    }

    @Test
    fun newSourceRequestDoesNotReuseThePreviousSourcesMemoryCache() = runBlocking {
        val fixture = Fixture()
        fixture.sources.setPreference(DataSourcePreference.FAKE)
        fixture.load()
        fixture.sources.setPreference(DataSourcePreference.REAL)

        fixture.load(forceRefresh = false)

        val snapshot = fixture.repository.peek(PLACE, MODEL)
        assertNotNull(snapshot?.hourlyData)
        assertNotNull(fixture.store.read(PLACE.id, MODEL.apiName))
    }

    @Test
    fun cancelledLoadDoesNotPublishOrReportADatabaseError() = runBlocking {
        withTimeout(5_000) {
            val fixture = Fixture()
            val gate = Gate()
            fixture.store.writeGate = gate
            val load = launch { fixture.load() }
            gate.entered.await()
            load.cancelAndJoin()

            assertTrue(load.isCancelled)
            assertFalse(fixture.errors.showError.value)
            fixture.assertEmpty()
            fixture.repository.clearAllCaches()
        }
    }

    @Test
    fun refreshMissingSurfaceDataRetainsPreviousMemoryAndDatabaseCache() = runBlocking {
        val valid = response()
        assertRejectedRefresh(valid.copy(hourly = valid.hourly.copy(dewPoint2m = null)))
    }

    @Test
    fun refreshWithIncompleteEveningHourRetainsPreviousMemoryAndDatabaseCache() = runBlocking {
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
    fun refreshMissingWindDataRetainsPreviousMemoryAndDatabaseCache() = runBlocking {
        val valid = response()
        assertRejectedRefresh(valid.copy(hourly = valid.hourly.copy(windDirection10m = null)))
    }

    @Test
    fun refreshWithEmptyDataRetainsPreviousMemoryAndDatabaseCache() = runBlocking {
        assertRejectedRefresh(response().copy(daily = null, hourly = OpenMeteoHourlyResponse(emptyList())))
    }

    @Test
    fun refreshThatEndsBeforeTheShownDaysRetainsPreviousMemoryAndDatabaseCache() = runBlocking {
        assertRejectedRefresh(responseWithUnmatchedSecondDay(), forecastDays = 2, initialResponse = twoDayResponse())
    }

    @Test
    fun firstDownloadWithAGapInALaterDayKeepsTheDaysBeforeIt() = runBlocking {
        val fixture = Fixture()
        fixture.api.nextResponse = responseWithUnmatchedSecondDay()

        fixture.load(forecastDays = 2)

        val shown = requireNotNull(fixture.repository.peek(PLACE, MODEL))
        assertEquals(listOf("2099-01-01"), requireNotNull(shown.hourlyData).dailyForecasts.map { it.date })
        assertEquals(2, shown.forecastDays)
        assertTrue("the days asked for are there", fixture.isCurrent(forecastDays = 2))
    }

    @Test
    fun validShorterReturnedHorizonCanBeCached() = runBlocking {
        val fixture = Fixture()

        fixture.load(forecastDays = 7)

        assertEquals(7, fixture.repository.peek(PLACE, MODEL)?.forecastDays)
        assertEquals(7, fixture.store.read(PLACE.id, MODEL.apiName)?.forecastDays)
        // The days asked for were asked: the next load is served without a request.
        fixture.load(forceRefresh = false, forecastDays = 7)
        assertEquals(1, fixture.api.forecastRequests)
    }

    @Test
    fun aromeHdWithMissingWeatherCodesPublishesAndCachesBothDays() = runBlocking {
        val model = ForecastModel.METEOFRANCE_AROME
        val fixture = Fixture(model = model)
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
    fun validationChecksOnlyTheRequestedPartOfALongerResponse() = runBlocking {
        val fixture = Fixture()
        fixture.api.nextResponse = responseWithUnmatchedSecondDay()

        fixture.load(forecastDays = 1)

        assertEquals(1, fixture.repository.peek(PLACE, MODEL)?.forecastDays)
        assertEquals(1, fixture.store.read(PLACE.id, MODEL.apiName)?.forecastDays)
    }

    @Test
    fun incompleteDatabaseRecordIsReplacedByANetworkForecast() = runBlocking {
        val fixture = Fixture()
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
    fun databaseRecordForFewerDaysIsReplacedByANetworkForecast() = runBlocking {
        val fixture = Fixture()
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

        assertEquals("the saved row now covers the days asked", 2, repaired.forecastDays)

        fixture.load(forceRefresh = false, forecastDays = 2)
        assertEquals("none until it is due", 1, fixture.api.forecastRequests)
    }

    @Test
    fun failedDownloadLeavesTheExpiredSavedForecastAndReportsTheReason() = runBlocking {
        for (forceRefresh in listOf(false, true)) {
            val fixture = Fixture()
            fixture.store.upsert(record())
            fixture.nowMillis = NOW + 11 * HOUR
            fixture.api.failure = IOException("Unable to resolve host")

            val error = runCatching { fixture.load(forceRefresh = forceRefresh) }.exceptionOrNull()

            assertEquals(ForecastLoadError.Offline, error?.toForecastLoadError())
            assertNull("nothing is put in memory", fixture.repository.peek(PLACE, MODEL))
            val shown = requireNotNull(fixture.repository.savedForecast(PLACE, MODEL))
            assertEquals(NOW, shown.updatedAtUtcMillis)
            assertTrue("must be marked stale", fixture.nowMillis >= shown.expiresAtMillis(MODEL))

            fixture.api.failure = null
            fixture.load(forceRefresh = forceRefresh)
            assertEquals(
                fixture.nowMillis,
                fixture.repository.peek(PLACE, MODEL)?.updatedAtUtcMillis,
            )
        }
    }

    @Test
    fun savedForecastIsNothingWhenAllSavedDaysAreOver() = runBlocking {
        val fixture = Fixture()
        fixture.store.upsert(record())
        fixture.nowMillis = NOW + 12 * HOUR
        fixture.api.failure = IOException("Unable to resolve host")

        runCatching { fixture.load(forceRefresh = false) }

        assertNull(fixture.repository.savedForecast(PLACE, MODEL))
    }

    @Test
    fun forecastFromAClockThatWasAheadIsLoadedAgain() = runBlocking {
        val fixture = Fixture()
        fixture.load()

        fixture.nowMillis = NOW - 5 * 60_000L
        assertTrue("five minutes are tolerated", fixture.isCurrent())
        fixture.nowMillis = NOW - HOUR
        assertFalse(fixture.isCurrent())

        fixture.load(forceRefresh = false)
        val shown = fixture.repository.peek(PLACE, MODEL)
        assertEquals(NOW - HOUR, shown?.updatedAtUtcMillis)
    }

    @Test
    fun memoryKeepsTheLatestForecasts() = runBlocking {
        val fixture = Fixture()
        fixture.load()
        val others = List(MAX_FORECASTS_IN_MEMORY + 3) { PLACE.copy(id = "place-$it") }

        others.forEach { fixture.load(place = it) }

        val cached = others.filter { fixture.repository.peek(it, MODEL) != null }
        assertEquals(others.takeLast(MAX_FORECASTS_IN_MEMORY), cached)
        assertNull(fixture.repository.peek(PLACE, MODEL))
    }

    /** A download that a source change or a cleared cache made obsolete fails and keeps nothing. */
    private suspend fun assertSuperseded(load: suspend () -> Unit) {
        val error = runCatching { load() }.exceptionOrNull()
        assertTrue("expected a superseded request, got $error", error is SupersededForecastException)
    }

    private suspend fun assertRejectedRefresh(
        incompleteResponse: OpenMeteoHourlyForecastResponse,
        forecastDays: Int = 1,
        initialResponse: OpenMeteoHourlyForecastResponse = response(),
    ) {
        val fixture = Fixture()
        fixture.api.nextResponse = initialResponse
        fixture.load()
        val previousSnapshot = fixture.repository.peek(PLACE, MODEL)
        val previousRecord = fixture.store.read(PLACE.id, MODEL.apiName)
        fixture.api.nextResponse = incompleteResponse

        val error = runCatching { fixture.load(forecastDays = forecastDays) }.exceptionOrNull()

        assertTrue("Incomplete refresh must signal failure", error is IncompleteForecastDataException)
        assertNotNull(previousSnapshot)
        assertNotNull(previousRecord)
        assertEquals(previousSnapshot, fixture.repository.peek(PLACE, MODEL))
        assertEquals(previousRecord, fixture.store.read(PLACE.id, MODEL.apiName))
    }

    private class Fixture(
        networkGate: Gate? = null,
        private val model: ForecastModel = MODEL,
        terrain: KeyValueStorage = InMemoryKeyValueStorage(),
    ) {
        val store = GatedStore()
        val sources = InMemoryDataSourceRepository()
        private val context = ContextWrapper(null)
        val errors = DatabaseErrorManager(context, FakeSharedPreferences())
        val api = FakeApi(networkGate, model)
        var nowMillis = NOW
        var terrainRequests = 0
        val terrainAnswer = CompletableDeferred<List<Double>?>()
        val repository = InMemoryForecastRepository(
            openMeteoRemoteDataSource = OpenMeteoRemoteDataSource(api),
            dataSourceRepository = sources,
            simulatedForecastDataSource = SimulatedForecastDataSource(context, Json),
            forecastCacheStore = store,
            terrainHeightsRepository = TerrainHeightsRepository(
                storage = terrain,
                fetch = { _, _ ->
                    terrainRequests += 1
                    terrainAnswer.await()
                },
                favoritePlaces = { emptyList() },
                scope = CoroutineScope(Dispatchers.Unconfined),
            ),
            modelRunLookup = ModelRunLookup.NONE,
            databaseErrorManager = errors,
            json = Json,
            clock = { nowMillis },
            ioDispatcher = Dispatchers.Unconfined,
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
        var readFailure: Exception? = null
        var reads = 0
        var writes = 0

        override suspend fun read(placeId: String, requestedModelApiName: String): ForecastCacheRecord? {
            reads += 1
            readFailure?.let { throw it }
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
            assertEquals(model.apiName, models)
            gate?.await()
            failure?.let { throw it }
            return nextResponse.copy(latitude = latitude, longitude = longitude)
        }
    }

    companion object {
        private val MODEL = ForecastModel.ICON_SEAMLESS
        /** Noon UTC of the first day in the responses below. */
        private const val NOW = 4_070_952_000_000L
        private const val HOUR = 3_600_000L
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
