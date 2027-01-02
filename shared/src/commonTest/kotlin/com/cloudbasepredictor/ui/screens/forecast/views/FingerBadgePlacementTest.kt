package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FingerBadgePlacementTest {
    private val plot = Rect(40f, 16f, 256f, 440f)
    private val badge = Size(90f, 23f)

    private fun place(x: Float, y: Float) = Rect(fingerBadgeTopLeft(Offset(x, y), y, badge, plot, unit = 1f), badge)

    @Test
    fun badge_standsAboveTheFingerAndInsideThePlot() {
        assertEquals(150f, place(150f, 250f).center.x)
        assertEquals(200f, place(150f, 250f).bottom)
        assertEquals(44f, place(42f, 250f).left)
        assertEquals(252f, place(255f, 250f).right)
    }

    @Test
    fun badge_nearTheTop_goesToTheSideWithMoreRoom() {
        for (y in listOf(20f, 40f, 60f, 80f)) {
            for (x in listOf(50f, 90f, 200f, 250f)) {
                val place = place(x, y)
                val fingertip = Rect(Offset(x, y), radius = 24f)
                assertFalse(place.overlaps(fingertip), "finger at $x, $y")
                assertTrue(place.top >= plot.top && place.left >= plot.left && place.right <= plot.right)
            }
        }
    }
}
