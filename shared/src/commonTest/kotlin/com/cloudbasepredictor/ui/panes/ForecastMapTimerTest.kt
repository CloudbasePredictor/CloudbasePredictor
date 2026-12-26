package com.cloudbasepredictor.ui.panes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ForecastMapTimerTest {
    private val timer = ForecastMapTimer()

    @Test
    fun aWaitCountsDownAndTurnsIntoLoading() {
        update(0, wait(4_200, of = 5_000))
        assertEquals(waiting(4_200, of = 5_000, first = 5), timer.faceAt(0))
        assertEquals(waiting(1_200, of = 5_000, first = 5), timer.faceAt(3_000))

        update(4_200, wait = null, isLoading = true)
        assertEquals(ForecastMapTimerFace.Loading, timer.faceAt(4_200))
        assertEquals(ForecastMapTimerFace.Loading, timer.faceAt(20_000))

        update(20_000, wait = null)
        assertNull(timer.faceAt(20_000))
    }

    @Test
    fun theSameWaitDoesNotStartAgain() {
        val wait = wait(4_000, of = 5_000)
        update(0, wait)
        update(1_000, wait, isLoading = true)
        assertEquals(waiting(3_000, of = 5_000, first = 4), timer.faceAt(1_000), "an older load is still running")
    }

    @Test
    fun theSecondOfRestAndItsLoadStayHidden() {
        update(0, wait(1_000, of = 1_000))
        assertNull(timer.faceAt(0))
        update(1_000, wait = null, isLoading = true)
        assertNull(timer.faceAt(1_000))
    }

    @Test
    fun aMoveInThePauseKeepsTheTimer() {
        update(0, wait(4_000, of = 5_000))
        // Less than a second is left: a timer that already shows stays.
        update(3_100, wait(900, of = 5_000))
        assertEquals(waiting(900, of = 5_000, first = 4), timer.faceAt(3_100))
        // The next stop needs its second, which ends after the pause.
        update(3_500, wait(1_000, of = 1_000))
        assertEquals(waiting(1_000, of = 5_000, first = 4), timer.faceAt(3_500))
        assertEquals(0.2f, waiting(1_000, of = 5_000, first = 4).ringPart(inSteps = false))
    }

    @Test
    fun aPauseThatEndsDuringAMoveTakesTheTimerAway() {
        update(0, wait(2_000, of = 5_000))
        assertNull(timer.faceAt(2_500))
        update(4_000, wait(1_000, of = 1_000))
        assertNull(timer.faceAt(4_000))
        update(5_000, wait = null, isLoading = true)
        assertNull(timer.faceAt(5_000))
    }

    @Test
    fun aCancelledWaitGoesAtOnce() {
        update(0, wait(4_000, of = 5_000))
        update(1_000, wait = null, isLoading = true)
        assertNull(timer.faceAt(1_000), "a place opened on purpose loads without the timer")
    }

    @Test
    fun nothingBlinksBetweenTheWaitAndItsLoad() {
        update(0, wait(2_000, of = 2_000))
        assertEquals(1, (timer.faceAt(2_050) as ForecastMapTimerFace.Waiting).seconds)
        update(2_060, wait = null)
        assertEquals(ForecastMapTimerFace.Loading, timer.faceAt(2_060))
        update(2_100, wait = null, isLoading = true)
        assertEquals(ForecastMapTimerFace.Loading, timer.faceAt(9_000))
    }

    @Test
    fun aLoadThatABusyDeviceReportsLateIsShown() {
        update(0, wait(2_000, of = 2_000))
        update(2_000, wait = null)
        update(3_000, wait = null, isLoading = true)
        assertEquals(ForecastMapTimerFace.Loading, timer.faceAt(3_000))
    }

    @Test
    fun aLoadAfterTheLoadOfTheWaitIsNotShown() {
        update(0, wait(2_000, of = 2_000))
        update(2_000, wait = null, isLoading = true)
        update(4_000, wait = null)
        update(9_000, wait = null, isLoading = true)
        assertNull(timer.faceAt(9_000))
    }

    @Test
    fun aCancelledWaitLeavesTheLoadThatWasShown() {
        update(0, wait(2_000, of = 2_000))
        update(2_000, wait = null, isLoading = true)
        update(2_500, wait(4_500, of = 5_000), isLoading = true)
        assertEquals(waiting(4_500, of = 5_000, first = 5), timer.faceAt(2_500), "the next stop is counted down")
        update(3_000, wait = null, isLoading = true)
        assertEquals(ForecastMapTimerFace.Loading, timer.faceAt(3_000))
    }

    @Test
    fun reducedMotionStepsOnceASecond() {
        assertEquals(1f, waiting(9_600, of = 10_000, first = 10).ringPart(inSteps = true))
        assertEquals(0.6f, waiting(5_900, of = 10_000, first = 10).ringPart(inSteps = true))
        assertEquals(0.6f, waiting(5_100, of = 10_000, first = 10).ringPart(inSteps = true))
        assertEquals(0.5f, waiting(5_000, of = 10_000, first = 10).ringPart(inSteps = true))
    }

    private fun update(nowMs: Long, wait: ForecastMapWait?, isLoading: Boolean = false) =
        timer.update(wait, isLoading, nowMs)

    private fun wait(leftMs: Long, of: Long) = ForecastMapWait(leftMs, totalMs = of)

    private fun waiting(leftMs: Long, of: Long, first: Int) = ForecastMapTimerFace.Waiting(leftMs, of, first)
}
