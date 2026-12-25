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
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The buttons over the map take touches up to 24 dp from their centers instead of the map, 8 dp apart. */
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
                onCurrentLocationClick = { clicks += MapTestTags.CURRENT_LOCATION_BUTTON },
                onResetNorthClick = { clicks += MapTestTags.NORTH_BUTTON },
                onMapLayerSelected = {},
            )
        }

        val buttons = listOf(
            MapTestTags.FAVORITES_CHIP,
            MapTestTags.SETTINGS_BUTTON,
            MapTestTags.CURRENT_LOCATION_BUTTON,
            MapTestTags.NORTH_BUTTON,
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
                onCurrentLocationClick = {},
                onResetNorthClick = {},
                onMapLayerSelected = {},
            )
        }

        val root = composeRule.onNodeWithTag(MAP).fetchSemanticsNode().boundsInRoot
        val edge = with(composeRule.density) { 12.dp.toPx() }
        val location = touchArea(MapTestTags.CURRENT_LOCATION_BUTTON)
        val layer = touchArea(MapTestTags.LAYER_BUTTON)
        val north = touchArea(MapTestTags.NORTH_BUTTON)
        listOf(location, layer, north).forEach { area ->
            assertEquals("right edge of $area", root.right - edge, area.right, 1f)
            assertTrue("$area is in the lower half of $root", area.top > root.center.y)
        }
        assertTrue("north above the layers", north.bottom < layer.top)
        assertTrue("layers above the location", layer.bottom < location.top)
        // The favorites chip and settings stay at the top.
        assertTrue(touchArea(MapTestTags.SETTINGS_BUTTON).bottom < root.center.y)
        assertTrue(touchArea(MapTestTags.FAVORITES_CHIP).bottom < root.center.y)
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
