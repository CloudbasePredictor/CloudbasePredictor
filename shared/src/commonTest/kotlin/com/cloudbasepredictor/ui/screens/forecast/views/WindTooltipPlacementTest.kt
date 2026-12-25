package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WindTooltipPlacementTest {
    @Test
    fun theReadOutStandsRightOfTheReticleWhereItFits() {
        val topLeft = place(reticleX = 100f, plotRight = 400f)
        assertEquals(100f + RADIUS + GAP, topLeft.x)
        assertEquals(RETICLE_Y - TOOLTIP.height / 2f, topLeft.y)
    }

    @Test
    fun theReadOutStandsLeftOfTheReticleAtTheRightEdge() {
        val topLeft = place(reticleX = 380f, plotRight = 400f)
        assertEquals(380f - RADIUS - GAP - TOOLTIP.width, topLeft.x)
    }

    @Test
    fun aNarrowPlotKeepsTheReadOutOffTheAltitudeLabels() {
        // Neither side has room: on the left it would reach into the axis column.
        for (reticleX in listOf(PLOT_LEFT, 120f, 160f, 200f, 230f)) {
            val topLeft = place(reticleX = reticleX, plotRight = 230f)
            assertTrue(topLeft.x >= PLOT_LEFT, "read-out at ${topLeft.x} covers the axis for $reticleX")
            assertTrue(topLeft.x + TOOLTIP.width <= 230f, "read-out leaves the plot for $reticleX")
            val readOut = Rect(topLeft, TOOLTIP)
            val reticle = Rect(Offset(reticleX, RETICLE_Y), RADIUS)
            assertTrue(!readOut.overlaps(reticle), "read-out covers the reticle at $reticleX")
        }
    }

    @Test
    fun theReadOutOfTheSurfaceRowStandsAboveTheRow() {
        val topLeft = place(reticleX = 380f, plotRight = 400f, inSurfaceRow = true)
        assertEquals(PLOT_BOTTOM - TOOLTIP.height - GAP / 2f, topLeft.y)
    }

    private fun place(reticleX: Float, plotRight: Float, inSurfaceRow: Boolean = false) = windTooltipTopLeft(
        reticle = Offset(reticleX, RETICLE_Y),
        reticleRadius = RADIUS,
        tooltip = TOOLTIP,
        plot = Rect(PLOT_LEFT, 0f, plotRight, PLOT_BOTTOM),
        gap = GAP,
        inSurfaceRow = inSurfaceRow,
    )

    private companion object {
        const val PLOT_LEFT = 44f
        const val PLOT_BOTTOM = 500f
        const val RETICLE_Y = 250f
        const val RADIUS = 18f
        const val GAP = 8f
        val TOOLTIP = Size(110f, 40f)
    }
}
