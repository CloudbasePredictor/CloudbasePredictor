package com.cloudbasepredictor.data.map

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MapZoomTest {
    @Test
    fun step_goesToTheNextWholeLevel() {
        assertEquals(11.0, MapZoom.step(10.0, zoomIn = true))
        assertEquals(11.0, MapZoom.step(10.4, zoomIn = true))
        assertEquals(10.0, MapZoom.step(10.4, zoomIn = false))
        assertEquals(9.0, MapZoom.step(10.0, zoomIn = false))
        // A pinch that stopped just short of a level counts as at it.
        assertEquals(11.0, MapZoom.step(9.995, zoomIn = true))
        assertEquals(9.0, MapZoom.step(10.005, zoomIn = false))
    }

    @Test
    fun step_staysWithinTheLimits() {
        assertEquals(MapZoom.MAX, MapZoom.step(MapZoom.MAX - 0.5, zoomIn = true))
        assertEquals(MapZoom.MAX, MapZoom.step(MapZoom.MAX, zoomIn = true))
        assertEquals(MapZoom.MIN, MapZoom.step(MapZoom.MIN + 0.5, zoomIn = false))
        assertEquals(MapZoom.MIN, MapZoom.step(MapZoom.MIN, zoomIn = false))
    }

    @Test
    fun buttons_turnOffOnlyAtTheirLimit() {
        assertTrue(MapZoom.canZoomIn(MapZoom.MAX - 0.1))
        assertFalse(MapZoom.canZoomIn(MapZoom.MAX))
        assertFalse(MapZoom.canZoomIn(MapZoom.MAX - 0.005))
        assertTrue(MapZoom.canZoomOut(MapZoom.MIN + 0.1))
        assertFalse(MapZoom.canZoomOut(MapZoom.MIN))
        assertTrue(MapZoom.canZoomIn(MapZoom.MIN) && MapZoom.canZoomOut(MapZoom.MAX))
    }

    @Test
    fun quickTaps_addUpToWholeLevels() {
        val steps = MapZoomSteps()
        assertEquals(11.0, steps.next(10.0, isAnimating = false, zoomIn = true))
        // The second tap comes while the map is halfway to 11.
        assertEquals(12.0, steps.next(10.5, isAnimating = true, zoomIn = true))
        assertEquals(11.0, steps.next(11.2, isAnimating = true, zoomIn = false))
    }

    @Test
    fun aTapAfterTheAnimation_startsFromTheMap() {
        val steps = MapZoomSteps()
        steps.next(10.0, isAnimating = false, zoomIn = true)
        // A pinch took the map elsewhere since.
        assertEquals(15.0, steps.next(14.3, isAnimating = false, zoomIn = true))
        assertEquals(14.0, steps.next(14.3, isAnimating = false, zoomIn = false))
    }
}
