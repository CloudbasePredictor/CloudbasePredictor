package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the charts leave out or move apart where the labels of a large font would touch. */
class LargeFontChartSpacingTest {
    @Test
    fun windLegendNamesEverySecondSpeedWhereTheNumbersWouldTouch() {
        // Two digits at font scale 2.0 are 26.4 dp wide; a 320 dp phone leaves 28.9 dp to a color, a 360 dp one 33.3.
        assertEquals(2, windLegendLabelStep(itemWidth = 28.9f, widestLabel = 26.4f, digitWidth = 13.2f))
        assertEquals(1, windLegendLabelStep(itemWidth = 33.3f, widestLabel = 26.4f, digitWidth = 13.2f))
        // A tiny plot, and the default font with whole numbers and with the longer ones of m/s.
        assertEquals(4, windLegendLabelStep(itemWidth = 13f, widestLabel = 26.4f, digitWidth = 13.2f))
        assertEquals(1, windLegendLabelStep(itemWidth = 20.8f, widestLabel = 13.2f, digitWidth = 6.6f))
        assertEquals(1, windLegendLabelStep(itemWidth = 28.9f, widestLabel = 26.4f, digitWidth = 6.6f))
    }

    @Test
    fun labelsWithRoomKeepTheirPlaces() {
        val labels = listOf(80f to 20, 50f to 20, 20f to 20)

        assertEquals(labels, labelsWithRoom(labels, gap = 4f) { it })
    }

    @Test
    fun aLabelThatWouldTouchIsLeftOut() {
        val labels = listOf(80f to 20, 59f to 20, 40f to 20)

        assertEquals(listOf(80f to 20, 40f to 20), labelsWithRoom(labels, gap = 4f) { it })
    }

    @Test
    fun theLastTwoLabelsMoveApartInsteadOfLeavingOneAlone() {
        // One px between them where four are wanted: each moves by one and a half.
        val spaced = labelsWithRoom(listOf(50f to 20, 29f to 20), gap = 4f) { it }

        assertEquals(listOf(51.5f to 20, 27.5f to 20), spaced)
    }

    @Test
    fun labelsOverEachOtherLeaveOne() {
        assertEquals(listOf(50f to 20), labelsWithRoom(listOf(50f to 20, 35f to 20), gap = 4f) { it })
        assertEquals(emptyList(), labelsWithRoom(emptyList<Pair<Float, Int>>(), gap = 4f) { it })
    }

    @Test
    fun everyBarbShownHasRoomForItsNumber() {
        val digitsHeight = 15.4f
        val levels = (100 downTo 0 step 4).map { it.toFloat() }
        // A west wind lies flat and is lower than its number, a calm is a small circle.
        for ((directionDeg, speedKmh) in listOf(270f to 28f, 0f to 28f, 0f to 0f)) {
            val barbs = levels.map { y -> y to buildWindBarbGeometry(16f, y, speedKmh, directionDeg, barbSize = 20f) }

            val shown = itemsWithoutOverlap(barbs, gap = 2f) { (y, barb) -> barbWithNumberSpan(barb, y, digitsHeight) }

            assertEquals(levels.first(), shown.first().first, "the wind near the ground")
            assertTrue(shown.size > 1, "${shown.size} barbs from $directionDeg")
            shown.zipWithNext().forEach { (lower, upper) ->
                assertTrue(lower.first - upper.first >= digitsHeight + 2f, "the numbers at $lower and $upper touch")
                assertTrue(upper.second.verticalSpan.endInclusive < lower.second.verticalSpan.start)
            }
        }
    }

    @Test
    fun radiationBarsStayBelowTheirValues() {
        val rowHeight = 48f
        for (fontScale in listOf(1f, 1.3f, 1.5f, 2f)) {
            with(Density(density = 1f, fontScale = fontScale)) {
                val gapUnderTheBars = 2f
                val barTop = rowHeight - gapUnderTheBars - cloudRadiationBarMaxHeight(rowHeight)
                // The digits stand on their baseline, 0.93 of the font size below the top of the text at 2 dp.
                val digitsBottom = 2f + CHART_TEXT_MIN_SIZE.toPx() * 0.93f

                assertTrue(barTop >= digitsBottom, "font scale $fontScale: bar from $barTop, digits to $digitsBottom")
            }
        }
    }

    @Test
    fun radiationBarsKeepTheirHeightAtTheDefaultFontAndInAHighRow() {
        with(Density(density = 1f, fontScale = 1f)) {
            assertEquals(48f * 0.7f, cloudRadiationBarMaxHeight(48f))
        }
        with(Density(density = 1f, fontScale = 2f)) {
            assertEquals(120f * 0.7f, cloudRadiationBarMaxHeight(120f))
        }
    }
}
