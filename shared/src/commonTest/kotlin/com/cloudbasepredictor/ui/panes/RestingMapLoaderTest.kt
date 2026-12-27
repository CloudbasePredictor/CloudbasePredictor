package com.cloudbasepredictor.ui.panes

import com.cloudbasepredictor.model.ForecastMapLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class RestingMapLoaderTest {
    @Test
    fun aStopInThePauseWaitsAndLoadsByItself() = runTest {
        val map = TestMap(this)
        map.stopAt(place(1))
        advance(1_000)
        assertEquals(listOf(place(1)), map.loaded)

        map.stopAt(place(2))
        assertEquals(waiting(untilMs = 3_000, of = 2_000, first = 2), map.loader.timer)
        advance(1_999)
        assertEquals(1, map.loaded.size)
        advance(1)

        assertEquals(listOf(place(1), place(2)), map.loaded)
        assertEquals(ForecastMapTimer.Loading, map.loader.timer)
    }

    @Test
    fun aNewMoveStartsTheSecondAgain() = runTest {
        val map = TestMap(this)
        map.stopAt(place(1))
        advance(900)
        map.loader.onMapMove()
        advance(5_000)
        assertTrue(map.loaded.isEmpty(), "nothing loads while the map moves")

        map.loader.onMapIdle(place(2))
        advance(999)
        assertTrue(map.loaded.isEmpty())
        advance(1)
        assertEquals(listOf(place(2)), map.loaded)
    }

    @Test
    fun aSavedForecastShowsAtOnceAndDoesNotCount() = runTest {
        val map = TestMap(this, isSaved = { it == place(1) })
        map.stopAt(place(1))
        runCurrent()
        assertEquals(listOf(place(1)), map.loaded)

        map.stopAt(place(2))
        advance(1_000)
        assertEquals(listOf(place(1), place(2)), map.loaded)
    }

    @Test
    fun theSecondOfRestCountsWhileTheSavedForecastsAreRead() = runTest {
        val map = TestMap(this, isSaved = { delay(700); false })
        map.stopAt(place(1))
        advance(1_000)

        assertEquals(listOf(place(1)), map.loaded)
    }

    @Test
    fun theEndOfTheForecastEndsTheWait() = runTest {
        val forecastScope = TestScope(testScheduler)
        val map = TestMap(forecastScope)
        map.stopAt(place(1))
        runCurrent()
        forecastScope.cancel()
        advance(10_000)

        assertTrue(map.loaded.isEmpty())
    }

    @Test
    fun aPlaceOpenedOnPurposeTakesTheWaitAway() = runTest {
        val map = TestMap(this)
        map.stopAt(place(1))
        advance(500)
        assertTrue(map.loader.showPlace(place(3), center = place(1)))

        assertNull(map.loader.timer)
        advance(10_000)
        assertTrue(map.loaded.isEmpty())
    }

    @Test
    fun openingTheShownPlaceAgainTakesTheWaitAwayToo() = runTest {
        val map = TestMap(this)
        map.stopAt(place(1))
        advance(500)
        map.loads.placeOpened()
        assertTrue(map.loader.showPlace(HOME, center = place(1)))
        advance(10_000)
        assertTrue(map.loaded.isEmpty())

        map.stopAt(place(2))
        advance(1_000)
        assertEquals(listOf(place(2)), map.loaded, "one opening ends one wait")
    }

    @Test
    fun aPlaceOpenedWhileTheSavedForecastsAreReadWins() = runTest {
        val map = TestMap(this, isSaved = { delay(700); true })
        map.stopAt(place(1))
        advance(500)
        map.loads.placeOpened()
        assertTrue(map.loader.showPlace(HOME, center = place(1)))
        advance(10_000)

        assertTrue(map.loaded.isEmpty())
    }

    @Test
    fun nothingLoadsBeforeTheMapHearsOfTheOpenedPlace() = runTest {
        val map = TestMap(this)
        map.stopAt(place(1))
        advance(999)
        map.loads.placeOpened()
        advance(1)

        assertTrue(map.loaded.isEmpty())
        assertTrue(map.loader.showPlace(HOME, center = place(1)))
    }

    @Test
    fun theLoadedPlaceComingBackKeepsTheNextWait() = runTest {
        val map = TestMap(this)
        map.stopAt(place(1))
        advance(1_000)
        map.stopAt(place(2))
        runCurrent()
        assertFalse(map.loader.showPlace(place(1), center = place(2)))
        advance(2_000)

        assertEquals(listOf(place(1), place(2)), map.loaded)
    }

    @Test
    fun aHiddenAppLoadsWhenItIsShownAgain() = runTest {
        val shown = CompletableDeferred<Unit>()
        val map = TestMap(this, awaitShown = shown::await)
        map.stopAt(place(1))
        advance(60_000)
        assertTrue(map.loaded.isEmpty())
        shown.complete(Unit)
        runCurrent()

        assertEquals(listOf(place(1)), map.loaded)
    }

    @Test
    fun aShortMoveTellsThatItWasTooShort() = runTest {
        val map = TestMap(this)
        map.stopAt(HOME.copy(latitude = HOME.latitude + 0.001))
        advance(10_000)

        assertEquals(1, map.tooClose)
        assertTrue(map.loader.isTooClose)
        assertTrue(map.loaded.isEmpty())
        map.loader.onMapMove()
        assertFalse(map.loader.isTooClose)
    }

    @Test
    fun allMapsShareOnePace() = runTest {
        val loads = ForecastMapLoads(nowMillis = { currentTime })
        val panel = TestMap(this, loads = loads)
        val pane = TestMap(this, loads = loads)
        panel.stopAt(place(1))
        advance(1_000)
        pane.stopAt(place(2))
        runCurrent()

        assertEquals(waiting(untilMs = 3_000, of = 2_000, first = 2), pane.loader.timer)
        advance(2_000)
    }

    @Test
    fun theSecondOfRestAndItsLoadShowNoTimer() = runTest {
        val map = TestMap(this)
        map.stopAt(place(1))
        assertNull(map.loader.timer)
        advance(1_000)
        assertEquals(1, map.loaded.size)
        assertNull(map.loader.timer)
    }

    @Test
    fun theTimerShowsTheLoadUntilTheForecastOfThatPlaceIsThere() = runTest {
        val map = TestMap(this)
        map.loads.forecastLoaded(HOME)
        map.loadTwice()
        advance(60_000)
        assertEquals(ForecastMapTimer.Loading, map.loader.timer, "however late the forecast tells")
        map.loads.forecastLoaded(place(1))
        assertEquals(ForecastMapTimer.Loading, map.loader.timer, "the load before it")

        // With the point of a favorite nearby.
        map.loads.forecastLoaded(place(2).copy(longitude = 11.001))
        assertNull(map.loader.timer)
        map.loads.forecastLoaded(place(2))
        assertNull(map.loader.timer, "a refresh right after it")
    }

    @Test
    fun aSavedForecastTakesTheTimerAwayAndShowsNoLoad() = runTest {
        val map = TestMap(this, isSaved = { it == place(3) })
        map.loadTwice()
        map.stopAt(place(4))
        map.stopAt(place(3))

        assertEquals(place(3), map.loaded.last())
        assertNull(map.loader.timer)
    }

    @Test
    fun theNextStopCountsDownOverTheLoadThatWasShown() = runTest {
        val map = TestMap(this)
        map.loadTwice()
        advance(500)
        map.stopAt(place(3))
        assertEquals(waiting(untilMs = 5_000, of = 2_000, first = 2), map.loader.timer)

        map.stopAt(place(2))
        assertEquals(ForecastMapTimer.Loading, map.loader.timer, "back where it loads")
        map.loads.placeOpened()
        map.loader.showPlace(HOME, center = place(2))
        assertNull(map.loader.timer)
    }

    @Test
    fun aMoveInThePauseKeepsTheTimerAndItsFirstSeconds() = runTest {
        val map = TestMap(this)
        repeat(5) { map.stopAt(place(it + 1)); advance(2_000) }
        map.stopAt(place(6))
        val before = assertNotNull(map.loader.timer as? ForecastMapTimer.Waiting)
        assertEquals(5_000, before.totalMs)
        advance(before.endMs - currentTime - 300)
        map.loader.onMapMove()
        assertEquals(before, map.loader.timer)

        // The next stop needs its second, which ends after the pause: the ring goes on, not filled up again.
        map.loader.onMapIdle(place(7))
        runCurrent()
        assertEquals(before.copy(endMs = currentTime + 1_000), map.loader.timer)
        advance(1_000)
        assertEquals(place(7), map.loaded.last())
        assertEquals(ForecastMapTimer.Loading, map.loader.timer)
    }

    @Test
    fun aPauseThatEndsDuringAMoveTakesTheTimerAway() = runTest {
        val map = TestMap(this)
        map.stopAt(place(1))
        advance(1_000)
        map.stopAt(place(2))
        map.loader.onMapMove()
        advance(1_999)
        assertNotNull(map.loader.timer)
        advance(1)
        assertNull(map.loader.timer)

        map.loader.onMapIdle(place(2))
        advance(1_000)
        assertEquals(2, map.loaded.size)
        assertNull(map.loader.timer, "its load did not wait for the pause")
    }

    @Test
    fun aMapThatClosedAndCameBackStandsWhereItsForecastWaits() = runTest {
        val map = TestMap(this)
        map.stopAt(place(1))
        assertEquals(place(1), map.loader.waitingCenter)
        assertFalse(map.loader.showPlace(HOME, center = place(1), isNewMap = true), "it is at the stop")
        advance(1_000)

        assertEquals(listOf(place(1)), map.loaded)
        assertFalse(map.loader.showPlace(place(1), center = place(1), isNewMap = true))
        assertTrue(map.loader.showPlace(place(1), center = place(2), isNewMap = true), "it was left elsewhere")
    }

    @Test
    fun aMapThatGoesHandsItsStopToTheNextOneAtOnce() = runTest {
        val map = TestMap(this, isSaved = { delay(700); false })
        map.loader.onMapMove()
        map.loader.onMapIdle(place(1))
        assertEquals(place(1), map.loader.waitingCenter)
        assertFalse(map.loader.showPlace(HOME, center = place(1), isNewMap = true))
        map.loader.onMapMove()
        map.loader.onMapIdle(place(2))
        advance(10_000)

        assertEquals(listOf(place(2)), map.loaded, "the last stop of both maps")
    }

    /** The second load waits for the pause, under the timer. */
    private fun TestMap.loadTwice() {
        stopAt(place(1))
        scope.advance(1_000)
        stopAt(place(2))
        scope.advance(2_000)
    }

    private fun waiting(untilMs: Long, of: Long, first: Int) = ForecastMapTimer.Waiting(untilMs, of, first)

    private fun TestScope.advance(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    private class TestMap(
        val scope: TestScope,
        isSaved: suspend (ForecastMapLocation) -> Boolean = { false },
        awaitShown: suspend () -> Unit = {},
        val loads: ForecastMapLoads =
            ForecastMapLoads(nowMillis = { scope.testScheduler.currentTime }, isSaved = isSaved),
    ) {
        val loaded = mutableListOf<ForecastMapLocation>()
        var tooClose = 0
        val loader = RestingMapLoader(
            loads = loads,
            scope = scope,
            callbacks = RestingMapCallbacks(
                onLoad = { loaded += it },
                awaitShown = awaitShown,
            ),
        )
        private val runNow = scope::runCurrent

        init {
            loader.onTooClose = { tooClose++ }
            loader.showPlace(HOME, center = HOME)
        }

        fun stopAt(center: ForecastMapLocation) {
            loader.onMapMove()
            loader.onMapIdle(center)
            runNow()
        }
    }

    private companion object {
        val HOME = ForecastMapLocation(latitude = 47.0, longitude = 11.0)

        fun place(number: Int) = HOME.copy(latitude = HOME.latitude + number * 0.1)
    }
}
