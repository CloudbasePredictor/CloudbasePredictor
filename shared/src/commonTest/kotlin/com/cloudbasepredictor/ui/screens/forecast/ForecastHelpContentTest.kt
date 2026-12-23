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
}
