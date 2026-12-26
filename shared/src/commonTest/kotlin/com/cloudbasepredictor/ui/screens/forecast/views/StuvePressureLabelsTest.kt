package com.cloudbasepredictor.ui.screens.forecast.views

import kotlin.math.ln
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StuvePressureLabelsTest {
    private val labels = listOf(1000f, 950f, 900f, 850f, 800f, 750f, 700f, 650f, 600f, 550f, 500f)

    // Pressure on a log scale, as the chart draws it: the levels near the ground lie closest.
    private fun y(pressure: Float) = PLOT_HEIGHT * ln(pressure / 500f) / ln(2f)

    @Test
    fun everyLabelStaysWhereTheLinesAreFarEnoughApart() {
        assertEquals(labels, spacedPressureLabels(labels, minSpacing = 10f, y = ::y))
    }

    @Test
    fun closeLinesKeepTheRoundHundredsAndNoTwoLabelsMeet() {
        val minSpacing = 30f
        val kept = spacedPressureLabels(labels, minSpacing, ::y)

        assertTrue(listOf(1000f, 900f, 800f, 700f, 600f, 500f).all { it in kept }, "Kept $kept")
        assertTrue(kept.size < labels.size, "Kept $kept")
        kept.zipWithNext().forEach { (lower, upper) -> assertTrue(y(lower) - y(upper) >= minSpacing, "Kept $kept") }
    }

    private companion object {
        const val PLOT_HEIGHT = 400f
    }
}
