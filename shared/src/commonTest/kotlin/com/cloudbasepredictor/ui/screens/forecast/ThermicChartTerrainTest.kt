package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.data.remote.PressureLevelPoint
import com.cloudbasepredictor.data.terrain.FLAT_TERRAIN_HEIGHTS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ThermicChartTerrainTest {
    @Test
    fun knownTerrainGivesEveryColumnOneStrength() {
        val chart = thermicChart(FLAT_HEIGHTS)

        val columns = chart.cells.groupBy { it.startMinuteOfDayLocal }
        assertTrue(columns.values.any { it.size > 1 })
        columns.values.forEach { cells -> assertEquals(1, cells.map { it.strengthMps }.distinct().size) }
        assertTrue(chart.slotAt(13).dryTopExcessC <= 1f)
    }

    @Test
    fun missingOrIncompleteHeightsKeepTheOlderFormula() {
        val chart = thermicChart(null)

        assertEquals(chart, thermicChart(FLAT_HEIGHTS.dropLast(1)))
        assertNotEquals(chart, thermicChart(FLAT_HEIGHTS))
        assertTrue(chart.slotAt(13).dryTopExcessC > 1f)
        val strengths = chart.cells.filter { it.startMinuteOfDayLocal == 13 * 60 }.map { it.strengthMps }
        assertTrue(strengths.distinct().size > 1)
    }

    @Test
    fun flatLandWithoutHeightsIsKnownTerrain() {
        assertEquals(thermicChart(FLAT_HEIGHTS), thermicChart(FLAT_TERRAIN_HEIGHTS))
        assertNotEquals(thermicChart(null), thermicChart(FLAT_TERRAIN_HEIGHTS))
    }

    @Test
    fun terrainIsMeasuredFromTheHeightTheForecastIsComputedFor() {
        val valley = List(1) { 500.0 } + List(24) { 1500.0 }

        assertNotEquals(thermicChart(FLAT_HEIGHTS), thermicChart(valley))
        assertEquals(thermicChart(valley), thermicChart(listOf(900.0) + valley.drop(1)))
    }

    @Test
    fun sunOfTheWholeDayOpensTheSlopesInTheMorning() {
        val valley = List(25) { 1500.0 }
        val sunny = weather(valley)
        val cloudyAfternoon = sunny.copy(
            hourlyPoints = sunny.hourlyPoints.map { if (it.hour > 9) it.copy(shortwaveRadiationWm2 = 100.0) else it },
        )

        val sunnyTop = buildThermicChartFromData(sunny, dayIndex = 0).slotAt(9).topNominalKm
        val cloudyTop = buildThermicChartFromData(cloudyAfternoon, dayIndex = 0).slotAt(9).topNominalKm

        assertTrue(sunnyTop > cloudyTop + 0.3f, "$sunnyTop over $cloudyTop")
    }

    @Test
    fun otherChartsDoNotDependOnTheTerrain() {
        val known = weather(FLAT_HEIGHTS)
        val unknown = weather(null)

        assertEquals(
            buildStuveChartFromData(unknown, dayIndex = 0, hour = 13),
            buildStuveChartFromData(known, dayIndex = 0, hour = 13),
        )
        assertEquals(
            buildWindChartFromData(unknown, dayIndex = 0, maxAltitudeKm = 4f),
            buildWindChartFromData(known, dayIndex = 0, maxAltitudeKm = 4f),
        )
        assertEquals(buildCloudChartFromData(unknown, dayIndex = 0), buildCloudChartFromData(known, dayIndex = 0))
    }

    private fun thermicChart(heights: List<Double>?) = buildThermicChartFromData(weather(heights), dayIndex = 0)

    private fun ThermicForecastChartUiModel.slotAt(hour: Int) =
        slotDiagnostics.single { it.startMinuteOfDayLocal == hour * 60 }

    private fun weather(terrainHeightsM: List<Double>?) = HourlyForecastData(
        latitude = 47.0,
        longitude = 0.0,
        elevation = 500.0,
        dailyForecasts = emptyList(),
        terrainHeightsM = terrainHeightsM,
        hourlyPoints = (0..23).map { hour ->
            HourlyPoint(
                date = "2026-06-21",
                hour = hour,
                temperature2mC = if (hour in 11..18) 17.0 else 14.0,
                dewPoint2mC = 3.0,
                cloudCoverLowPercent = 0.0,
                cloudCoverMidPercent = 0.0,
                cloudCoverHighPercent = 0.0,
                precipitationMm = 0.0,
                precipitationProbabilityPercent = 0.0,
                windSpeed10mKmh = 5.0,
                windDirection10mDeg = 270.0,
                capeJKg = 200.0,
                freezingLevelHeightM = 3000.0,
                surfacePressureHpa = 955.0,
                shortwaveRadiationWm2 = 750.0,
                isDay = if (hour in 5..20) 1.0 else 0.0,
                pressureLevels = LEVELS,
            )
        },
    )

    private companion object {
        val FLAT_HEIGHTS = List(25) { 500.0 }
        val LEVELS = listOf(
            PressureLevelPoint(925, 12.7, 2.0, 10.0, 280.0, 762.0),
            PressureLevelPoint(900, 11.1, 1.0, 10.0, 280.0, 988.0),
            PressureLevelPoint(850, 7.8, -2.0, 10.0, 290.0, 1457.0),
            PressureLevelPoint(800, 4.4, -6.0, 10.0, 300.0, 1949.0),
            PressureLevelPoint(700, -2.1, -12.0, 10.0, 310.0, 3012.0),
            PressureLevelPoint(600, -8.0, -18.0, 10.0, 310.0, 4206.0),
            PressureLevelPoint(500, -14.9, -25.0, 10.0, 310.0, 5574.0),
        )
    }
}
