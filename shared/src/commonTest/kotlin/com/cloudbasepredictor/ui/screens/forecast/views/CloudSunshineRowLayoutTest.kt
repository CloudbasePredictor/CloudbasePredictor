package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CloudSunshineRowLayoutTest {
    @Test
    fun valuesStayAboveTheLargestDotAndInsideTheRow() {
        for (screenWidth in listOf(320, 360, 412, 600, 840, 1180)) {
            for (fontScale in listOf(1f, 1.3f)) {
                val layout = rowLayout(screenWidth, fontScale)
                val case = "$screenWidth dp, font $fontScale: $layout"

                assertTrue(layout.valueBaselineY >= VALUE_FONT_SIZE * fontScale, "Value is cut at $case")
                assertTrue(
                    layout.dotCenterY - layout.maxDotRadius >= layout.valueBaselineY + 1f,
                    "Dot touches the value at $case",
                )
                assertTrue(layout.dotCenterY + layout.maxDotRadius <= layout.height, "Dot is cut at $case")
            }
        }
    }

    @Test
    fun aGrownRowKeepsTheValueAboveTheDotAndBothInside() {
        for (rowScale in listOf(1.2f, 1.6f, 2.5f)) {
            val layout = with(Density(density = 1f)) {
                cloudSunshineRowLayout(
                    columnWidth = (720 - AXIS_WIDTH).dp.toPx() / HOURS,
                    valueFontScale = rowScale.coerceAtMost(1.3f),
                    rowScale = rowScale,
                )
            }
            val case = "rows x$rowScale: $layout"
            assertTrue(
                layout.dotCenterY - layout.maxDotRadius >= layout.valueBaselineY + 1f,
                "Dot touches the value at $case",
            )
            assertTrue(layout.dotCenterY + layout.maxDotRadius <= layout.height, "Dot is cut at $case")
            assertTrue(layout.maxDotRadius > rowLayout(720, 1f).maxDotRadius, "Dot does not grow at $case")
        }
    }

    /** Two full-sun hours side by side keep a gap between their dots, also where the rows fill a tall phone. */
    @Test
    fun neighbouringFullSunDotsNeverTouch() {
        for (screenWidth in listOf(320, 360, 412, 720)) {
            for (rowScale in listOf(1f, 1.6f, 2.5f, 4f)) {
                val columnWidth = (screenWidth - AXIS_WIDTH).dp.value / HOURS
                val layout = with(Density(density = 1f)) {
                    cloudSunshineRowLayout(columnWidth = columnWidth, rowScale = rowScale)
                }
                // The dot of a whole hour of sun has the largest radius; its neighbour's centre is a column away.
                val between = columnWidth - 2f * layout.maxDotRadius
                assertTrue(between >= 2f - 0.001f, "$screenWidth dp, rows x$rowScale: only $between dp between dots")
                assertTrue(layout.maxDotRadius > 0f, "$screenWidth dp, rows x$rowScale: no dot")
            }
        }
    }

    @Test
    fun phoneRowKeepsItsHeight() {
        assertEquals(32f, rowLayout(screenWidth = 360, fontScale = 1f).height)
        // A larger font takes the little more room its 11 sp values need.
        val grown = rowLayout(screenWidth = 360, fontScale = 1.3f).height
        assertTrue(grown in 32f..33f, "Row is $grown dp at font scale 1.3")
    }

    private fun rowLayout(screenWidth: Int, fontScale: Float) = with(Density(density = 1f, fontScale = fontScale)) {
        cloudSunshineRowLayout(columnWidth = (screenWidth - AXIS_WIDTH).dp.toPx() / HOURS)
    }

    private companion object {
        const val AXIS_WIDTH = 60
        const val HOURS = 17
        const val VALUE_FONT_SIZE = 11f
    }
}
