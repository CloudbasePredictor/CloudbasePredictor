package com.cloudbasepredictor.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.components.MapTestTags.ATTRIBUTION_OVERLAY
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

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
        assertFalse(layout.hasVisualOverflow)
        assertFalse(layout.isLineEllipsized(layout.lineCount - 1))
        val fontSize = layout.layoutInput.style.fontSize
        assertTrue("font $fontSize", fontSize.value >= 10f)
        assertTrue(layout.layoutInput.text.text == PreviewData.mapAttributionText)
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
