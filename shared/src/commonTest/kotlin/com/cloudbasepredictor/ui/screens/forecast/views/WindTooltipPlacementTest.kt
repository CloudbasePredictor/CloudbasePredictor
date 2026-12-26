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

    /** On every plot from a phone to a desktop pane and for every tap, the read-out keeps off the axis labels. */
    @Test
    fun theReadOutNeverCoversTheAltitudeLabels() {
        for (plotWidth in 200..1_100 step 25) {
            val plotRight = PLOT_LEFT + plotWidth
            for (step in 0..40) {
                val reticleX = PLOT_LEFT + plotWidth * step / 40f
                for (reticleY in listOf(0f, RETICLE_Y, PLOT_BOTTOM - RADIUS)) {
                    for (inSurfaceRow in listOf(false, true)) {
                        val topLeft = windTooltipTopLeft(
                            reticle = Offset(reticleX, reticleY),
                            reticleRadius = RADIUS,
                            tooltip = TOOLTIP,
                            plot = Rect(PLOT_LEFT, 0f, plotRight, PLOT_BOTTOM),
                            gap = GAP,
                            inSurfaceRow = inSurfaceRow,
                        )
                        val readOut = Rect(topLeft, TOOLTIP)
                        val case = "plot $plotWidth wide, tap at $reticleX, $reticleY"
                        val axis = Rect(0f, 0f, PLOT_LEFT, PLOT_BOTTOM)
                        assertTrue(!readOut.overlaps(axis), "read-out covers the axis: $case")
                        val isInside = readOut.right <= plotRight && readOut.top >= 0f && readOut.bottom <= PLOT_BOTTOM
                        assertTrue(isInside, "read-out leaves the plot: $case")
                    }
                }
            }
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
