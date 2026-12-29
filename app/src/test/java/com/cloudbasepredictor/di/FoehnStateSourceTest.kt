package com.cloudbasepredictor.di

import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.datasource.InMemoryDataSourceRepository
import com.cloudbasepredictor.data.foehn.FoehnRepository
import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.data.foehn.simulatedFoehnPressureSeries
import com.cloudbasepredictor.data.forecast.InMemoryForecastCacheStore
import com.cloudbasepredictor.data.time.AppClock
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** The foehn of Real data comes from the network only; Simulated and Fake data get the given series. */
@OptIn(ExperimentalCoroutinesApi::class)
class FoehnStateSourceTest {
    private val nowMillis = 1_783_764_000_000L // 2026-07-11 10:00 UTC
    private var realRequests = 0

    // The network fails, so a state from it is Unavailable and one from the built-in series is Ready.
    private val realRepository = FoehnRepository(
        store = InMemoryForecastCacheStore(),
        fetch = {
            realRequests++
            throw IOException("offline")
        },
        enabled = flowOf(true),
        nowMillis = { nowMillis },
    )
    private val dataSource = InMemoryDataSourceRepository()
    private val source = NetworkModule.provideFoehnStateSource(
        foehnRepository = realRepository,
        preferences = userPreferences(FakeSharedPreferences()),
        dataSourceRepository = dataSource,
        clock = AppClock { nowMillis },
        json = NetworkModule.provideJson(),
        simulatedFoehnPressure = { sector, now -> simulatedFoehnPressureSeries(sector, now) },
    )

    @Test
    fun eachDataSourceGetsItsOwnFoehn() = runTest {
        val states = mutableListOf<FoehnState?>()
        backgroundScope.launch { source.observe(BRAUNECK_LATITUDE, BRAUNECK_LONGITUDE).collect { states += it } }

        runCurrent()
        assertTrue(states.last() is FoehnState.Unavailable)
        assertEquals(1, realRequests)

        dataSource.setPreference(DataSourcePreference.SIMULATED)
        runCurrent()
        assertTrue(states.last() is FoehnState.Ready)

        dataSource.setPreference(DataSourcePreference.FAKE)
        runCurrent()
        assertTrue(states.last() is FoehnState.Ready)
        // The built-in series never asks the network.
        assertEquals(1, realRequests)

        // Back on Real data the simulated values do not stay: the network is asked again and fails.
        dataSource.setPreference(DataSourcePreference.REAL)
        runCurrent()
        assertTrue(states.last() is FoehnState.Unavailable)
        assertEquals(2, realRequests)
    }

    @Test
    fun theUserCanAskTheNetworkAgainAfterAFailure() = runTest {
        backgroundScope.launch { source.observe(BRAUNECK_LATITUDE, BRAUNECK_LONGITUDE).collect {} }
        runCurrent()
        assertEquals(1, realRequests)

        source.retryFailed()
        runCurrent()

        assertEquals(2, realRequests)
    }

    @Test
    fun aReturnOfTheNetworkAsksForAFoehnThatFailedWithoutIt() = runTest {
        backgroundScope.launch { source.observe(BRAUNECK_LATITUDE, BRAUNECK_LONGITUDE).collect {} }
        runCurrent()
        assertEquals(1, realRequests)

        source.retryAfterOffline()
        runCurrent()

        assertEquals(2, realRequests)
    }

    private companion object {
        const val BRAUNECK_LATITUDE = 47.66347
        const val BRAUNECK_LONGITUDE = 11.52365
    }
}
