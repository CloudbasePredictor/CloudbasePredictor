package com.cloudbasepredictor.data.datasource

import com.cloudbasepredictor.data.places.DayKind
import com.cloudbasepredictor.data.places.NoFlyingReason
import com.cloudbasepredictor.data.places.summarizeForecast
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.OpenMeteoElevationResponse
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.toHourlyForecastData
import com.cloudbasepredictor.ui.screens.forecast.buildCloudChartFromData
import com.cloudbasepredictor.ui.screens.forecast.buildThermicChartFromData
import com.cloudbasepredictor.ui.screens.forecast.buildWindChartFromData
import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The recorded showcase days of the simulated data source show what each was chosen for
 * (`assets/simulated/README.md`), so that screenshots and store images keep showing it.
 */
class ShowcaseDataTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val brauneck = readBrauneck()

    @Test
    fun brauneckHasFiveConsecutiveDaysWithWindToTheTopOfTheChart() {
        assertEquals(DAYS, brauneck.dailyForecasts.size)
        repeat(DAYS) { day ->
            val wind = buildWindChartFromData(brauneck, day, maxAltitudeKm = CHART_TOP_KM)
            assertTrue("day $day", wind.cells.maxOf { it.altitudeKm } > WIND_TOP_KM)
        }
    }

    @Test
    fun eachDayShowsWhatItWasChosenFor() {
        val thermals = buildThermicChartFromData(brauneck, THERMALS)
        assertTrue(thermals.cells.maxOf { it.endAltitudeKm } > THERMALS_TOP_KM)
        assertTrue(thermals.slotDiagnostics.any { it.cloudBaseKm != null })

        val thunder = buildCloudChartFromData(brauneck, THUNDER)
        assertTrue(thunder.precipitation.sumOf { it.amountMm.toDouble() } > THUNDER_RAIN_MM)
        assertTrue(brauneck.pointsOn(THUNDER).maxOf { it.capeJKg ?: 0.0 } > THUNDER_CAPE_J_KG)

        val foehn = brauneck.pointsOn(FOEHN)
        assertTrue(foehn.maxOf { it.windGusts10mKmh ?: 0.0 } > FOEHN_GUST_KMH)

        val blue = brauneck.pointsOn(NEARLY_BLUE).filter { it.hour in 10..17 }
        assertTrue(blue.all { (it.cloudCoverLowPercent ?: 0.0) < BLUE_LOW_CLOUD_PERCENT })
        assertTrue(blue.all { (it.precipitationMm ?: 0.0) == 0.0 })
        // Nearly blue: the chart draws no cloud base, and the outline of a possible cumulus in two hours at most.
        val blueSlots = buildThermicChartFromData(brauneck, NEARLY_BLUE).slotDiagnostics
            .filter { it.startMinuteOfDayLocal / MINUTES_PER_HOUR in 10..17 }
        assertTrue(blueSlots.isNotEmpty())
        assertTrue(blueSlots.all { it.cloudBaseKm == null })
        assertTrue(blueSlots.count { it.cumulusPossibleKm != null } <= BLUE_CUMULUS_OUTLINES)
    }

    @Test
    fun theListOfPlacesShowsAVariedWeek() {
        val places = json.decodeFromString<RecordedPlaces>(File(ASSETS, "showcase_places.json").readText()).places
        val days = places.flatMap { summarizeForecast(it.toHourlyForecastData()).days } +
            summarizeForecast(brauneck).days

        assertTrue(places.all { it.forecast.daily?.time?.size == DAYS })
        val shown = days.map { it.kind to it.reason }.toSet()
        listOf(
            DayKind.FULL to null,
            DayKind.SHORT to null,
            DayKind.NONE to NoFlyingReason.RAIN,
            DayKind.NONE to NoFlyingReason.WIND,
            DayKind.NONE to NoFlyingReason.LOW,
            DayKind.NONE to NoFlyingReason.WEAK,
        ).forEach { assertTrue("$it in $shown", it in shown) }
    }

    private fun HourlyForecastData.pointsOn(day: Int) = hourlyPoints.filter { it.date == dailyForecasts[day].date }

    private fun readBrauneck(): HourlyForecastData {
        val forecast = json.decodeFromString<OpenMeteoHourlyForecastResponse>(
            File(ASSETS, "brauneck_showcase.json").readText(),
        )
        val terrain = json.decodeFromString<OpenMeteoElevationResponse>(
            File(ASSETS, "brauneck_terrain_heights.json").readText(),
        )
        return forecast.toHourlyForecastData().copy(terrainHeightsM = terrain.elevation.filterNotNull())
    }

    private companion object {
        val ASSETS = File("src/main/assets/simulated")
        const val DAYS = 5
        const val THERMALS = 0
        const val THUNDER = 1
        const val FOEHN = 2
        const val NEARLY_BLUE = 3
        const val CHART_TOP_KM = 13f
        const val WIND_TOP_KM = 10f
        const val THERMALS_TOP_KM = 3.2f
        const val THUNDER_RAIN_MM = 5.0
        const val THUNDER_CAPE_J_KG = 1_000.0
        const val FOEHN_GUST_KMH = 60.0
        const val BLUE_LOW_CLOUD_PERCENT = 20.0
        const val BLUE_CUMULUS_OUTLINES = 2
        const val MINUTES_PER_HOUR = 60
    }
}
