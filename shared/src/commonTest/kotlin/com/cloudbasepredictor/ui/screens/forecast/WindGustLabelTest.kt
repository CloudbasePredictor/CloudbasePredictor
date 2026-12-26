package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import com.cloudbasepredictor.ui.screens.forecast.views.CHART_TEXT_MIN_SIZE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WindGustLabelTest {
    @Test
    fun theGustLabelStaysInTheAxisColumnAtLargeFontScales() {
        for (fontScale in listOf(1f, 1.3f, 2f)) {
            val density = Density(density = DEVICE_DENSITY, fontScale = fontScale)
            for ((label, em) in LONGEST_LABELS) {
                val size = windGustLabelSize(AXIS_LABEL_WIDTH_DP) { widthDp(label, em, it, density) }
                val message = "$label at font scale $fontScale"
                assertTrue(size.value <= CHART_TEXT_MIN_SIZE.value + EPSILON, message)
                assertTrue(widthDp(label, em, size, density) <= AXIS_LABEL_WIDTH_DP + EPSILON, message)
            }
        }
    }

    @Test
    fun aLabelThatFitsKeepsTheChartTextSizeAndAWiderOneShrinksToTheColumn() {
        val density = Density(density = DEVICE_DENSITY, fontScale = 1f)
        val fitting = windGustLabelSize(AXIS_LABEL_WIDTH_DP) { widthDp("gusts", MONOSPACE_EM, it, density) }
        assertEquals(CHART_TEXT_MIN_SIZE, fitting)
        val wide = "ลมกระโชก"
        val size = windGustLabelSize(AXIS_LABEL_WIDTH_DP) { widthDp(wide, WIDE_SCRIPT_EM, it, density) }
        assertTrue(size.value < CHART_TEXT_MIN_SIZE.value)
        assertEquals(AXIS_LABEL_WIDTH_DP, widthDp(wide, WIDE_SCRIPT_EM, size, density), EPSILON)
    }

    /** How a text measurer sizes [label]: the font size in sp goes to pixels with the font scale. */
    private fun widthDp(label: String, em: Float, size: TextUnit, density: Density): Float =
        label.length * em * with(density) { size.toPx() } / density.density

    private companion object {
        const val DEVICE_DENSITY = 3f
        const val EPSILON = 0.01f

        /** The axis column (60 dp) less the label start (8 dp) and the margin before the plot (4 dp). */
        const val AXIS_LABEL_WIDTH_DP = 48f

        /** Advance of a monospace glyph, as a share of the font size. */
        const val MONOSPACE_EM = 0.6f

        /** Georgian and Thai fall back to proportional fonts; assume a full em per glyph. */
        const val WIDE_SCRIPT_EM = 1f

        /** The longest translations of the label (Android and web), each with its glyph advance. */
        val LONGEST_LABELS = listOf(
            "ráfagas" to MONOSPACE_EM,
            "rafales" to MONOSPACE_EM,
            "rajadas" to MONOSPACE_EM,
            "порывы" to MONOSPACE_EM,
            "ბიძგები" to WIDE_SCRIPT_EM,
            "ลมกระโชก" to WIDE_SCRIPT_EM,
        )
    }
}
