package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WindBottomAxisLayoutTest {
    @Test
    fun theDefaultFontKeepsTheOldRoom() {
        val layout = layout(fontScale = 1f)

        assertEquals(48f, layout.height)
        assertEquals(16f, layout.timeAxisHeight)
    }

    /** At font scale 2.0 the hour labels were drawn over the speed labels of the legend. */
    @Test
    fun hourLabelsStayBelowTheLegendLabels() {
        for (fontScale in listOf(1f, 1.3f, 1.5f, 2f)) {
            with(Density(density = 1f, fontScale = fontScale)) {
                val layout = windBottomAxisLayout(legendFirstBaseline())
                // Distances from the top of the room, in dp.
                val legendBaseline = WIND_LEGEND_TOP_GAP.toPx() + WIND_LEGEND_SWATCH_HEIGHT.toPx() +
                    WIND_LEGEND_LABEL_GAP.toPx() + legendFirstBaseline()
                val timeBaseline = layout.height - WIND_TIME_LABEL_BOTTOM.toPx()
                val hourDigitsTop = timeBaseline - WIND_TIME_LABEL_FONT_SIZE.toPx() * CAP_HEIGHT_FRACTION
                val case = "font scale $fontScale: legend baseline $legendBaseline, hour digits from $hourDigitsTop"

                assertTrue(hourDigitsTop - legendBaseline >= 4f, "Hour labels touch the legend at $case")
                assertTrue(legendBaseline <= layout.legendHeight, "Legend labels reach into the time axis at $case")
                assertTrue(hourDigitsTop >= layout.legendHeight, "Hour labels reach into the legend at $case")
            }
        }
    }

    @Test
    fun theRoomGrowsWithTheFont() {
        val heights = listOf(1f, 1.5f, 2f).map { layout(it).height }

        assertTrue(heights.zipWithNext().all { (smaller, larger) -> larger > smaller }, "Heights $heights")
    }

    private fun layout(fontScale: Float) = with(Density(density = 1f, fontScale = fontScale)) {
        windBottomAxisLayout(legendFirstBaseline())
    }

    /** The first baseline of an 11 sp monospace line: a little more than its font size. */
    private fun Density.legendFirstBaseline() = CHART_TEXT_MIN_SIZE.toPx() * 1.1f
}
