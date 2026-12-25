package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.panes.NAVIGATION_RAIL_WIDTH_DP
import com.cloudbasepredictor.ui.panes.PANE_BORDER_DP
import com.cloudbasepredictor.ui.panes.isPhone
import com.cloudbasepredictor.ui.panes.windowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CloudRowsLayoutTest {
    @Test
    fun aPhoneSpreadsTheRowsApart() {
        val rows = cloudRows(paneWidth = 360f, chartHeight = 398f, minimumRowsHeight = 272f, isPhoneWindow = true)
        assertEquals(CloudRowsLayout(gap = 24.5.dp, rowScale = 1f, textScale = 1f), rows)
    }

    /** A wide phone on its side with the map closed: as wide as a tablet pane, and still a phone. */
    @Test
    fun aWidePhoneOnItsSideSpreadsTheRowsApartToo() {
        val rows = cloudRows(paneWidth = 664f, chartHeight = 380f, minimumRowsHeight = 278f, isPhoneWindow = true)
        assertEquals(CloudRowsLayout(gap = 18.5.dp, rowScale = 1f, textScale = 1f), rows)
    }

    /** The widest phone on its side, the map closed: the rows keep their size and spread apart. */
    @Test
    fun aPhoneOnItsSideKeepsItsRowsWithTheMapClosed() {
        val layout = windowLayout(960f, 411f)
        assertTrue(layout.isPhone)
        val rows = cloudRows(
            paneWidth = 960f - NAVIGATION_RAIL_WIDTH_DP - SIDE_CONTROLS_DP,
            chartHeight = 411f,
            minimumRowsHeight = 278f,
            isPhoneWindow = layout.isPhone,
        )
        assertEquals(CloudRowsLayout(gap = 26.25.dp, rowScale = 1f, textScale = 1f), rows)
    }

    /** A foldable with the forecast beside the map: the pane is narrow, yet no phone; no empty bands. */
    @Test
    fun aFoldablePaneBesideTheMapGrowsItsRowsButKeepsItsText() {
        val layout = windowLayout(841f, 701f)
        assertFalse(layout.isPhone)
        val arrangement = assertNotNull(layout.arrangement)
        val room = 841f - NAVIGATION_RAIL_WIDTH_DP - PANE_BORDER_DP
        val paneWidth = arrangement.forecastSize(arrangement.defaultShare, room)
        val rows = cloudRows(paneWidth = paneWidth, chartHeight = 560f, minimumRowsHeight = 278f)
        assertEquals(0.dp, rows.gap)
        assertEquals(1f, rows.textScale)
        assertEquals(TIME_AXIS_HEIGHT, rows.timeAxisHeight)
        assertEquals((560f - TIME_AXIS_HEIGHT.value) / 278f, rows.rowScale, 0.001f)
    }

    @Test
    fun aTabletPaneGrowsEveryRowAndItsTextUpToALimit() {
        val rows = cloudRows(paneWidth = 720f, chartHeight = 662f, minimumRowsHeight = 278f)
        assertEquals(0.dp, rows.gap)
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
        for ((width, isPhone) in listOf(360f to true, 720f to false)) {
            val rows = cloudRows(width, chartHeight = 228f, minimumRowsHeight = 278f, isPhoneWindow = isPhone)
            assertEquals(CloudRowsLayout(gap = 0.dp, rowScale = 1f, textScale = 1f), rows)
        }
    }

    private fun cloudRows(
        paneWidth: Float,
        chartHeight: Float,
        minimumRowsHeight: Float,
        isPhoneWindow: Boolean = false,
    ) = cloudRowsLayout(
        paneWidth = paneWidth.dp,
        chartHeight = chartHeight.dp,
        minimumRowsHeight = minimumRowsHeight.dp,
        isPhoneWindow = isPhoneWindow,
    )

    private companion object {
        /** The forecast's controls beside the chart on a phone on its side. */
        const val SIDE_CONTROLS_DP = 216f
    }
}
