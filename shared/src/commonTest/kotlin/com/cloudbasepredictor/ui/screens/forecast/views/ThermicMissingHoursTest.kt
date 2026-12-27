package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ThermicForecastChartUiModel
import com.cloudbasepredictor.ui.screens.forecast.buildPlaceholderThermicForecastChart
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** Hours without data between hours with thermals. */
class ThermicMissingHoursTest {
    private val strings = ForecastPreviewData.chartStrings
    private val whole = buildPlaceholderThermicForecastChart(dayIndex = 0, timeSlots = (6..22).map { it * 60 })

    /** Too narrow for a column of each hour. */
    private val narrowPx = whole.timeSlots.size * 20f

    @Test
    fun theTopLineStopsBeforeAnHourWithoutDataAndStartsAgainAfterIt() {
        val topsKm = listOf(1f, 2f, null, 3f, null, 2f, 1f)
        val missing = topsKm.map { if (it == null) listOf(MISSING_SLOT) else emptyList() }

        // The hour between two gaps stands alone.
        assertEquals(listOf(listOf(0, 1), listOf(3), listOf(5, 6)), thermalTopRuns(topsKm, missing))
    }

    @Test
    fun aColumnWithAnHourWithoutDataIsNotJoined() {
        val missing = listOf(emptyList(), emptyList(), listOf(MISSING_SLOT), emptyList(), emptyList())

        assertEquals(
            listOf(listOf(0, 1), listOf(2), listOf(3, 4)),
            thermalTopRuns(listOf(1f, 2f, 3f, 2f, 1f), missing),
        )
    }

    @Test
    fun aWholeDayHasOneLine() {
        assertEquals(listOf(listOf(0, 1, 2)), thermalTopRuns(listOf(1f, 2f, 1f), List(3) { emptyList() }))
        // Tops outside the visible heights are not drawn.
        assertEquals(listOf(listOf(0), listOf(2)), thermalTopRuns(listOf(1f, null, 1f), List(3) { emptyList() }))
    }

    @Test
    fun theTapPanelOfAColumnOfTwoHoursNamesTheHourWithoutData() {
        val (first, second) = whole.timeSlots
        val secondMissing = whole.without(second)

        // Narrow columns of two hours.
        assertEquals(listOf(second), thermicMissingSlots(secondMissing, narrowPx).first())
        val line = "07:00  ${strings.limitMissingData}"
        assertEquals(listOf(line), tapFirstColumn(secondMissing).filter { strings.limitMissingData in it })
        assertEquals(
            listOf(strings.limitMissingData),
            tapFirstColumn(whole.without(first, second)).filter { strings.limitMissingData in it },
        )
        assertEquals(emptyList(), tapFirstColumn(whole).filter { strings.limitMissingData in it })
    }

    private fun ThermicForecastChartUiModel.without(vararg slots: Int) = copy(
        cells = cells.filterNot { it.startMinuteOfDayLocal in slots },
        slotDiagnostics = slotDiagnostics.filterNot { it.startMinuteOfDayLocal in slots },
        missingTimeSlots = slots.toList(),
    )

    private fun tapFirstColumn(chart: ThermicForecastChartUiModel): List<String> = assertNotNull(
        buildThermicCursorInfo(
            position = Offset(1f, 1f),
            chartSize = IntSize(narrowPx.toInt(), 400),
            chart = chart,
            strings = strings,
            visibleTopAltitudeKm = 4f,
            elevationKm = 0f,
            displayUnits = UnitPreset.METRIC_KMH.resolveDisplayUnits(),
            axisWidthPx = 0f,
            bottomAxisHeightPx = 0f,
        ),
    ).details

    private companion object {
        const val MISSING_SLOT = 900
    }
}
