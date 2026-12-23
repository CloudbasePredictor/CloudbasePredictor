package com.cloudbasepredictor.web.forecast

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebForecastMapPanelLayoutTest {
    // Forecast area between the app bars at 1280x800, 360x740, 360x640 and 320x568.
    private val contentHeights = listOf(800.dp, 596.dp, 496.dp, 424.dp)

    @Test
    fun chartKeepsMoreRoomThanTheMap() {
        contentHeights.forEach { contentHeight ->
            val map = maxForecastMapHeight(contentHeight)
            val space = WebForecastMapPanelSpace(mapHeight = map, contentHeight = contentHeight)
            val header = if (space.hidesModelPill) 232.dp else 288.dp

            assertTrue(contentHeight - header - map > map, "$contentHeight: map $map")
        }
    }

    @Test
    fun chartInPhoneLandscapeKeepsThreeQuartersAboveTheMap() {
        listOf(320.dp, 360.dp, 390.dp, 430.dp).forEach { contentHeight ->
            val map = maxForecastMapHeight(contentHeight, isPhoneLandscape = true)
            val space = WebForecastMapPanelSpace(map, contentHeight, isPhoneLandscape = true)

            assertTrue(contentHeight - space.height >= map * 2.8f, "$contentHeight: map $map")
            assertFalse(space.hidesModelPill)
        }
    }

    @Test
    fun forecastEndsAboveTheOpenMap() {
        assertEquals(28.dp, WebForecastMapPanelSpace().height)
        assertEquals(128.dp, WebForecastMapPanelSpace(mapHeight = 100.dp).height)
    }

    @Test
    fun modelSelectorLeavesOnlyForAnOpenMapOnAShortScreen() {
        assertTrue(WebForecastMapPanelSpace(mapHeight = 80.dp, contentHeight = 424.dp).hidesModelPill)
        assertFalse(WebForecastMapPanelSpace(mapHeight = 0.dp, contentHeight = 424.dp).hidesModelPill)
        assertFalse(WebForecastMapPanelSpace(mapHeight = 100.dp, contentHeight = 596.dp).hidesModelPill)
    }
}
