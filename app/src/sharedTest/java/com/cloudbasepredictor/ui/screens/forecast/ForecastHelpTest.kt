package com.cloudbasepredictor.ui.screens.forecast

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The legend of the help names what the chart draws. */
@RunWith(AndroidJUnit4::class)
class ForecastHelpTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theThermalTopHasASampleOfItsLineAndOneOfTheHatchOfItsUncertainty() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastHelpContent(
                    uiState = ForecastPreviewData.stateForMode(ForecastMode.THERMIC),
                    strings = ForecastPreviewData.helpStrings,
                    formatDateTime = { "" },
                )
            }
        }

        val line = sampleColors("Orange line - expected thermal top")
        val hatch = sampleColors("Orange hatch - thermal-top uncertainty")

        assertTrue("the line is solid orange", THERMAL_TOP in line)
        assertEquals("the hatch has no solid line", false, THERMAL_TOP in hatch)
        assertTrue("the hatch has a fill and its strokes", hatch.size > 2)
    }

    /** The colors of the sample before the legend entry [text]. */
    private fun sampleColors(text: String): Set<Int> {
        val label: Rect = composeRule.onNodeWithText(text).performScrollTo().fetchSemanticsNode().boundsInRoot
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val middle = label.center.y.toInt()
        return (0 until label.left.toInt()).flatMap { x -> (middle - 3..middle + 3).map { y -> pixels[x, y].toArgb() } }
            .toSet()
    }

    private companion object {
        val THERMAL_TOP = Color(0xFFE07020).toArgb()
    }
}
