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
        assertEquals(ForecastMapWait(leftMs = 2_000, totalMs = 2_000), map.wait)
        advance(1_999)
        assertEquals(1, map.loaded.size)
        advance(1)

        assertEquals(listOf(place(1), place(2)), map.loaded)
        assertNull(map.wait)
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
    fun cancelEndsTheWait() = runTest {
        val map = TestMap(this)
        map.stopAt(place(1))
        runCurrent()
        assertNotNull(map.wait)
        map.loader.cancel()

        assertNull(map.wait)
        advance(10_000)
        assertTrue(map.loaded.isEmpty())
    }

    @Test
    fun theEndOfTheMapEndsTheWait() = runTest {
        val mapScope = TestScope(testScheduler)
        val map = TestMap(mapScope)
        map.stopAt(place(1))
        runCurrent()
        mapScope.cancel()
        advance(10_000)

        assertTrue(map.loaded.isEmpty())
    }

    @Test
    fun aPlaceOpenedOnPurposeTakesTheWaitAway() = runTest {
        val map = TestMap(this)
        map.stopAt(place(1))
        advance(500)
        assertTrue(map.loader.showPlace(place(3), center = place(1)))

        assertNull(map.wait)
        advance(10_000)
        assertTrue(map.loaded.isEmpty())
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
        assertTrue(map.loaded.isEmpty())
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

        assertEquals(ForecastMapWait(leftMs = 2_000, totalMs = 2_000), pane.wait)
        advance(2_000)
    }

    private fun TestScope.advance(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    private class TestMap(
        scope: TestScope,
        isSaved: suspend (ForecastMapLocation) -> Boolean = { false },
        awaitShown: suspend () -> Unit = {},
        loads: ForecastMapLoads = ForecastMapLoads(nowMillis = { scope.testScheduler.currentTime }, isSaved = isSaved),
    ) {
        val loaded = mutableListOf<ForecastMapLocation>()
        var wait: ForecastMapWait? = null
        var tooClose = 0
        val loader = RestingMapLoader(
            loads = loads,
            scope = scope,
            callbacks = RestingMapCallbacks(
                onWaitChanged = { wait = it },
                onTooClose = { tooClose++ },
                onLoad = { loaded += it },
                awaitShown = awaitShown,
            ),
        )
        private val runNow = scope::runCurrent

        init {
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
