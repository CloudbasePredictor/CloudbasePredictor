package com.cloudbasepredictor.ui.screens.forecast.views

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WindLevelLabelsTest {
    @Test
    fun labelsOfDistantLinesSitAboveTheirLines() {
        assertEquals(listOf(188f, 88f), tops(200f, 100f))
        assertEquals(listOf(88f), tops(100f))
        assertEquals(emptyList(), tops())
    }

    @Test
    fun theLabelOfTheLowerLineMovesBelowItWhenTheLinesAreClose() {
        assertEquals(listOf(88f, 107f), tops(100f, 105f))
        assertEquals(listOf(107f, 88f), tops(105f, 100f))
    }

    @Test
    fun labelsNeverOverlapOrLeaveTheChart() {
        for (first in 0..HEIGHT) {
            for (second in 0..HEIGHT) {
                val (a, b) = tops(first.toFloat(), second.toFloat())
                assertTrue(abs(a - b) >= LABEL_HEIGHT, "$first, $second: $a, $b")
                assertTrue(minOf(a, b) >= 0f && maxOf(a, b) + LABEL_HEIGHT <= HEIGHT, "$first, $second: $a, $b")
            }
        }
    }

    private fun tops(vararg lineYs: Float) = levelLabelTops(
        lineYs = lineYs.toList(),
        labelHeight = LABEL_HEIGHT,
        gap = 2f,
        minTop = 0f,
        maxBottom = HEIGHT.toFloat(),
    )

    private companion object {
        const val HEIGHT = 300
        const val LABEL_HEIGHT = 10f
    }
}
