package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.toHourlyForecastData
import com.cloudbasepredictor.ui.screens.forecast.views.buildInteractiveParcelFromSurface
import com.cloudbasepredictor.ui.screens.forecast.views.buildMinimalProfileLevels
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** The parcel line of the Stüve chart on the recorded Brauneck day of the simulated forecast. */
class RecordedDayStuveParcelTest {

    private val recordedDay = Json { ignoreUnknownKeys = true }
        .decodeFromString<OpenMeteoHourlyForecastResponse>(
            File("src/main/assets/simulated/brauneck_icon_seamless_20260418.json").readText(),
        )
        .toHourlyForecastData()

    @Test
    fun crossingWithTheTemperature_at15_movesOnlySlightlyWithTheStart() = assertStableCrossing(15, 6355f)

    @Test
    fun crossingWithTheTemperature_at17_movesOnlySlightlyWithTheStart() = assertStableCrossing(17, 5835f)

    private fun assertStableCrossing(hour: Int, expectedMeters: Float) {
        val chart = buildStuveChartFromData(recordedDay, dayIndex = 0, hour = hour)
        val start = chart.parcelAscentPath.first().temperatureC
        val crossing = chart.crossingMeters(chart.parcelAscentPath)

        assertEquals(expectedMeters, crossing, 20f)
        for (change in listOf(-0.13f, 0.13f)) {
            val changed = chart.crossingMeters(chart.draggedParcel(start + change))
            assertTrue("$change °C moves the crossing from $crossing to $changed m", abs(changed - crossing) < 100f)
        }
    }

    private fun StuveForecastChartUiModel.draggedParcel(startC: Float) = buildInteractiveParcelFromSurface(
        parcelStartTempC = startC,
        chart = this,
        profileLevels = buildMinimalProfileLevels(this),
        parcelPressures = buildRenderableParcelPressures(surfacePressureHpa, pressureLevels),
    )

    /** Height where the parcel is no longer warmer than the air, going up from the surface. */
    private fun StuveForecastChartUiModel.crossingMeters(parcel: List<StuveProfilePoint>): Float {
        val crossingHpa = generateSequence(surfacePressureHpa) { it - 0.5f }
            .takeWhile { it > temperatureProfile.last().pressureHpa }
            .first { pressure ->
                interpolateProfileTemperature(parcel, pressure)!! <=
                    interpolateProfileTemperature(temperatureProfile, pressure)!!
            }
        return interpolateProfileHeightMeters(temperatureProfile, crossingHpa)!!
    }
}
