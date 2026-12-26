package com.cloudbasepredictor.ui.panes

import kotlin.test.Test
import kotlin.test.assertEquals

class ForecastMapTimerTest {
    private val timer = ForecastMapTimer.Waiting(endMs = 30_000, totalMs = 10_000, firstSeconds = 10)

    @Test
    fun theSecondsAreRoundedUpAndNeverZero() {
        val seconds = listOf(20_000L, 20_999, 21_000, 29_001, 30_000, 31_000).map(timer::secondsAt)
        assertEquals(listOf(10, 10, 9, 1, 1, 1), seconds)
        assertEquals(10, timer.secondsAt(5_000), "not more than the whole wait")
    }

    @Test
    fun theRingDrainsEvenly() {
        assertEquals(1f, timer.ringPartAt(20_000, inSteps = false))
        assertEquals(0.57f, timer.ringPartAt(24_300, inSteps = false))
        assertEquals(0f, timer.ringPartAt(31_000, inSteps = false))
    }

    @Test
    fun reducedMotionStepsOnceASecond() {
        val parts = listOf(20_400L, 24_100, 24_900, 25_000).map { timer.ringPartAt(it, inSteps = true) }
        assertEquals(listOf(1f, 0.6f, 0.6f, 0.5f), parts)
    }
}
