package com.cloudbasepredictor.ui.screens.forecast.views

import kotlin.test.Test
import kotlin.test.assertEquals

class TimeAxisLabelsTest {
    /** A 60 px label with 8 px between labels, on an axis that labels every 3 h. */
    private fun step(pxPerHour: Float, baseMinutes: Int = 180, labelWidth: Float = 60f) =
        timeLabelStepMinutes(baseMinutes, widthPerMinute = pxPerHour / 60, labelWidth = labelWidth, gap = 8f)

    @Test
    fun aWideChartKeepsItsOwnStep() {
        // 3 h at 40 px an hour leaves 120 px for a 60 px label.
        assertEquals(180, step(40f))
    }

    @Test
    fun aNarrowChartLabelsEverySecondOrFourthTime() {
        // 3 h at 20 px an hour leaves 60 px: too little for 60 px and a gap, so every 6 h.
        assertEquals(360, step(20f))
        // At 8 px an hour even 6 h (48 px) is too close, so every 12 h.
        assertEquals(720, step(8f))
    }

    @Test
    fun theWidestStepIsTheLastResort() {
        assertEquals(720, step(1f))
    }

    @Test
    fun labelsThatJustFitStay() {
        assertEquals(60, step(pxPerHour = 60f, baseMinutes = 60, labelWidth = 52f))
    }
}
