package com.cloudbasepredictor.ui.screens.forecast

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The source line under the model button of a phone on its side, alone and beside the map. */
class ForecastModelBlockCaptionTest {
    @Test
    fun theSourceKeepsItsPlainSizeWhereALargeFontWouldBreakIt() {
        // The column beside the chart leaves 156 dp, the largest font makes the source 168 dp wide.
        val widths = widths(fontScale = 2f)

        val arrangement = widths.modelBlockArrangement(room = 156f)

        assertFalse(arrangement.captionScales)
        assertTrue(arrangement.showsBy)
        assertEquals(widths.modelButton.getValue(ForecastModelLabel.SHORT), widths.blockWidth(arrangement, 156f))
    }

    @Test
    fun theSourceGrowsWithTheFontWhereItStaysWhole() {
        assertTrue(widths(fontScale = 1f).modelBlockArrangement(room = 156f).captionScales)
        assertTrue(widths(fontScale = 1.3f).modelBlockArrangement(room = 156f).captionScales)
        assertTrue(widths(fontScale = 2f).modelBlockArrangement(room = 170f).captionScales)
    }

    @Test
    fun anOutdatedAgeIsNotBrokenEither() {
        assertFalse(widths(fontScale = 1.3f).copy(age = 160f).modelBlockArrangement(room = 156f).captionScales)
    }

    private fun widths(fontScale: Float) = ForecastHeaderWidths(
        available = 208f,
        placeButtons = 1,
        nameMin = 100f,
        viewSegments = ForecastViewLabels.entries.associateWith { 48f },
        modelButton = mapOf(
            ForecastModelLabel.FULL to 70f + 40f * fontScale,
            ForecastModelLabel.SHORT to 46f + 40f * fontScale,
            ForecastModelLabel.STACKED to 46f + 40f * fontScale,
        ),
        caption = 84f * fontScale,
        captionWithBy = 100f * fontScale,
        age = 0f,
        fixedCaption = 84f,
        fixedCaptionWithBy = 100f,
    )
}
