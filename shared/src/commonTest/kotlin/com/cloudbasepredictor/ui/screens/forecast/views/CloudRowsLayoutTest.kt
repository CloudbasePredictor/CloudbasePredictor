package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.panes.NAVIGATION_RAIL_WIDTH_DP
import com.cloudbasepredictor.ui.panes.PANE_BORDER_DP
import com.cloudbasepredictor.ui.panes.windowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CloudRowsLayoutTest {
    /** An upright phone: its rows fill the chart with no empty bands, and the narrow pane keeps its text. */
    @Test
    fun aPhoneFillsTheChartWithItsRows() {
        val rows = cloudRows(paneWidth = 360f, chartHeight = 398f, minimumRowsHeight = 272f)
        assertFills(rows, chartHeight = 398f, minimumRowsHeight = 272f)
        assertEquals(1f, rows.textScale)
        assertEquals(TIME_AXIS_HEIGHT, rows.timeAxisHeight)
    }

    /** A wide phone on its side with the map closed: as wide as a tablet pane, so its text grows too. */
    @Test
    fun aWidePhoneOnItsSideFillsTheChartAndGrowsItsText() {
        val rows = cloudRows(paneWidth = 664f, chartHeight = 380f, minimumRowsHeight = 278f)
        assertFills(rows, chartHeight = 380f, minimumRowsHeight = 278f)
        assertEquals(380f / (278f + TIME_AXIS_HEIGHT.value), rows.textScale, 0.001f)
    }

    /** The widest phone on its side, the map closed: the rows fill the chart beside the side controls. */
    @Test
    fun aPhoneOnItsSideFillsTheChartWithTheMapClosed() {
        val rows = cloudRows(
            paneWidth = 960f - NAVIGATION_RAIL_WIDTH_DP - SIDE_CONTROLS_DP,
            chartHeight = 411f,
            minimumRowsHeight = 278f,
        )
        assertFills(rows, chartHeight = 411f, minimumRowsHeight = 278f)
    }

    /** A foldable with the forecast beside the map: the pane is narrow; no empty bands, the text at its size. */
    @Test
    fun aFoldablePaneBesideTheMapGrowsItsRowsButKeepsItsText() {
        val layout = windowLayout(841f, 701f)
        val arrangement = assertNotNull(layout.arrangement)
        val room = 841f - NAVIGATION_RAIL_WIDTH_DP - PANE_BORDER_DP
        val paneWidth = arrangement.forecastSize(arrangement.defaultShare, room)
        val rows = cloudRows(paneWidth = paneWidth, chartHeight = 560f, minimumRowsHeight = 278f)
        assertFills(rows, chartHeight = 560f, minimumRowsHeight = 278f)
        assertEquals(1f, rows.textScale)
        assertEquals(TIME_AXIS_HEIGHT, rows.timeAxisHeight)
    }

    @Test
    fun aTabletPaneGrowsEveryRowAndItsTextUpToALimit() {
        val rows = cloudRows(paneWidth = 720f, chartHeight = 662f, minimumRowsHeight = 278f)
        assertEquals(CLOUD_MAX_TEXT_SCALE, rows.textScale)
        assertEquals(TIME_AXIS_HEIGHT.value * CLOUD_MAX_TEXT_SCALE, rows.timeAxisHeight.value, 0.001f)
        assertEquals((662f - rows.timeAxisHeight.value) / 278f, rows.rowScale, 0.001f)
    }

    @Test
    fun aSlightlyTallerPaneGrowsItsRowsTextAndAxisAlike() {
        val rows = cloudRows(paneWidth = 720f, chartHeight = 328f, minimumRowsHeight = 278f)
        val scale = 328f / (278f + TIME_AXIS_HEIGHT.value)
        assertEquals(scale, rows.textScale, 0.001f)
        assertEquals(scale, rows.rowScale, 0.001f)
        assertEquals(TIME_AXIS_HEIGHT.value * scale, rows.timeAxisHeight.value, 0.001f)
    }

    @Test
    fun aLowPaneKeepsTheRowsAndScrolls() {
        for (width in listOf(360f, 720f)) {
            val rows = cloudRows(width, chartHeight = 228f, minimumRowsHeight = 278f)
            assertEquals(CloudRowsLayout(rowScale = 1f, textScale = 1f), rows)
        }
    }

    private fun cloudRows(paneWidth: Float, chartHeight: Float, minimumRowsHeight: Float) = cloudRowsLayout(
        paneWidth = paneWidth.dp,
        chartHeight = chartHeight.dp,
        minimumRowsHeight = minimumRowsHeight.dp,
    )

    /** The grown rows and the time axis take the whole chart, with nothing left between them. */
    private fun assertFills(rows: CloudRowsLayout, chartHeight: Float, minimumRowsHeight: Float) {
        assertTrue(rows.rowScale > 1f, "the rows do not grow: $rows")
        assertEquals(chartHeight, minimumRowsHeight * rows.rowScale + rows.timeAxisHeight.value, 0.001f, "$rows")
    }

    private companion object {
        /** The forecast's controls beside the chart on a phone on its side. */
        const val SIDE_CONTROLS_DP = 216f
    }
}
