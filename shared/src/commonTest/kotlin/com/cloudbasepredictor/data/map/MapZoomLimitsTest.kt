package com.cloudbasepredictor.data.map

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MapZoomLimitsTest {
    private val limits = MapZoomLimits(min = 0.0, max = 20.0)

    @Test
    fun step_goesToTheNextWholeLevel() {
        assertEquals(11.0, limits.step(10.0, zoomIn = true))
        assertEquals(11.0, limits.step(10.4, zoomIn = true))
        assertEquals(10.0, limits.step(10.4, zoomIn = false))
        assertEquals(9.0, limits.step(10.0, zoomIn = false))
        // A pinch that stopped just short of a level counts as at it.
        assertEquals(11.0, limits.step(9.995, zoomIn = true))
        assertEquals(9.0, limits.step(10.005, zoomIn = false))
    }

    @Test
    fun step_staysWithinTheLimits() {
        assertEquals(20.0, limits.step(19.5, zoomIn = true))
        assertEquals(20.0, limits.step(20.0, zoomIn = true))
        assertEquals(0.0, limits.step(0.5, zoomIn = false))
        // A floor between whole levels, as a tall web window has.
        assertEquals(0.72, MapZoomLimits(min = 0.72, max = 22.0).step(1.0, zoomIn = false))
    }

    @Test
    fun buttons_turnOffOnlyAtTheirLimit() {
        assertTrue(limits.canZoomIn(19.9))
        assertFalse(limits.canZoomIn(20.0))
        assertFalse(limits.canZoomIn(19.995))
        assertTrue(limits.canZoomOut(0.1))
        assertFalse(limits.canZoomOut(0.0))
        assertTrue(limits.canZoomIn(0.0) && limits.canZoomOut(20.0))
    }

    @Test
    fun quickTaps_addUpToWholeLevels() {
        val steps = MapZoomSteps()
        assertEquals(11.0, steps.next(limits, 10.0, isAnimating = false, zoomIn = true))
        // The second tap comes while the map is halfway to 11.
        assertEquals(12.0, steps.next(limits, 10.5, isAnimating = true, zoomIn = true))
        assertEquals(11.0, steps.next(limits, 11.2, isAnimating = true, zoomIn = false))
    }

    @Test
    fun aTapAfterTheAnimation_startsFromTheMap() {
        val steps = MapZoomSteps()
        steps.next(limits, 10.0, isAnimating = false, zoomIn = true)
        // A pinch took the map elsewhere since.
        assertEquals(15.0, steps.next(limits, 14.3, isAnimating = false, zoomIn = true))
        assertEquals(14.0, steps.next(limits, 14.3, isAnimating = false, zoomIn = false))
    }
}
