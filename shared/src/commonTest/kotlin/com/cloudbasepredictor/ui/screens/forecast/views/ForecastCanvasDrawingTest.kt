package com.cloudbasepredictor.ui.screens.forecast.views

import kotlin.test.Test
import kotlin.test.assertEquals

class ForecastCanvasDrawingTest {
    @Test
    fun fixedDecimalFormattingIsLocaleIndependentAndPreservesRequestedPrecision() {
        assertEquals("0.0", formatFixedDecimal(0f, fractionDigits = 1))
        assertEquals("12.3", formatFixedDecimal(12.34f, fractionDigits = 1))
        assertEquals("12.4", formatFixedDecimal(12.36f, fractionDigits = 1))
        assertEquals("-2.5", formatFixedDecimal(-2.5f, fractionDigits = 1))
        assertEquals("+2.5", formatFixedDecimal(2.5f, fractionDigits = 1, alwaysShowSign = true))
        assertEquals("-0.0", formatFixedDecimal(-0.0f, fractionDigits = 1, alwaysShowSign = true))
        assertEquals("007", formatFixedDecimal(7f, fractionDigits = 0, minimumIntegerDigits = 3))
    }

    @Test
    fun paddedIntegerFormattingSupportsHoursAndNegativeValues() {
        assertEquals("06", formatPaddedInt(6, minimumDigits = 2))
        assertEquals("18", formatPaddedInt(18, minimumDigits = 2))
        assertEquals("-06", formatPaddedInt(-6, minimumDigits = 2))
        assertEquals("-2147483648", formatPaddedInt(Int.MIN_VALUE, minimumDigits = 2))
    }

    @Test
    fun axisTicksWhoseLabelMeetsTheUnitLabelAreSkipped() {
        val unitLabel = 4f..18f
        val labelSpans = mapOf(
            6.0f to -3f..11f,
            5.8f to 12f..26f,
            5.5f to 19f..33f,
            5.0f to 40f..54f,
        )

        val visible = ticksClearOfSpan(
            ticks = labelSpans.keys.toList(),
            reservedSpan = unitLabel,
            gap = 2f,
        ) { labelSpans.getValue(it) }

        assertEquals(listOf(5.0f), visible)
    }

    @Test
    fun lowestLabelStays_andThoseThatWouldOverlapItGo() {
        // From the lowest up, on a canvas whose heights grow downwards.
        val spans = mapOf(1.5f to 87f..100f, 2f to 85f..98f, 3f to 74f..87f, 4f to 62f..75f, 5f to 50f..63f)

        assertEquals(listOf(1.5f, 3f, 5f), itemsWithoutOverlap(spans.keys.toList()) { spans.getValue(it) })
    }

    @Test
    fun altitudeTicksNearTheAxisBoundsAreLeftOut() {
        // Brauneck (1523 m) with the default 4.5 km view: 6.0 sits 23 m below the top.
        assertEquals(
            listOf(1.523f, 2f, 3f, 4f, 5f, 6.023f),
            buildAltitudeAxisTicks(minAltitudeKm = 1.523f, maxAltitudeKm = 6.023f, stepKm = 1f),
        )
    }
}
