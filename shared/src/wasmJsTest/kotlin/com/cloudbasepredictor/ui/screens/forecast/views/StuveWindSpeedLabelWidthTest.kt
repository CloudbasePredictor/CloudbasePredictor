package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Needs real text widths, so it runs in the browser only. */
class StuveWindSpeedLabelWidthTest {
    @Test
    fun speedsWithDecimalsFitTheirColumnUpToALargeFontScale() {
        for (density in DENSITIES) {
            for (fontScale in FONT_SCALES) {
                val maxWidth = SPEED_COLUMN_WIDTH_DP * density
                val widths = measure(listOf("26.4", "5.0"), density, fontScale, maxWidth)

                assertTrue(widths.max() <= maxWidth, "density $density, font scale $fontScale: $widths > $maxWidth")
            }
        }
    }

    @Test
    fun speedsThatFitKeepTheirSize() {
        val natural = measure(listOf("26"), density = 1f, fontScale = 1f, maxWidth = Float.MAX_VALUE)

        assertEquals(natural, measure(listOf("26"), density = 1f, fontScale = 1f, maxWidth = SPEED_COLUMN_WIDTH_DP))
    }

    // Wider letters than the web font has at the chart's 8 sp, like the monospace font on Android.
    private fun measure(texts: List<String>, density: Float, fontScale: Float, maxWidth: Float): List<Int> {
        val measurer = TextMeasurer(createFontFamilyResolver(), Density(density, fontScale), LayoutDirection.Ltr)
        return measureWithinWidth(measurer, texts, TextStyle(fontSize = 10.sp), maxWidth).map { it.size.width }
    }

    private companion object {
        val DENSITIES = listOf(1f, 2f, 2.625f)
        val FONT_SCALES = listOf(1f, 1.3f, 1.5f)

        /** The 58 dp wind column without the barb. */
        val SPEED_COLUMN_WIDTH_DP = 58f - WIND_SPEED_LABEL_X.value
    }
}
