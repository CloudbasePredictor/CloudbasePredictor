package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class CloudRowsLayoutTest {
    @Test
    fun aPhoneSpreadsTheRowsApart() {
        val rows = cloudRowsLayout(paneWidth = 360.dp, viewportHeight = 370.dp, minimumRowsHeight = 272.dp)
        assertEquals(CloudRowsLayout(gap = 24.5.dp, rowScale = 1f, textScale = 1f), rows)
    }

    @Test
    fun aTabletPaneGrowsEveryRowAndItsTextUpToALimit() {
        val rows = cloudRowsLayout(paneWidth = 720.dp, viewportHeight = 634.dp, minimumRowsHeight = 278.dp)
        assertEquals(0.dp, rows.gap)
        assertEquals(634f / 278f, rows.rowScale, 0.001f)
        assertEquals(CLOUD_MAX_TEXT_SCALE, rows.textScale)
    }

    @Test
    fun aSlightlyTallerPaneGrowsItsTextAsMuchAsItsRows() {
        val rows = cloudRowsLayout(paneWidth = 720.dp, viewportHeight = 300.dp, minimumRowsHeight = 278.dp)
        assertEquals(300f / 278f, rows.textScale, 0.001f)
    }

    @Test
    fun aLowPaneKeepsTheRowsAndScrolls() {
        for (width in listOf(360.dp, 720.dp)) {
            val rows = cloudRowsLayout(paneWidth = width, viewportHeight = 200.dp, minimumRowsHeight = 278.dp)
            assertEquals(CloudRowsLayout(gap = 0.dp, rowScale = 1f, textScale = 1f), rows)
        }
    }
}
