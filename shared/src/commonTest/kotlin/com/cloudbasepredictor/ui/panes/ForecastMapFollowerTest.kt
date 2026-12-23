package com.cloudbasepredictor.ui.panes

import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.ForecastMapLocationUpdateDecision
import kotlin.test.Test
import kotlin.test.assertEquals

class ForecastMapFollowerTest {
    private val place = ForecastMapLocation(47.0, 11.0)
    private val near = ForecastMapLocation(47.001, 11.0)
    private val far = ForecastMapLocation(47.1, 11.0)
    private val follower = ForecastMapFollower()

    @Test
    fun resizingAndRecenteringTheMapChangeNothing() {
        assertEquals(false, follower.showPlace(place, center = place))
        assertEquals(null, follower.onMapIdle(place, nowMs = 10_000))

        assertEquals(true, follower.showPlace(far, center = place))
        assertEquals(null, follower.onMapIdle(place, nowMs = 20_000), "a resize before the map gets there")
        assertEquals(null, follower.onMapIdle(far, nowMs = 21_000))
    }

    @Test
    fun movingTheMapMovesTheForecastAtMostOncePerInterval() {
        follower.showPlace(place, center = place)

        assertEquals(ForecastMapLocationUpdateDecision.UPDATE, follower.onMapIdle(far, nowMs = 10_000))
        val further = ForecastMapLocation(47.2, 11.0)
        assertEquals(ForecastMapLocationUpdateDecision.TOO_SOON, follower.onMapIdle(further, nowMs = 10_500))
        val furthest = ForecastMapLocation(47.3, 11.0)
        assertEquals(ForecastMapLocationUpdateDecision.UPDATE, follower.onMapIdle(furthest, nowMs = 12_000))
    }

    @Test
    fun shortMoveIsExplained() {
        follower.showPlace(place, center = place)

        assertEquals(ForecastMapLocationUpdateDecision.TOO_CLOSE, follower.onMapIdle(near, nowMs = 10_000))
        assertEquals(null, follower.onMapIdle(near, nowMs = 12_000), "a resize after it")
    }

    @Test
    fun onlyTheFirstPlaceIsZoomedInFromCountries() {
        follower.showPlace(place, center = far)
        assertEquals(10.0, follower.placeZoom(4.5))
        assertEquals(9.0, follower.placeZoom(9.0))

        follower.showPlace(far, center = place)
        assertEquals(4.5, follower.placeZoom(4.5))
    }
}
