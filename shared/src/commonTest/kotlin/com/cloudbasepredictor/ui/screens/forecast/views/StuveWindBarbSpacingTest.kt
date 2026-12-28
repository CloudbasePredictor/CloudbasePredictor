package com.cloudbasepredictor.ui.screens.forecast.views

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StuveWindBarbSpacingTest {
    @Test
    fun northWindInALowPlot_keepsBarbsThatStandClear_fromTheGroundUp() {
        val barbs = (100 downTo 0 step 5).map { barb(y = it.toFloat(), directionDeg = 0f) }

        val shown = itemsWithoutOverlap(barbs, gap = 1f) { it.verticalSpan }

        assertEquals(barbs.first(), shown.first(), "the wind near the ground")
        assertTrue(shown.size in 4..5, "${shown.size} barbs of 20 on a height of 100")
        shown.zipWithNext().forEach { (lower, upper) ->
            assertTrue(upper.verticalSpan.endInclusive < lower.verticalSpan.start, "$upper reaches $lower")
        }
    }

    @Test
    fun barbsWithRoom_allStay() {
        val barbs = listOf(80f, 50f, 20f).map { barb(y = it, directionDeg = 200f) }

        assertEquals(barbs, itemsWithoutOverlap(barbs, gap = 1f) { it.verticalSpan })
    }

    @Test
    fun calmWind_takesTheHeightOfItsCircle() {
        val calm = barb(y = 50f, directionDeg = 0f, speedKmh = 0f)

        assertEquals(46.4f..53.6f, calm.verticalSpan)
    }

    private fun barb(y: Float, directionDeg: Float, speedKmh: Float = 28f) =
        buildWindBarbGeometry(
            centerX = 16f,
            centerY = y,
            speedKmh = speedKmh,
            directionDeg = directionDeg,
            barbSize = 20f,
        )
}
