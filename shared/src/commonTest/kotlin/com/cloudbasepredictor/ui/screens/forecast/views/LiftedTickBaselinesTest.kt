package com.cloudbasepredictor.ui.screens.forecast.views

import kotlin.test.Test
import kotlin.test.assertEquals

class LiftedTickBaselinesTest {
    private fun lift(vararg baselines: Float, reservedTop: Float? = 100f) =
        liftedTickBaselines(baselines.toList(), ascent = 8f, descent = 2f, reservedTop = reservedTop, gap = 2f)

    @Test
    fun labelsClearOfTheTitleStay() {
        assertEquals(listOf(90f, 60f), lift(90f, 60f))
        assertEquals(listOf(105f, 60f), lift(105f, 60f, reservedTop = null))
    }

    @Test
    fun theLowestLabelRisesAboveTheTitle() {
        // Lifted to 100 - 2 - 2 = 96; its top at 88 stays clear of the bottom (62) of the label above.
        assertEquals(listOf(96f, 60f), lift(105f, 60f))
    }

    @Test
    fun theLowestLabelIsLeftOutWhereItWouldMeetTheLabelAbove() {
        // Lifted to 96, its top (88) would come within 2 of the bottom (88) of the label at 86.
        assertEquals(listOf(null, 86f), lift(105f, 86f))
        // Just enough room: top 88 against bottom 84 + 2.
        assertEquals(listOf(96f, 82f), lift(105f, 82f))
    }
}
