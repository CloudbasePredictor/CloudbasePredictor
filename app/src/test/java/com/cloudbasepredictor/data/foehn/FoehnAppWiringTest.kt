package com.cloudbasepredictor.data.foehn

import android.content.ContextWrapper
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.datasource.InMemoryDataSourceRepository
import com.cloudbasepredictor.data.forecast.ForecastCacheRecord
import com.cloudbasepredictor.data.forecast.ForecastCacheStore
import com.cloudbasepredictor.data.forecast.InMemoryForecastCacheStore
import com.cloudbasepredictor.data.local.DatabaseErrorManager
import com.cloudbasepredictor.data.remote.GeoPoint
import com.cloudbasepredictor.data.remote.OpenMeteoApi
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.OpenMeteoPressureHourly
import com.cloudbasepredictor.data.remote.OpenMeteoPressureResponse
import com.cloudbasepredictor.data.remote.OpenMeteoRemoteDataSource
import com.cloudbasepredictor.di.NetworkModule
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The foehn repository as the Android app builds it: real data only, and the health of the database respected. */
class FoehnAppWiringTest {
    private val api = PressureApi()
    private val sources = InMemoryDataSourceRepository()
    private val errors = DatabaseErrorManager(ContextWrapper(null), FakeSharedPreferences())

    private fun repository(store: ForecastCacheStore = InMemoryForecastCacheStore()) =
        NetworkModule.provideFoehnRepository(
            forecastCacheStore = store,
            databaseErrorManager = errors,
            remoteDataSource = OpenMeteoRemoteDataSource(api),
            preferences = userPreferences(FakeSharedPreferences()),
            dataSourceRepository = sources,
            clock = { NOW },
            json = NetworkModule.provideJson(),
        )

    @Test
    fun simulatedAndFakeDataAskForNoFoehn() = runBlocking {
        for (source in listOf(DataSourcePreference.SIMULATED, DataSourcePreference.FAKE)) {
            sources.setPreference(source)

            assertNull(source.name, repository().observe(INNSBRUCK_LATITUDE, INNSBRUCK_LONGITUDE).first())
        }
        assertEquals(0, api.requests)

        sources.setPreference(DataSourcePreference.REAL)
        assertTrue(repository().observe(INNSBRUCK_LATITUDE, INNSBRUCK_LONGITUDE).settled() is FoehnState.Ready)
        assertEquals(1, api.requests)
    }

    @Test
    fun aDatabaseFailureIsReportedAndTheTableIsLeftAloneAfterwards() = runBlocking {
        val store = FailingStore()

        val state = repository(store).observe(INNSBRUCK_LATITUDE, INNSBRUCK_LONGITUDE).settled()

        assertTrue("the answer is shown without the table", state is FoehnState.Ready)
        assertFalse(errors.isCacheAvailable)
        val callsAfterFailure = store.calls
        repository(store).observe(INNSBRUCK_LATITUDE, INNSBRUCK_LONGITUDE).settled()
        assertEquals(callsAfterFailure, store.calls)
    }

    private suspend fun Flow<FoehnState?>.settled() = first { it !is FoehnState.Loading }

    private class FailingStore : ForecastCacheStore {
        var calls = 0

        override suspend fun read(placeId: String, requestedModelApiName: String): ForecastCacheRecord? {
            calls += 1
            throw IllegalStateException("disk I/O")
        }

        override suspend fun upsert(record: ForecastCacheRecord) {
            calls += 1
            throw IllegalStateException("disk I/O")
        }

        override suspend fun deleteOlderThan(cutoffMillis: Long): Int = 0

        override suspend fun deleteAll() = Unit
    }

    private class PressureApi : OpenMeteoApi {
        var requests = 0

        override suspend fun getSeaLevelPressure(
            points: List<GeoPoint>,
            model: String,
            forecastDays: Int,
            timezone: String,
            withHumidity: Boolean,
            withTemperature: Boolean,
        ): List<OpenMeteoPressureResponse> {
            requests += 1
            val times = (0 until 24).map { hour -> "2026-12-24T%02d:00".format(hour) }
            val humidity = if (withHumidity) times.map { 60.0 } else null
            val temperature = if (withTemperature) times.map { 10.0 } else null
            return points.map {
                OpenMeteoPressureResponse(OpenMeteoPressureHourly(times, times.map { 1_015.0 }, humidity, temperature))
            }
        }

        override suspend fun getHourlyForecast(
            latitude: Double,
            longitude: Double,
            hourly: String,
            daily: String,
            forecastDays: Int,
            timezone: String,
            models: String?,
        ): OpenMeteoHourlyForecastResponse = throw IOException("Unused")
    }

    private companion object {
        /** 2026-12-24 09:00 UTC. */
        const val NOW = 1_798_102_800_000L
        const val INNSBRUCK_LATITUDE = 47.2692
        const val INNSBRUCK_LONGITUDE = 11.4041
    }
}
