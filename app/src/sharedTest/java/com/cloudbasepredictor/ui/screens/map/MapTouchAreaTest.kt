package com.cloudbasepredictor.ui.screens.map

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The buttons over the map take touches up to 24 dp from their centers instead of the map, 8 dp apart; an
 * off zoom button too.
 */
@RunWith(AndroidJUnit4::class)
class MapTouchAreaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val clicks = mutableListOf<String>()

    @Test
    fun mapButtons_take48Dp_andKeepTheirTargetsApart() {
        showOverMap {
            MapChrome(
                mapLayer = MapLayerPreference.OPENFREEMAP,
                bearing = 32.0,
                onFavoritesClick = { clicks += MapTestTags.FAVORITES_CHIP },
                onSettingsClick = { clicks += MapTestTags.SETTINGS_BUTTON },
                onNearMeClick = { clicks += MapTestTags.NEAR_ME_BUTTON },
                onResetNorthClick = { clicks += MapTestTags.NORTH_BUTTON },
                onMapLayerSelected = {},
                zoom = MapZoomControls(
                    canZoomIn = true,
                    canZoomOut = true,
                    onZoomIn = { clicks += MapTestTags.ZOOM_IN_BUTTON },
                    onZoomOut = { clicks += MapTestTags.ZOOM_OUT_BUTTON },
                ),
            )
        }

        val buttons = listOf(
            MapTestTags.FAVORITES_CHIP,
            MapTestTags.SETTINGS_BUTTON,
            MapTestTags.NEAR_ME_BUTTON,
            MapTestTags.NORTH_BUTTON,
            MapTestTags.ZOOM_IN_BUTTON,
            MapTestTags.ZOOM_OUT_BUTTON,
        )
        buttons.forEach(::assertTakes48Dp)

        val gap = with(composeRule.density) { 8.dp.toPx() } - 1f
        val areas = (buttons + MapTestTags.LAYER_BUTTON).map(::touchArea)
        areas.forEachIndexed { index, area ->
            areas.drop(index + 1).forEach { other ->
                val isClose = area.inflate(gap / 2).overlaps(other.inflate(gap / 2))
                assertFalse("$area is closer than 8 dp to $other", isClose)
            }
        }
    }

    @Test
    fun mapButtons_standAtTheBottomRight_withTheLocationLowest() {
        showOverMap {
            MapChrome(
                mapLayer = MapLayerPreference.OPENFREEMAP,
                bearing = 32.0,
                onFavoritesClick = {},
                onSettingsClick = {},
                onNearMeClick = {},
                onResetNorthClick = {},
                onMapLayerSelected = {},
            )
        }

        val root = composeRule.onNodeWithTag(MAP).fetchSemanticsNode().boundsInRoot
        val edge = with(composeRule.density) { 12.dp.toPx() }
        val location = touchArea(MapTestTags.NEAR_ME_BUTTON)
        val layer = touchArea(MapTestTags.LAYER_BUTTON)
        val north = touchArea(MapTestTags.NORTH_BUTTON)
        val zoomIn = touchArea(MapTestTags.ZOOM_IN_BUTTON)
        val zoomOut = touchArea(MapTestTags.ZOOM_OUT_BUTTON)
        listOf(location, zoomOut, zoomIn, layer, north).forEach { area ->
            assertEquals("right edge of $area", root.right - edge, area.right, 1f)
            assertTrue("$area is in the lower half of $root", area.top > root.center.y)
        }
        assertTrue("north above the layers", north.bottom < layer.top)
        assertTrue("layers above +", layer.bottom < zoomIn.top)
        assertTrue("+ above −", zoomIn.bottom < zoomOut.top)
        assertTrue("− above the location", zoomOut.bottom < location.top)
        // The favorites chip and settings stay at the top.
        assertTrue(touchArea(MapTestTags.SETTINGS_BUTTON).bottom < root.center.y)
        assertTrue(touchArea(MapTestTags.FAVORITES_CHIP).bottom < root.center.y)
    }

    /** At the closest level + is off, says so, and a tap on it neither zooms nor chooses a place on the map. */
    @Test
    fun offZoomButton_takesItsTouchesFromTheMap() {
        showOverMap {
            MapChrome(
                mapLayer = MapLayerPreference.OPENFREEMAP,
                bearing = 0.0,
                onFavoritesClick = {},
                onSettingsClick = {},
                onNearMeClick = {},
                onResetNorthClick = {},
                onMapLayerSelected = {},
                zoom = MapZoomControls(
                    canZoomIn = false,
                    canZoomOut = true,
                    onZoomIn = { clicks += MapTestTags.ZOOM_IN_BUTTON },
                    onZoomOut = { clicks += MapTestTags.ZOOM_OUT_BUTTON },
                ),
            )
        }

        composeRule.onNodeWithTag(MapTestTags.ZOOM_IN_BUTTON).assertIsNotEnabled()
        composeRule.onNodeWithTag(MapTestTags.ZOOM_OUT_BUTTON).assertIsEnabled()
        val center = composeRule.onNodeWithTag(MapTestTags.ZOOM_IN_BUTTON).fetchSemanticsNode().boundsInRoot.center
        (SIDES.map { center + it * with(composeRule.density) { 20.dp.toPx() } } + center).forEach { point ->
            composeRule.onNodeWithTag(MAP).performTouchInput { click(point) }
        }
        composeRule.waitForIdle()
        assertEquals(emptyList<String>(), clicks)
    }

    private fun showOverMap(content: @Composable () -> Unit) {
        composeRule.setContent {
            CloudbasePredictorTheme {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().testTag(MAP).clickable { clicks += MAP })
                    content()
                }
            }
        }
    }

    /** Touches 23 dp from the center, on every side, reach the button. */
    private fun assertTakes48Dp(tag: String) {
        val center = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.center
        val root = composeRule.onNodeWithTag(MAP)
        SIDES.forEach { side ->
            clicks.clear()
            root.performTouchInput { click(center + side * 23.dp.toPx()) }
            composeRule.waitForIdle()
            assertEquals("Touch at $side of $tag", listOf(tag), clicks)
        }
    }

    private fun touchArea(tag: String): Rect =
        composeRule.onNodeWithTag(tag).fetchSemanticsNode().touchBoundsInRoot

    private companion object {
        const val MAP = "map"
        val SIDES = listOf(Offset(-1f, 0f), Offset(1f, 0f), Offset(0f, -1f), Offset(0f, 1f))
    }
}
