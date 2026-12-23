package com.cloudbasepredictor.web.presentation

import kotlin.test.Test
import kotlin.test.assertEquals

class ResponsiveDestinationLayoutTest {
    @Test
    fun navigationChangesFromBottomBarToRailAtTheWideBreakpoint() {
        assertEquals(false, usesNavigationRail(NAVIGATION_RAIL_MIN_WIDTH_DP - 1f, isPhoneLandscape = false))
        assertEquals(true, usesNavigationRail(NAVIGATION_RAIL_MIN_WIDTH_DP, isPhoneLandscape = false))
        assertEquals(true, usesNavigationRail(NAVIGATION_RAIL_MIN_WIDTH_DP + 1f, isPhoneLandscape = false))
    }

    @Test
    fun phonesInLandscapeUseTheRail() {
        val phones = listOf(568f to 320f, 640f to 320f) +
            listOf(667f to 375f, 740f to 360f, 844f to 390f, 932f to 430f, 740f to 479f)

        phones.forEach { (width, height) ->
            assertEquals(true, isPhoneLandscape(width, height), "$width x $height")
            assertEquals(true, usesNavigationRail(width, isPhoneLandscape = true))
        }
    }

    @Test
    fun portraitTabletAndDesktopKeepTheirLayout() {
        val others = listOf(320f to 568f, 360f to 740f, 430f to 430f, 740f to 480f, 1024f to 768f, 1280f to 450f)

        others.forEach { (width, height) ->
            assertEquals(false, isPhoneLandscape(width, height), "$width x $height")
        }
    }

    @Test
    fun lowWindowsTooNarrowForAChartBesideTheControlsStayInPortrait() {
        listOf(412f to 400f, 500f to 440f, 559f to 320f).forEach { (width, height) ->
            assertEquals(false, isPhoneLandscape(width, height), "$width x $height")
        }
        assertEquals(true, isPhoneLandscape(PHONE_LANDSCAPE_MIN_WIDTH_DP, availableHeightDp = 320f))
    }

    @Test
    fun onlyPhoneWidthsHideTheTitleRowOfTheForecast() {
        listOf(320f, 360f, 430f, 599f).forEach { assertEquals(true, hidesForecastTitleRow(it), "$it") }
        listOf(600f, 768f, 1280f).forEach { assertEquals(false, hidesForecastTitleRow(it), "$it") }
    }

    @Test
    fun columnSelectionChangesAtTheResponsiveBreakpoint() {
        assertEquals(1, destinationColumnCount(TWO_COLUMN_MIN_WIDTH_DP - 1f))
        assertEquals(2, destinationColumnCount(TWO_COLUMN_MIN_WIDTH_DP))
        assertEquals(2, destinationColumnCount(TWO_COLUMN_MIN_WIDTH_DP + 1f))
    }

    @Test
    fun destinationRowsPreserveOrderAndRetainTheShortFinalRow() {
        assertEquals(
            listOf(listOf("a", "b"), listOf("c")),
            destinationRows(listOf("a", "b", "c"), columnCount = 2),
        )
        assertEquals(
            listOf(listOf("a"), listOf("b")),
            destinationRows(listOf("a", "b"), columnCount = 0),
        )
    }
}
