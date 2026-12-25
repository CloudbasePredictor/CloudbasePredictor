package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class CloudRowsLayoutTest {
    @Test
    fun aPhoneSpreadsTheRowsApart() {
        val rows = cloudRows(paneWidth = 360f, chartHeight = 398f, minimumRowsHeight = 272f)
        assertEquals(CloudRowsLayout(gap = 24.5.dp, rowScale = 1f, textScale = 1f), rows)
    }

    /** A wide phone on its side with the map closed: as wide as a tablet pane, and still a phone. */
    @Test
    fun aWidePhoneOnItsSideSpreadsTheRowsApartToo() {
        val rows = cloudRows(paneWidth = 664f, chartHeight = 380f, minimumRowsHeight = 278f, isShortWindow = true)
        assertEquals(CloudRowsLayout(gap = 18.5.dp, rowScale = 1f, textScale = 1f), rows)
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
        for (width in listOf(360f, 720f)) {
            val rows = cloudRows(paneWidth = width, chartHeight = 228f, minimumRowsHeight = 278f)
            assertEquals(CloudRowsLayout(gap = 0.dp, rowScale = 1f, textScale = 1f), rows)
        }
    }

    private fun cloudRows(
        paneWidth: Float,
        chartHeight: Float,
        minimumRowsHeight: Float,
        isShortWindow: Boolean = false,
    ) = cloudRowsLayout(
        paneWidth = paneWidth.dp,
        chartHeight = chartHeight.dp,
        minimumRowsHeight = minimumRowsHeight.dp,
        isShortWindow = isShortWindow,
    )
}
