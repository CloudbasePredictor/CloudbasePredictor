package com.cloudbasepredictor.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.ui.components.MapTestTags.ATTRIBUTION_OVERLAY
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.screens.map.MapChrome
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val WINDOW_TAG = "window"
private val NAVIGATION_BAR = 48.dp
private val TEXT_PADDING = 3.dp
private val GESTURE_BAR = 24.dp
private const val TALL_CARD_TAG = "tall_card"
private const val SWIPES = 6
private val DRAG = 100.dp

@RunWith(AndroidJUnit4::class)
class MapAttributionOverlayTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun mapAttributionOverlay_showsCompactAttribution() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                MapAttributionOverlay()
            }
        }

        composeRule.onNodeWithText("© OpenMapTiles · © OpenStreetMap")
            .assertIsDisplayed()
        composeRule.onNodeWithTag(ATTRIBUTION_OVERLAY)
            .assertIsDisplayed()
    }

    /** On a narrow phone with large text the credits wrap whole instead of shrinking or being cut. */
    @Test
    fun mapAttributionStrip_wrapsAtLargeFont_withoutShrinking() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(1.3f)) {
                CloudbasePredictorTheme {
                    MapAttributionStrip(text = PreviewData.mapAttributionText, modifier = Modifier.width(320.dp))
                }
            }
        }

        val layout = textLayout()
        assertTrue("${layout.lineCount} lines", layout.lineCount > 1)
        assertFalse(layout.isLineEllipsized(layout.lineCount - 1))
        val fontSize = layout.layoutInput.style.fontSize
        assertTrue("font $fontSize", fontSize.value >= 10f)
        assertTrue(layout.layoutInput.text.text == PreviewData.mapAttributionText)
    }

    /**
     * Where a tall card leaves the credits a single line, in a narrow pane at font scale 2, the rest
     * stays reachable: a screen reader reads all of it, a drag scrolls to its end, and a tap opens the
     * full credits. The credits are required by the map's licences.
     */
    @Test
    fun mapAttributionStrip_keepsCutCreditsReachable() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) {
                CloudbasePredictorTheme {
                    val textInsets = WindowInsets(bottom = GESTURE_BAR)
                    Box(Modifier.size(214.dp, 360.dp).testTag(WINDOW_TAG)) {
                        MapChrome(
                            mapLayer = MapLayerPreference.OPENFREEMAP,
                            bearing = 0.0,
                            onFavoritesClick = {},
                            onSettingsClick = {},
                            onNearMeClick = {},
                            onResetNorthClick = {},
                            onMapLayerSelected = {},
                            card = { Box(Modifier.fillMaxWidth().height(400.dp).testTag(TALL_CARD_TAG)) },
                            attribution = {
                                MapAttributionStrip(
                                    text = PreviewData.mapAttributionText,
                                    detailText = PreviewData.mapAttributionDetailText,
                                    textInsets = textInsets,
                                )
                            },
                            attributionMinHeight = mapAttributionStripMinHeight(textInsets),
                        )
                    }
                }
            }
        }
        // The text carries its scroll: the node is the visible part, the range what lies below it.
        fun scrollRange() = composeRule.onNodeWithText(PreviewData.mapAttributionText, useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue("the credits are not cut, so this case proves nothing", scrollRange().maxValue() > 0f)

        // A screen reader gets the whole text from the strip.
        composeRule.onNodeWithTag(ATTRIBUTION_OVERLAY).assert(hasText(PreviewData.mapAttributionText))

        // A drag scrolls the text to its end. It starts on the visible line, not on the bar below it.
        repeat(SWIPES) {
            composeRule.onNodeWithText(PreviewData.mapAttributionText, useUnmergedTree = true)
                .performTouchInput { swipeUp(startY = centerY, endY = centerY - DRAG.toPx()) }
        }
        composeRule.waitForIdle()
        val range = scrollRange()
        assertEquals("the drag stops before the end of the credits", range.maxValue(), range.value(), 0.5f)

        // A tap opens the full credits.
        composeRule.onNodeWithTag(ATTRIBUTION_OVERLAY).performClick()
        composeRule.onNodeWithText(PreviewData.mapAttributionDetailText).assertIsDisplayed()
    }

    /** The band follows the theme, and its text keeps WCAG AA contrast over a white or a black map. */
    @Test
    fun mapAttributionStrip_keepsContrastInBothThemes() {
        val colors = mutableMapOf<Boolean, Pair<Color, Color>>()
        composeRule.setContent {
            for (dark in listOf(false, true)) {
                CloudbasePredictorTheme(darkTheme = dark) {
                    colors[dark] = MaterialTheme.colorScheme.onSurface to MaterialTheme.colorScheme.surface
                }
            }
        }
        composeRule.waitForIdle()

        colors.forEach { (dark, colorPair) ->
            val (text, band) = colorPair
            for (map in listOf(Color.White, Color.Black)) {
                val background = band.copy(alpha = MAP_ATTRIBUTION_STRIP_ALPHA).compositeOver(map)
                val ratio = contrast(text, background)
                assertTrue("dark=$dark over $map: $ratio", ratio >= 4.5f)
            }
        }
    }

    /**
     * The strip reaches the bottom of the window behind the navigation bar, and only its text keeps
     * clear of the bar; without a bar the text sits at the very bottom. The map buttons stay above it.
     */
    @Test
    fun mapAttributionStrip_reachesTheBottomEdge_withItsTextAboveTheNavigationBar() {
        var navigationBar by mutableStateOf(NAVIGATION_BAR)
        composeRule.setContent {
            CloudbasePredictorTheme {
                Box(Modifier.size(360.dp, 640.dp).testTag(WINDOW_TAG)) {
                    MapChrome(
                        mapLayer = MapLayerPreference.OPENFREEMAP,
                        bearing = 0.0,
                        onFavoritesClick = {},
                        onSettingsClick = {},
                        onNearMeClick = {},
                        onResetNorthClick = {},
                        onMapLayerSelected = {},
                        attribution = {
                            MapAttributionStrip(
                                text = PreviewData.mapAttributionText,
                                textInsets = WindowInsets(bottom = navigationBar),
                            )
                        },
                    )
                }
            }
        }

        for (bar in listOf(NAVIGATION_BAR, 0.dp)) {
            navigationBar = bar
            composeRule.waitForIdle()
            val window = composeRule.onNodeWithTag(WINDOW_TAG).getUnclippedBoundsInRoot()
            val strip = composeRule.onNodeWithTag(ATTRIBUTION_OVERLAY).getUnclippedBoundsInRoot()
            val text = composeRule.onNodeWithText(PreviewData.mapAttributionText, useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            val location = composeRule.onNodeWithTag(MapTestTags.NEAR_ME_BUTTON).getUnclippedBoundsInRoot()
            assertEquals("bar $bar: strip bottom", window.bottom.value, strip.bottom.value, 0.5f)
            assertTrue(
                "bar $bar: text ends at ${text.bottom}, the bar starts at ${window.bottom - bar}",
                text.bottom <= window.bottom - bar + 0.5.dp,
            )
            assertTrue(
                "bar $bar: text ends at ${text.bottom}, more than its padding above ${window.bottom - bar}",
                text.bottom >= window.bottom - bar - TEXT_PADDING - 0.5.dp,
            )
            assertTrue("bar $bar: the location button reaches into the strip", location.bottom <= strip.top + 0.5.dp)
        }
    }

    private fun textLayout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(PreviewData.mapAttributionText)
            .fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }
}
