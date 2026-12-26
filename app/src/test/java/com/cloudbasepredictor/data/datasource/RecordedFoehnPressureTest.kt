package com.cloudbasepredictor.data.datasource

import com.cloudbasepredictor.data.foehn.FoehnLevelDay
import com.cloudbasepredictor.data.foehn.FoehnRepository
import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.data.forecast.InMemoryForecastCacheStore
import com.cloudbasepredictor.domain.foehn.FoehnProbability
import com.cloudbasepredictor.domain.foehn.FoehnSector
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.domain.foehn.FoehnZone
import java.io.File
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The simulated foehn follows the showcase days: the recorded foehn day of 2024-09-26 with its level and numbers, and
 * no foehn on the other days, in any month.
 */
class RecordedFoehnPressureTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val recording = json.decodeFromString<RecordedFoehnPoints>(
        File("src/main/assets/simulated/showcase_foehn_points.json").readText(),
    )

    @Test
    fun innsbruckHasLikelyFoehnWithItsNumbersOnTheFoehnDayAndNoneOnTheOthers() = runTest {
        listOf(JULY_11, DECEMBER_26).forEach { now ->
            val state = readyAt(INNSBRUCK_LATITUDE, INNSBRUCK_LONGITUDE, now)
            assertEquals(FoehnZone.NORTH_VALLEY, state.place.zone)
            val days = state.levelDays()

            assertEquals(DAYS, days.size)
            val foehnDay = days[SHOWCASE_FOEHN_DAY]
            // September keeps its summer table in December too: the winter one would allow "possible" at most.
            assertEquals("$now", FoehnSignal.LIKELY, foehnDay.daySignal)
            assertEquals(
                FoehnProbability(foehnTenths = 6, dangerTenths = 4, dangerAboutHalf = false),
                foehnDay.probability,
            )
            assertCalmOnTheOtherDays(days)
        }
    }

    @Test
    fun brauneckFarNorthHasPossibleFoehnWithoutANumber() = runTest {
        val days = readyAt(BRAUNECK_LATITUDE, BRAUNECK_LONGITUDE, DECEMBER_26).levelDays()

        assertEquals(FoehnSignal.POSSIBLE, days[SHOWCASE_FOEHN_DAY].daySignal)
        assertNull(days[SHOWCASE_FOEHN_DAY].probability)
        assertCalmOnTheOtherDays(days)
    }

    @Test
    fun bothSectorsKeepTheirRecordedHoursHumidityAndSeasonButNoTemperature() {
        FoehnSector.entries.forEach { sector ->
            val series = recordedFoehnPressureSeries(recording.points, sector, DECEMBER_26, recording.meta!!.days)

            assertEquals(sector.key, series.sectorKey)
            assertEquals(sector.points.map { it.name }, series.points)
            assertEquals(DAYS * HOURS_PER_DAY, series.hours.size)
            assertEquals("2026-12-26", series.hours.first().date)
            // The recording has the south and the north point; the pass of the cold-air step stays missing.
            val recorded = listOf(sector.south, sector.north).map { sector.points.indexOf(it) }
            assertTrue(series.hours.all { hour -> recorded.all { hour.pressureHpa[it] != null } })
            assertTrue(series.hours.all { hour -> recorded.all { hour.humidityPercent[it] != null } })
            assertEquals(sector.needsTemperature, series.withTemperature)
            val pass = sector.pass?.let { sector.points.indexOf(it) }?.takeIf { it >= 0 }
            assertTrue(series.hours.all { hour -> pass == null || hour.pressureHpa[pass] == null })
            assertTrue(series.hours.all { hour -> hour.temperatureC.all { it == null } })
            assertEquals("2024-09-26", series.ruleDates["2026-12-28"])
        }
    }

    @Test
    fun aRecordingWithABadRecordedDateIsRefusedInsideTheFetch() = runTest {
        val bad = recording.meta!!.days.map { RecordedFoehnDay(it.shown, recorded = "2024-9-26") }
        val state = FoehnRepository(
            store = InMemoryForecastCacheStore(),
            fetch = { sector -> recordedFoehnPressureSeries(recording.points, sector, DECEMBER_26, bad) },
            enabled = flowOf(true),
            nowMillis = { DECEMBER_26 },
        ).observe(INNSBRUCK_LATITUDE, INNSBRUCK_LONGITUDE).first { it != null && it !is FoehnState.Loading }

        assertTrue(state.toString(), state is FoehnState.Unavailable)
    }

    private fun assertCalmOnTheOtherDays(days: List<FoehnLevelDay>) {
        days.filterIndexed { index, _ -> index != SHOWCASE_FOEHN_DAY }.forEach { day ->
            assertTrue(day.date, day.hours.isNotEmpty() && day.hours.all { it.signal == FoehnSignal.NONE })
            assertEquals(day.date, FoehnSignal.NONE, day.daySignal)
            assertNull(day.date, day.probability)
        }
    }

    private suspend fun readyAt(latitude: Double, longitude: Double, nowMillis: Long): FoehnState.Ready =
        FoehnRepository(
            store = InMemoryForecastCacheStore(),
            fetch = { sector ->
                recordedFoehnPressureSeries(recording.points, sector, nowMillis, recording.meta?.days.orEmpty())
            },
            enabled = flowOf(true),
            nowMillis = { nowMillis },
        ).observe(latitude, longitude).filterIsInstance<FoehnState.Ready>().first()

    private companion object {
        const val JULY_11 = 1_783_764_000_000L // 2026-07-11 10:00 UTC
        const val DECEMBER_26 = 1_798_279_200_000L // 2026-12-26 10:00 UTC
        const val BRAUNECK_LATITUDE = 47.66347
        const val BRAUNECK_LONGITUDE = 11.52365
        const val INNSBRUCK_LATITUDE = 47.2692
        const val INNSBRUCK_LONGITUDE = 11.4041
        const val DAYS = 5
        const val HOURS_PER_DAY = 24
    }
}
