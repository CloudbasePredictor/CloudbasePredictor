package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ForecastHelpContentTest {
    private val strings = ForecastPreviewData.helpStrings

    @Test
    fun everyViewHasItsOwnTitleAndSummary() {
        val states = ForecastMode.entries.map(ForecastPreviewData::stateForMode)

        assertEquals(states.size, states.map { forecastHelpTitle(it.selectedForecastMode, strings) }.toSet().size)
        assertEquals(states.size, states.map { forecastHelpSummary(it, strings) }.toSet().size)
    }

    @Test
    fun summariesUseTheSelectedUnits() {
        UnitPreset.entries.forEach { preset ->
            val units = preset.resolveDisplayUnits()
            val thermic = ForecastPreviewData.stateForMode(ForecastMode.THERMIC).copy(displayUnits = units)
            val wind = ForecastPreviewData.stateForMode(ForecastMode.WIND).copy(displayUnits = units)

            assertTrue(units.verticalSpeed.label in forecastHelpSummary(thermic, strings), preset.name)
            assertTrue(units.windSpeed.label in forecastHelpSummary(wind, strings), preset.name)
        }
    }

    @Test
    fun typicalDeviationOfTheThermalTopUsesTheSelectedAltitudeUnit() {
        val metric = UnitPreset.METRIC_KMH.resolveDisplayUnits()
        val imperial = UnitPreset.IMPERIAL.resolveDisplayUnits()

        val inMeters = thermicTypicalDeviation(metric, strings)
        val inFeet = thermicTypicalDeviation(imperial, strings)

        listOf("off by 300–400 m.", "200–300 m too high", "150–200 m too low")
            .forEach { assertTrue(it in inMeters, it) }
        listOf("off by 1000–1300 ft.", "650–1000 ft too high", "500–650 ft too low")
            .forEach { assertTrue(it in inFeet, it) }
    }
}
