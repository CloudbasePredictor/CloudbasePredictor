package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        val imperial = UnitPreset.IMPERIAL.resolveDisplayUnits()
        val thermic = ForecastPreviewData.stateForMode(ForecastMode.THERMIC).copy(displayUnits = imperial)
        val wind = ForecastPreviewData.stateForMode(ForecastMode.WIND).copy(displayUnits = imperial)

        assertTrue(imperial.verticalSpeed.label in forecastHelpSummary(thermic, strings))
        assertFalse("m/s" in forecastHelpSummary(thermic, strings))
        assertTrue(imperial.windSpeed.label in forecastHelpSummary(wind, strings))
        assertFalse("km/h" in forecastHelpSummary(wind, strings))
    }
}
