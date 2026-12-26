package com.cloudbasepredictor.data.foehn

import com.cloudbasepredictor.data.local.CachedForecastEntity
import com.cloudbasepredictor.data.local.CachedForecastSummary
import com.cloudbasepredictor.data.local.ForecastCacheDao
import com.cloudbasepredictor.data.local.RoomForecastCacheStore
import com.cloudbasepredictor.di.NetworkModule
import com.cloudbasepredictor.domain.foehn.FoehnSector
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The foehn answer goes through the forecast table of Room, beside the forecasts of the places. */
class FoehnStorageTest {
    private val dao = StoringForecastCacheDao()
    private var requests = 0

    private fun repository(fails: Boolean = false) = FoehnRepository(
        store = RoomForecastCacheStore(dao),
        fetch = { sector ->
            requests += 1
            if (fails) error("offline")
            series(sector)
        },
        enabled = MutableStateFlow(true),
        nowMillis = { NOW },
        json = NetworkModule.provideJson(),
    )

    @Test
    fun theAnswerIsSavedInTheForecastTableAndReadInTheNextSession() = runBlocking {
        val first = repository().observe(INNSBRUCK_LATITUDE, INNSBRUCK_LONGITUDE).settled() as FoehnState.Ready

        val row = dao.rows.single()
        assertEquals("foehn:bolzano-innsbruck", row.placeId)
        assertEquals("icon_seamless", row.modelApiName)
        assertEquals(NOW, row.fetchedAtMillis)

        val second = repository(fails = true).observe(INNSBRUCK_LATITUDE, INNSBRUCK_LONGITUDE).settled()

        assertEquals(1, requests)
        assertTrue(second is FoehnState.Ready)
        assertEquals(first.days, (second as FoehnState.Ready).days)
        assertFalse(second.isStale)
    }

    @Test
    fun aTableWithOnlyForecastsOfPlacesStillOpens() = runBlocking {
        val placeRow = CachedForecastEntity(
            placeId = "47.2692,11.4041",
            modelApiName = "icon_seamless",
            resolvedModelApiName = "icon_seamless",
            forecastDays = 7,
            hourlyDataJson = """{"latitude":47.27,"longitude":11.4,"hourlyPoints":[],"dailyForecasts":[]}""",
            fetchedAtMillis = NOW,
            nextExpectedUpdateMillis = NOW + 1,
        )
        dao.rows += placeRow

        val state = repository().observe(INNSBRUCK_LATITUDE, INNSBRUCK_LONGITUDE).settled()

        assertTrue(state is FoehnState.Ready)
        assertEquals(1, requests)
        assertEquals(placeRow, dao.getCachedForecast(placeRow.placeId, "icon_seamless"))
    }

    private suspend fun Flow<FoehnState?>.settled() = first { it !is FoehnState.Loading }

    private fun series(sector: FoehnSector) = FoehnPressureSeries(
        sectorKey = sector.key,
        points = sector.points.map { it.name },
        withHumidity = sector.needsHumidity,
        withTemperature = sector.needsTemperature,
        hours = (24..28).flatMap { day ->
            (0..23).map { hour ->
                FoehnPressureHour(
                    date = "2026-12-$day",
                    hour = hour,
                    pressureHpa = sector.points.mapIndexed { index, _ -> if (index == 0) 1_020.0 else 1_016.0 },
                    humidityPercent = sector.points.map { 60.0 },
                )
            }
        },
    )

    private class StoringForecastCacheDao : ForecastCacheDao {
        val rows = mutableListOf<CachedForecastEntity>()

        override suspend fun getCachedForecast(placeId: String, modelApiName: String): CachedForecastEntity? =
            rows.find { it.placeId == placeId && it.modelApiName == modelApiName }

        override suspend fun upsertForecast(entity: CachedForecastEntity) {
            rows.removeAll { it.placeId == entity.placeId && it.modelApiName == entity.modelApiName }
            rows += entity
        }

        override suspend fun deleteOlderThan(cutoffMillis: Long): Int = 0

        override suspend fun count(): Int = rows.size

        override suspend fun deleteBeyond(
            maxRows: Int,
            writtenPlaceId: String,
            writtenModelApiName: String,
            latestMillis: Long,
        ): Int = 0

        override suspend fun deleteAll() = rows.clear()

        override suspend fun getSummaries(placeIds: List<String>, modelApiName: String): List<CachedForecastSummary> =
            rows.filter { it.placeId in placeIds && it.modelApiName == modelApiName }.map { row ->
                CachedForecastSummary(
                    placeId = row.placeId,
                    modelApiName = row.modelApiName,
                    resolvedModelApiName = row.resolvedModelApiName,
                    fetchedAtMillis = row.fetchedAtMillis,
                    nextExpectedUpdateMillis = row.nextExpectedUpdateMillis,
                    modelRunModel = row.modelRunModel,
                    modelRunInitialisedAtMillis = row.modelRunInitialisedAtMillis,
                    modelRunAvailableAtMillis = row.modelRunAvailableAtMillis,
                    modelRunUpdateIntervalMillis = row.modelRunUpdateIntervalMillis,
                    summaryJson = row.summaryJson,
                )
            }

        override suspend fun updateSummary(
            placeId: String,
            modelApiName: String,
            fetchedAtMillis: Long,
            summaryJson: String,
        ) {
            rows.replaceAll { row ->
                val matches = row.placeId == placeId && row.modelApiName == modelApiName &&
                    row.fetchedAtMillis == fetchedAtMillis
                if (matches) row.copy(summaryJson = summaryJson) else row
            }
        }
    }

    private companion object {
        /** 2026-12-24 09:00 UTC. */
        const val NOW = 1_798_102_800_000L
        const val INNSBRUCK_LATITUDE = 47.2692
        const val INNSBRUCK_LONGITUDE = 11.4041
    }
}
