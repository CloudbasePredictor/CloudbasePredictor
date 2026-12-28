@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@file:Suppress("MagicNumber")

package com.cloudbasepredictor.web

import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.PlaceLocation
import kotlinx.browser.window
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrowserRouteHistoryTest {
    private val history = BrowserRouteHistory()
    private val start = WebRouteState(WebDestination.Forecast, PlaceLocation(47.0, 11.0))
    private val moves = List(3) { start.copy(location = PlaceLocation(47.1 + it, 11.0)) }

    @AfterTest
    fun allowHistoryCalls() = setHistoryLimit(false)

    @Test
    fun mapMovesShareOneEntryAlsoWhileTheBrowserRefuses() {
        listOf(false, true).forEach { isLimited ->
            openByLink()
            val lengthBefore = window.history.length
            setHistoryLimit(isLimited)
            (listOf(start) + moves).zipWithNext { from, to -> history.write(from, to, isMapMove = true) }

            assertEquals(lengthBefore + 1, window.history.length, "limited: $isLimited")
            assertTrue(history.hasPageBefore)

            // A tap on the map is a page of its own, and the next move starts a new row.
            history.write(moves.last(), start, isMapMove = false)
            history.write(start, moves.first(), isMapMove = true)
            assertEquals(lengthBefore + 3, window.history.length, "limited: $isLimited")
            setHistoryLimit(false)
            // Ends the retry as well.
            history.replace(start)
        }
    }

    @Test
    fun refusedRouteIsWrittenWithItsMarkOnceTheBrowserAllowsIt() {
        openByLink()
        setHistoryLimit(true)
        history.write(start, moves[0], isMapMove = true)
        history.write(moves[0], moves[1], isMapMove = true)
        assertEquals(WebRouteStateCodec.encodeFragment(moves[0]), window.location.hash)
        assertNull(window.history.state)
        assertEquals(moves[1], history.refusedRoute())
        assertFalse(history.isOpenedByUser(), "the change of the hash was its own")
        assertTrue(history.isOpenedByUser())

        setHistoryLimit(false)
        history.replace(moves[1].copy(mode = ForecastMode.WIND))
        assertEquals(WebRouteStateCodec.encodeFragment(moves[1].copy(mode = ForecastMode.WIND)), window.location.hash)
        assertEquals("map-move", window.history.state?.unsafeCast<JsString>()?.toString())
        assertNull(history.refusedRoute())
    }

    @Test
    fun anEntryOpenedByItsAddressIsNewOnlyOnce() {
        openByLink()
        assertTrue(history.isFirstOpenedByAddress())
        assertFalse(history.isFirstOpenedByAddress())
        // Another page load, as after a reload; the entry before may still be another site.
        val reloaded = BrowserRouteHistory()
        assertFalse(reloaded.isFirstOpenedByAddress())
        assertFalse(reloaded.hasPageBefore)

        reloaded.replace(start.copy(mode = ForecastMode.WIND))
        assertFalse(reloaded.isFirstOpenedByAddress())
        reloaded.write(start, moves[0], isMapMove = false)
        assertFalse(reloaded.isFirstOpenedByAddress(), "opened in the app")
        assertTrue(reloaded.hasPageBefore)
    }

    private fun openByLink() {
        window.history.pushState(null, "", WebRouteStateCodec.encodeFragment(start))
        assertFalse(history.hasPageBefore)
    }
}

@Suppress("UnusedParameter")
private fun setHistoryLimit(isReached: Boolean): Unit = js(
    """{
        for (const name of ["pushState", "replaceState"]) {
            if (isReached) history[name] = () => { throw new DOMException("Limit", "SecurityError"); };
            else delete history[name];
        }
    }""",
)
