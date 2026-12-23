package com.cloudbasepredictor.ui.screens.forecast.views

import com.cloudbasepredictor.ui.screens.forecast.MIN_TOP_ALTITUDE_KM
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ForecastWheelZoomTest {
    @Test
    fun wheelUpZoomsInAndWheelDownUndoesIt() {
        val zoomedIn = wheelZoomedTopAltitudeKm(currentTopAltitudeKm = 5f, scrollDeltaY = -100f)

        assertEquals(5f / 1.15f, zoomedIn, absoluteTolerance = 0.001f)
        assertEquals(5f, wheelZoomedTopAltitudeKm(zoomedIn, scrollDeltaY = 100f), absoluteTolerance = 0.001f)
    }

    @Test
    fun trackpadFractionsAreSmootherAndLargeDeltasStayOneNotch() {
        val fraction = wheelZoomedTopAltitudeKm(currentTopAltitudeKm = 5f, scrollDeltaY = 10f)

        assertTrue(fraction > 5f && fraction < 5.1f, "$fraction")
        assertEquals(
            wheelZoomedTopAltitudeKm(5f, scrollDeltaY = 100f),
            wheelZoomedTopAltitudeKm(5f, scrollDeltaY = 900f),
        )
    }

    @Test
    fun zoomStopsAtTheLimitsOfThePinchGesture() {
        val lowest = generateSequence(5f) { wheelZoomedTopAltitudeKm(it, scrollDeltaY = -100f) }.elementAt(40)
        val highest = generateSequence(5f) { wheelZoomedTopAltitudeKm(it, scrollDeltaY = 100f) }.elementAt(40)

        assertEquals(MIN_TOP_ALTITUDE_KM, lowest)
        assertEquals(highest, wheelZoomedTopAltitudeKm(highest, scrollDeltaY = 100f))
        assertTrue(highest > 5f)
    }
}
