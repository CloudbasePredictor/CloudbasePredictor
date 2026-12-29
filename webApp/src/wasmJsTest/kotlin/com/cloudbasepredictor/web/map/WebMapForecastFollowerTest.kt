@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import com.cloudbasepredictor.ui.panes.RestingMapCallbacks
import com.cloudbasepredictor.ui.panes.RestingMapLoader
import com.cloudbasepredictor.web.i18n.webStringsFor
import com.cloudbasepredictor.data.language.AppLanguage
import kotlinx.browser.document
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.w3c.dom.HTMLElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** With a map that moves only when the test says so. */
@OptIn(ExperimentalCoroutinesApi::class)
class WebMapForecastFollowerTest {
    @Test
    fun theForecastFollowsTheUserAndNotTheFlightsOfTheApp() = followerTest {
        follower.follow(place(2), map)
        assertEquals(1, map.flights())
        map.moveTo(HOME.latitude + STEP / 2, HOME.longitude)
        map.fire("resize")
        assertEquals(2, map.flights(), "a map of another size flies on anew")
        map.land()
        map.fire("resize")
        pass(LONG)
        assertTrue(loaded.isEmpty(), "the map flew to the forecast")

        userMovesTo(place(1))
        pass(REST)
        assertEquals(listOf(place(1)), loaded)
        follower.follow(place(1), map)
        assertEquals(2, map.flights(), "the map is there")
    }

    @Test
    fun aFlightThatIsCutShortIsNoStop() = followerTest {
        follower.follow(place(2), map)
        map.moveTo(HOME.latitude + STEP / 2, HOME.longitude)
        map.stop()
        repeat(2) {
            // As MapLibre tells of a new size.
            map.fire("movestart")
            map.fire("resize")
            map.fire("moveend")
        }
        assertEquals(1, map.flights(), "it goes on no more")
        pass(LONG)
        assertTrue(loaded.isEmpty(), "only the size of the map changed")

        val cut = HOME.copy(latitude = HOME.latitude + STEP / 2)
        userMovesTo(place(-1))
        userMovesTo(cut)
        pass(REST)
        assertEquals(listOf(cut), loaded, "the user moved it away and back")
        follower.follow(cut, map)
        follower.follow(place(1), map)
        follower.release(map)
        pass(LONG)

        assertEquals(listOf(cut), loaded, "it was on its way to the forecast")
    }

    @Test
    fun aTapThatFliesByItselfNeedsNoSecondFlight() = followerTest {
        follower.flyTo(map, place(1).toMapLocation(), CLOSE_ZOOM)
        follower.flyTo(map, place(2).toMapLocation(), CLOSE_ZOOM)
        follower.follow(place(2), map)

        assertEquals(2, map.flights(), "the end of the first flight is not that of the second")
    }

    @Test
    fun openingTheShownPlaceAgainEndsTheWaitAndFliesBack() = followerTest {
        userMovesTo(place(1))
        loads.placeOpened()
        follower.follow(HOME, map)
        assertEquals(1, map.flights())
        map.land()
        pass(LONG)

        assertTrue(loaded.isEmpty())
    }

    @Test
    fun theWaitGoesOnWithoutTheMap() = followerTest {
        userMovesTo(place(1))
        follower.release(map)
        assertEquals(place(1).latitude, follower.waitingCenter?.latitude, "where a new map stands")
        pass(REST)

        assertEquals(listOf(place(1)), loaded)
        assertNull(follower.waitingCenter)
    }

    @Test
    fun aNewMapPaneTakesTheWaitOver() = followerTest {
        userMovesTo(place(1))
        follower.release(map)
        val next = follower()
        assertEquals(place(1).latitude, next.waitingCenter?.latitude, "where it is made, before it follows")
        next.follow(HOME, map)
        assertEquals(0, map.flights(), "it opened at the stop")
        assertNotNull(next.waitingCenter)
        pass(REST)

        assertEquals(listOf(place(1)), loaded)
        map.moveTo(HOME.latitude, HOME.longitude)
        follower().follow(place(1), map)
        assertEquals(1, map.flights(), "it opened elsewhere")
    }

    @Test
    fun aPlaceOpenedWithoutTheMapEndsTheWait() = followerTest {
        userMovesTo(place(1))
        follower.release(map)
        follower.follow(place(2), map = null)
        pass(LONG)

        assertTrue(loaded.isEmpty())
    }

    @Test
    fun aMapThatGoesDuringAFlightToTheDeviceStopsThere() = followerTest {
        userMovesTo(place(1))
        follower.flyTo(map, place(-1).toMapLocation(), CLOSE_ZOOM)
        map.moveTo(place(2).latitude, place(2).longitude)
        follower.release(map)
        pass(REST)

        assertEquals(listOf(place(2)), loaded)
    }

    @Test
    fun aMapThatIsMadeAnewKeepsTheWait() = followerTest {
        userMovesTo(place(1))
        follower.onMapGone(map)
        follower.follow(HOME, map)
        assertEquals(0, map.flights(), "it stands at the stop")
        pass(REST)

        assertEquals(listOf(place(1)), loaded)
    }

    @Test
    fun aShortMoveIsExplainedUntilTheNextOne() = followerTest {
        userMovesTo(HOME.copy(latitude = HOME.latitude + A_FEW_METERS))
        assertEquals(1, messages.size)
        map.fire("dragstart")

        assertTrue(messages.isEmpty())
    }

    private fun followerTest(block: suspend Followed.() -> Unit) = runTest { Followed(this).block() }

    private class Followed(private val scope: TestScope) {
        val loaded = mutableListOf<PlaceLocation>()
        val messages = mutableListOf<String>()
        val loads = ForecastMapLoads(nowMillis = { scope.currentTime })
        val map = fakeMap(HOME.latitude, HOME.longitude)
        private val loader = RestingMapLoader(
            loads,
            scope,
            RestingMapCallbacks(onLoad = { loaded += PlaceLocation(it.latitude, it.longitude) }),
        )
        val follower = follower()

        init {
            follower.attach(document.createElement("div") as HTMLElement, messages::add) { messages.remove(it) }
            follower.listenTo(map)
            follower.follow(HOME, map)
        }

        /** That of another map with the same forecast. */
        fun follower() =
            WebMapForecastFollower({ webStringsFor(AppLanguage.ENGLISH) }) { loader }

        fun userMovesTo(place: PlaceLocation) {
            map.fire("movestart")
            map.moveTo(place.latitude, place.longitude)
            map.fire("moveend")
            scope.runCurrent()
        }

        fun pass(millis: Long) {
            scope.advanceTimeBy(millis)
            scope.runCurrent()
        }
    }

    private companion object {
        val HOME = PlaceLocation(latitude = 47.0, longitude = 11.0)
        const val STEP = 0.1
        const val CLOSE_ZOOM = 12.0
        const val A_FEW_METERS = 0.001
        const val REST = 1_000L
        const val LONG = 20_000L

        fun place(number: Int) = PlaceLocation(HOME.latitude + number * STEP, HOME.longitude)
    }
}

private external interface FakeMap : MapLibreMap {
    fun fire(type: String)
    fun moveTo(latitude: Double, longitude: Double)
    fun flights(): Int

    /** Ends the last flight where it is. */
    fun stop()

    /** Ends the last flight at its target. */
    fun land()
}

@Suppress("UnusedParameter")
private fun fakeMap(latitude: Double, longitude: Double): FakeMap = js(
    """({
        listeners: {}, center: { lat: latitude, lng: longitude }, targets: [], flying: false,
        on(type, listener) { this.listeners[type] = listener; return { unsubscribe() {} }; },
        fire(type) { if (this.listeners[type]) this.listeners[type]({}); },
        moveTo(lat, lng) { this.center = { lat: lat, lng: lng }; },
        flyTo(options) {
            this.stop();
            this.targets.push(options.center);
            this.flying = true;
            this.fire("movestart");
            return this;
        },
        stop() { if (this.flying) { this.flying = false; this.fire("moveend"); } return this; },
        land() { const [lng, lat] = this.targets.at(-1); this.moveTo(lat, lng); this.stop(); },
        flights() { return this.targets.length; },
        getCenter() { return this.center; },
        getZoom() { return 10; }
    })""",
)
