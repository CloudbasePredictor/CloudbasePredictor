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
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.di.ForecastModule
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testing.FakeSharedPreferences
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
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

/** The shared repository with the Android parts: the guarded Room table and the made-up sources. */
class AndroidForecastRepositoryTest {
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
    fun clearingDeletesTheSavedForecastsAlsoAfterADatabaseFailure() = runBlocking {
        val fixture = Fixture()
        fixture.store.upsert(record())
        fixture.store.readFailure = IllegalStateException("database is locked")
        fixture.repository.savedForecast(PLACE, MODEL)
        assertFalse(fixture.errors.isCacheAvailable)

        fixture.repository.clearAllCaches()

        fixture.store.readFailure = null
        assertNull(fixture.store.read(PLACE.id, MODEL.apiName))
    }

    private class Fixture {
        val store = GatedStore()
        val sources = InMemoryDataSourceRepository()
        private val context = ContextWrapper(null)
        val errors = DatabaseErrorManager(context, FakeSharedPreferences())
        val repository = ForecastModule.provideForecastRepository(
            openMeteoRemoteDataSource = OpenMeteoRemoteDataSource(FakeApi),
            dataSourceRepository = sources,
            simulatedForecastDataSource = SimulatedForecastDataSource(context, Json),
            forecastCacheStore = store,
            terrainHeightsRepository = TerrainHeightsRepository(
                storage = InMemoryKeyValueStorage(),
                fetch = { _, _ -> null },
                favoritePlaces = { emptyList() },
                scope = CoroutineScope(Dispatchers.Unconfined),
                nowMillis = { NOW },
            ),
            modelRunLookup = ModelRunLookup.NONE,
            databaseErrorManager = errors,
            json = Json,
            clock = { NOW },
            ioDispatcher = Dispatchers.Unconfined,
        )

        suspend fun load(forceRefresh: Boolean = true, forecastDays: Int = 1) {
            repository.loadForecast(PLACE, forceRefresh, MODEL, forecastDays)
        }

        suspend fun assertEmpty() {
            assertNull(repository.peek(PLACE, MODEL))
            assertNull(store.read(PLACE.id, MODEL.apiName))
        }
    }

    private class Gate {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()

        suspend fun await() {
            entered.complete(Unit)
            release.await()
        }
    }

    private class GatedStore : ForecastCacheStore {
        private val delegate = InMemoryForecastCacheStore()
        var writeGate: Gate? = null
        var readFailure: Exception? = null
        var reads = 0
        var writes = 0

        override suspend fun read(placeId: String, requestedModelApiName: String): ForecastCacheRecord? {
            reads += 1
            readFailure?.let { throw it }
            return delegate.read(placeId, requestedModelApiName)
        }

        override suspend fun upsert(record: ForecastCacheRecord) {
            writes += 1
            writeGate?.await()
            delegate.upsert(record)
        }

        override suspend fun deleteOlderThan(cutoffMillis: Long) = delegate.deleteOlderThan(cutoffMillis)

        override suspend fun deleteAll() = delegate.deleteAll()
    }

    private object FakeApi : OpenMeteoApi {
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
        ): OpenMeteoHourlyForecastResponse = response()
    }

    companion object {
        private val MODEL = ForecastModel.ICON_SEAMLESS
        /** Noon UTC of the first day in the responses below. */
        private const val NOW = 4_070_952_000_000L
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
