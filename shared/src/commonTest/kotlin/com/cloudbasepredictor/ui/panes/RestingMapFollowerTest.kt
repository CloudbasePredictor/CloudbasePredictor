package com.cloudbasepredictor.ui.panes

import com.cloudbasepredictor.model.ForecastMapLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RestingMapFollowerTest {
    private val pace = ForecastMapPace()
    private val follower = RestingMapFollower(pace)
    private var nowMs = START_MS
    private var places = 0

    init {
        follower.showPlace(HOME, center = HOME)
    }

    @Test
    fun aStopLoadsAfterASecondAtRest() {
        val stop = moveAway()

        assertEquals(ForecastMapWait(leftMs = 1_000, totalMs = 1_000), follower.waitAt(nowMs))
        assertNull(follower.placeToLoad(nowMs + 999))
        assertEquals(stop, follower.placeToLoad(nowMs + 1_000))
        assertNull(follower.placeToLoad(nowMs + 1_001), "it loads once")
        assertNull(follower.waitAt(nowMs + 1_001))
    }

    @Test
    fun quickStopsLoadOnlyTheLastPlace() {
        load()
        repeat(3) {
            moveAway()
            nowMs += 400
            assertNull(follower.placeToLoad(nowMs))
        }
        val last = moveAway()

        assertEquals(ForecastMapWait(leftMs = 1_000, totalMs = 1_000), follower.waitAt(nowMs))
        assertEquals(last, follower.placeToLoad(nowMs + 1_000))
    }

    @Test
    fun restAndPauseRunTogether() {
        load()
        nowMs += 300
        val stop = moveAway()

        assertEquals(ForecastMapWait(leftMs = 1_700, totalMs = 2_000), follower.waitAt(nowMs))
        assertNull(follower.placeToLoad(nowMs + 1_699))
        assertEquals(stop, follower.placeToLoad(nowMs + 1_700))
    }

    @Test
    fun aNewMoveStartsTheSecondAgainAndThePauseGoesOn() {
        repeat(5) { load() }
        nowMs += 1_000
        moveAway()
        assertEquals(ForecastMapWait(leftMs = 4_000, totalMs = 5_000), follower.waitAt(nowMs))

        follower.onMapMove()
        nowMs += 1_000
        assertEquals(ForecastMapWait(leftMs = 3_000, totalMs = 5_000), follower.waitAt(nowMs), "during the move")
        moveAway()
        assertEquals(ForecastMapWait(leftMs = 3_000, totalMs = 5_000), follower.waitAt(nowMs))

        follower.onMapMove()
        nowMs += 4_000
        assertNull(follower.waitAt(nowMs), "the pause ends during the move")
        assertNull(follower.placeToLoad(nowMs))
        val last = moveAway()
        assertNull(follower.placeToLoad(nowMs + 999))
        assertEquals(last, follower.placeToLoad(nowMs + 1_000))
    }

    @Test
    fun thePauseGrowsWithTheLoads() {
        val waits = (1..32).map { load() }

        assertEquals(1_000, waits.first(), "nothing to pause after")
        assertEquals(List(4) { 2_000L }, waits.subList(1, 5))
        assertEquals(List(25) { 5_000L }, waits.subList(5, 30), "from the 6th load on")
        assertEquals(List(2) { 10_000L }, waits.subList(30, 32), "from the 31st load on")
    }

    @Test
    fun afterAQuietQuarterOfAnHourThePauseIsShortAgain() {
        repeat(31) { load() }
        nowMs += QUARTER_HOUR_MS
        assertEquals(1_000, load())
        assertEquals(2_000, load())
    }

    @Test
    fun onlyLoadsOfTheLastQuarterOfAnHourCount() {
        repeat(4) { load() }
        nowMs += QUARTER_HOUR_MS / 2
        repeat(2) { load() }
        assertEquals(5_000, load(), "the 7th load")
        // The first four are too old now, and three are left.
        nowMs += QUARTER_HOUR_MS / 2
        assertEquals(1_000, load())
        assertEquals(2_000, load(), "the 5th load that counts")
        assertEquals(5_000, load())
    }

    @Test
    fun aSavedForecastWaitsForNothingAndDoesNotCount() {
        repeat(4) { load() }
        repeat(10) {
            val saved = moveAway(isSaved = true)
            assertEquals(saved, follower.placeToLoad(nowMs))
        }
        assertEquals(2_000, load(), "the pause since the last download goes on, and this is the 5th")
        assertEquals(5_000, load())
    }

    @Test
    fun aPlaceOpenedOnPurposeEndsTheWaitAndDoesNotCount() {
        repeat(4) { load() }
        moveAway()
        assertTrue(follower.showPlace(HOME, center = nextPlace()))
        assertNull(follower.waitAt(nowMs))
        assertNull(follower.placeToLoad(nowMs + 60_000))

        follower.onMapMove()
        assertFalse(idle(HOME), "the flight there")
        assertNull(follower.waitAt(nowMs))
        assertEquals(2_000, load(), "the 5th load")
    }

    @Test
    fun theLoadedPlaceComingBackKeepsTheNextStop() {
        val loaded = moveAway()
        nowMs += 1_000
        assertEquals(loaded, follower.placeToLoad(nowMs))
        val next = moveAway()

        val rounded = loaded.copy(latitude = loaded.latitude + 0.000_000_4)
        assertFalse(follower.showPlace(rounded, center = next))
        assertEquals(next, follower.placeToLoad(nowMs + 2_000))
    }

    @Test
    fun movesOfTheAppItselfChangeNothing() {
        assertFalse(idle(HOME), "a resize")
        assertNull(follower.waitAt(nowMs))

        val far = nextPlace()
        assertTrue(follower.showPlace(far, center = HOME))
        assertFalse(idle(HOME), "a resize before the map gets there")
        assertFalse(idle(far))
        assertNull(follower.waitAt(nowMs))
        assertNull(follower.placeToLoad(nowMs + 60_000))
    }

    @Test
    fun aResizeKeepsTheWaitingLoad() {
        val stop = moveAway()
        nowMs += 600
        idle(stop)
        assertEquals(400, follower.waitAt(nowMs)?.leftMs)

        follower.onMapMove()
        idle(stop)
        assertEquals(1_000, follower.waitAt(nowMs)?.leftMs, "it moved, so the second starts again")
        assertEquals(stop, follower.placeToLoad(nowMs + 1_000))
    }

    @Test
    fun aShortMoveIsExplainedAndLoadsNothing() {
        val near = ForecastMapLocation(HOME.latitude + 0.001, HOME.longitude)
        moveAway()
        follower.onMapMove()
        assertTrue(idle(near))
        assertNull(follower.waitAt(nowMs), "the stop before it is left too")
        assertFalse(idle(near), "a resize after it")

        moveAway()
        follower.onMapMove()
        assertFalse(idle(HOME), "back at the place")
        assertNull(follower.placeToLoad(nowMs + 60_000))
    }

    @Test
    fun aHiddenMapLoadsNothing() {
        moveAway()
        follower.cancelWait()
        assertNull(follower.waitAt(nowMs))
        assertNull(follower.placeToLoad(nowMs + 60_000))
    }

    @Test
    fun mapsShareThePace() {
        val other = RestingMapFollower(pace).apply { showPlace(HOME, center = HOME) }
        repeat(5) { load() }

        val stop = nextPlace()
        other.onMapIdle(stop, nowMs, isSaved = false)
        assertEquals(ForecastMapWait(leftMs = 5_000, totalMs = 5_000), other.waitAt(nowMs))
        nowMs += 1_000
        // The pause starts again with the load of the first map.
        load()
        assertNull(other.placeToLoad(nowMs))
        assertEquals(stop, other.placeToLoad(nowMs + 5_000))
    }

    @Test
    fun openingTheShownPlaceEndsTheWaitAndBringsTheMapBack() {
        val stop = moveAway()
        assertEquals(stop, follower.waitingCenter)
        assertTrue(follower.showPlace(HOME, center = stop, isOpened = true))

        assertNull(follower.waitingCenter)
        assertNull(follower.placeToLoad(nowMs + 60_000))
        assertEquals(4.5, follower.placeZoom(4.5), "it is not the first place")
        assertFalse(follower.showPlace(HOME, center = HOME, isOpened = true), "the map is there already")
    }

    @Test
    fun onlyTheFirstPlaceIsZoomedInFromCountries() {
        val fresh = RestingMapFollower(pace)
        fresh.showPlace(HOME, center = nextPlace())
        assertEquals(10.0, fresh.placeZoom(4.5))
        assertEquals(9.0, fresh.placeZoom(9.0))

        fresh.showPlace(nextPlace(), center = HOME)
        assertEquals(4.5, fresh.placeZoom(4.5))
    }

    /** A place far from all before it. */
    private fun nextPlace() = ForecastMapLocation(HOME.latitude + ++places * 0.01, HOME.longitude)

    private fun idle(center: ForecastMapLocation, isSaved: Boolean = false) =
        follower.onMapIdle(center, nowMs, isSaved)

    /** The user moves the map to the next place and leaves it there. */
    private fun moveAway(isSaved: Boolean = false): ForecastMapLocation = nextPlace().also {
        follower.onMapMove()
        assertFalse(idle(it, isSaved))
    }

    /** Moves the map right now, waits for the load and returns how long that took. */
    private fun load(): Long {
        val stop = moveAway()
        val leftMs = checkNotNull(follower.waitAt(nowMs)).leftMs
        assertNull(follower.placeToLoad(nowMs + leftMs - 1))
        nowMs += leftMs
        assertEquals(stop, follower.placeToLoad(nowMs))
        return leftMs
    }

    private companion object {
        val HOME = ForecastMapLocation(47.0, 11.0)
        const val START_MS = 10_000_000L
        const val QUARTER_HOUR_MS = 900_000L
    }
}
