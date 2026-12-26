package com.cloudbasepredictor.data.datasource

import com.cloudbasepredictor.data.foehn.FoehnRepository
import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.data.forecast.InMemoryForecastCacheStore
import com.cloudbasepredictor.domain.foehn.FoehnSector
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import java.io.File
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The simulated foehn follows the showcase days: foehn on the recorded foehn day only. */
class RecordedFoehnPressureTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val points = json.decodeFromString<RecordedFoehnPoints>(
        File("src/main/assets/simulated/showcase_foehn_points.json").readText(),
    ).points
    private val nowMillis = 1_783_764_000_000L // 2026-07-11 10:00 UTC

    @Test
    fun brauneckHasFoehnOnTheFoehnDayAndNoneOnTheThermalsDay() = runTest {
        val days = readyAt(BRAUNECK_LATITUDE, BRAUNECK_LONGITUDE).days

        assertEquals("2026-07-11", days[THERMALS].date)
        assertTrue(days[THERMALS].hours.isNotEmpty())
        assertTrue(days[THERMALS].hours.all { it.signal == FoehnSignal.NONE })
        assertTrue(days[SHOWCASE_FOEHN_DAY].hours.count { it.signal >= FoehnSignal.LIKELY } >= FOEHN_HOURS)
        assertTrue(days[SHOWCASE_FOEHN_DAY].hours.any { it.signal == FoehnSignal.STRONG })
        days.filterIndexed { index, _ -> index != SHOWCASE_FOEHN_DAY }.forEach { day ->
            assertTrue(day.date, day.hours.all { it.signal == FoehnSignal.NONE })
        }
    }

    @Test
    fun bothSectorsKeepTheirRecordedHours() {
        FoehnSector.entries.forEach { sector ->
            val series = recordedFoehnPressureSeries(points, sector, nowMillis)
            assertEquals(sector.key, series.sectorKey)
            assertEquals(DAYS * HOURS_PER_DAY, series.hours.size)
            assertEquals("2026-07-11", series.hours.first().date)
            assertTrue(series.hours.all { it.differenceHpa != null })
        }
    }

    private suspend fun readyAt(latitude: Double, longitude: Double): FoehnState.Ready =
        FoehnRepository(
            store = InMemoryForecastCacheStore(),
            fetch = { sector -> recordedFoehnPressureSeries(points, sector, nowMillis) },
            enabled = flowOf(true),
            nowMillis = { nowMillis },
        ).observe(latitude, longitude).filterIsInstance<FoehnState.Ready>().first()

    private companion object {
        const val BRAUNECK_LATITUDE = 47.66347
        const val BRAUNECK_LONGITUDE = 11.52365
        const val THERMALS = 0
        const val DAYS = 5
        const val HOURS_PER_DAY = 24
        const val FOEHN_HOURS = 12
    }
}
