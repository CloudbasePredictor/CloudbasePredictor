package com.cloudbasepredictor.ui.panes

import com.cloudbasepredictor.ui.screens.forecast.ForecastControls
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class WindowLayoutTest {
    @Test
    fun phoneInPortraitHasNeitherRailNorPanes() {
        listOf(320f to 568f, 360f to 740f, 412f to 915f, 599f to 960f).forEach { (width, height) ->
            assertEquals(
                WindowLayout(hasNavigationRail = false, isShort = false, arrangement = null),
                windowLayout(width, height),
                "$width x $height",
            )
        }
    }

    @Test
    fun phoneInLandscapeHasRoomForBothPanesSideBySide() {
        listOf(640f to 320f, 667f to 375f, 740f to 360f, 800f to 360f, 932f to 430f, 740f to 479f)
            .forEach { (width, height) ->
                assertEquals(
                    WindowLayout(hasNavigationRail = true, isShort = true, arrangement = PaneArrangement.SHORT),
                    windowLayout(width, height),
                    "$width x $height",
                )
            }
    }

    @Test
    fun smallestPhoneInLandscapeShowsOnePaneAtATime() {
        assertEquals(
            WindowLayout(hasNavigationRail = true, isShort = true, arrangement = null),
            windowLayout(568f, 320f),
        )
    }

    @Test
    fun lowWindowsTooNarrowForAChartBesideTheControlsHaveNoRail() {
        listOf(412f to 400f, 500f to 440f, 559f to 320f, 430f to 430f).forEach { (width, height) ->
            assertEquals(false, windowLayout(width, height).hasNavigationRail, "$width x $height")
        }
    }

    @Test
    fun splitScreenOfAPhoneHasTheControlsInOneRow() {
        // Halves of phones of 731, 914, 800, 640 and 568 dp, and one beside a wider neighbour.
        listOf(411f to 360f, 411f to 453f, 360f to 395f, 360f to 315f, 320f to 280f, 500f to 440f)
            .forEach { (width, height) ->
                assertEquals(ForecastControls.ONE_ROW, controls(width, height), "$width x $height")
            }
    }

    @Test
    fun phoneInPortraitHasTheControlsAroundTheChart_alsoInABrowser() {
        // The last three leave out the bars of the browser.
        listOf(320f to 568f, 360f to 640f, 411f to 731f, 411f to 560f, 320f to 454f, 375f to 548f, 360f to 512f)
            .forEach { (width, height) ->
                assertEquals(ForecastControls.AROUND_CHART, controls(width, height), "$width x $height")
            }
    }

    private fun controls(width: Float, height: Float): ForecastControls =
        windowLayout(width, height).forecastControls(VisiblePanes(forecast = true, map = false))

    @Test
    fun uprightTabletsStackThePanes() {
        listOf(600f to 960f, 673f to 841f, 800f to 1280f, 1024f to 1366f).forEach { (width, height) ->
            assertEquals(PaneArrangement.STACKED, windowLayout(width, height).arrangement, "$width x $height")
        }
    }

    @Test
    fun wideWindowsHaveThePanesSideBySide() {
        listOf(1024f to 768f, 841f to 673f, 1280f to 800f, 1920f to 1080f, 1280f to 450f, 1000f to 1000f)
            .forEach { (width, height) ->
                val layout = windowLayout(width, height)
                assertEquals(PaneArrangement.BESIDE, layout.arrangement, "$width x $height")
                assertEquals(false, layout.isShort, "$width x $height")
            }
    }

    @Test
    fun windowTooNarrowForTwoColumnsFallsBackToWhatFits() {
        assertEquals(PaneArrangement.STACKED, windowLayout(700f, 650f).arrangement)
        assertEquals(null, windowLayout(700f, 500f).arrangement)
    }

    @Test
    fun arrangementsKeepBothPanesAboveTheirMinimum() {
        for (width in 560..1400 step 10) {
            for (height in 320..1400 step 20) {
                val arrangement = windowLayout(width.toFloat(), height.toFloat()).arrangement ?: continue
                val length = if (arrangement.isSideBySide) width - NAVIGATION_RAIL_WIDTH_DP else height.toFloat()
                val room = length - PANE_BORDER_DP
                for (share in listOf(0f, arrangement.defaultShare, 1f)) {
                    val forecast = arrangement.forecastSize(share, room)
                    assertTrue(forecast >= 320f && room - forecast >= 200f, "$width x $height, $share: $forecast")
                }
            }
        }
    }

    @Test
    fun defaultSplitGivesTheForecastTheLargerPart() {
        assertEquals(705.6f, PaneArrangement.BESIDE.forecastSize(0.6f, room = 1176f), 0.1f)
        assertEquals(816.4f, PaneArrangement.STACKED.forecastSize(0.65f, room = 1256f), 0.1f)
    }

    @Test
    fun sharesNameTheReachablePart() {
        val shares = PaneArrangement.BESIDE.shares(room = 1000f)
        assertEquals(0.36f, shares.start, 0.001f)
        assertEquals(0.72f, shares.endInclusive, 0.001f)
        assertEquals(0f..1f, PaneArrangement.BESIDE.shares(room = 0f))
    }

    @Test
    fun oneOfThePanesIsAlwaysVisible() {
        val wide = windowLayout(1280f, 800f)
        val single = windowLayout(700f, 500f)
        assertEquals(VisiblePanes(forecast = true, map = true), wide.visiblePanes(true, true))
        assertEquals(VisiblePanes(forecast = true, map = false), wide.visiblePanes(true, false))
        assertEquals(VisiblePanes(forecast = false, map = true), wide.visiblePanes(false, false))
        assertEquals(VisiblePanes(forecast = true, map = false), single.visiblePanes(true, true))
        assertEquals(VisiblePanes(forecast = false, map = true), single.visiblePanes(false, true))
        val phone = windowLayout(800f, 360f)
        assertEquals(VisiblePanes(forecast = false, map = true), phone.visiblePanes(true, false, hasPlace = false))
        assertEquals(VisiblePanes(forecast = true, map = true), wide.visiblePanes(true, true, hasPlace = false))
        assertFailsWith<IllegalArgumentException> { VisiblePanes(forecast = false, map = false) }
    }

    @Test
    fun theRailHighlightsOnePage_andOnlyThePanelBesideItCloses() {
        val both = VisiblePanes(forecast = true, map = true)
        assertEquals(MainNavigationItem.FORECAST, both.page(hasPlace = true))
        assertTrue(both.canClose(MainNavigationItem.MAP, hasPlace = true))
        assertTrue(!both.canClose(MainNavigationItem.FORECAST, hasPlace = true))

        // Without a place the forecast is only a prompt beside the map, which is the page then.
        assertEquals(MainNavigationItem.MAP, both.page(hasPlace = false))
        assertTrue(both.canClose(MainNavigationItem.FORECAST, hasPlace = false))
        assertTrue(!both.canClose(MainNavigationItem.MAP, hasPlace = false))

        // A pane alone is the page and has nothing to close.
        for (alone in listOf(VisiblePanes(forecast = true, map = false), VisiblePanes(forecast = false, map = true))) {
            val page = if (alone.forecast) MainNavigationItem.FORECAST else MainNavigationItem.MAP
            for (hasPlace in listOf(true, false)) {
                assertEquals(page, alone.page(hasPlace))
                assertTrue(MainNavigationItem.entries.none { alone.canClose(it, hasPlace) })
            }
        }
    }
}
