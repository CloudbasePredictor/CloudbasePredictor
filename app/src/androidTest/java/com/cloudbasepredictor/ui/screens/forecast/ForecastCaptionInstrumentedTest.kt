package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastAgeUnit
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ForecastCaptionInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun caption_opensTheSiteOnlyFromItsName() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val openedUrls = mutableListOf<String>()
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                openedUrls += uri
            }
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                CloudbasePredictorTheme {
                    ForecastScreen(
                        // No chart lies under this caption, so nothing else takes a tap beside the words.
                        uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.CLOUD)
                            .copy(age = ForecastAge(3, ForecastAgeUnit.HOURS)),
                        onDateSelected = {},
                        onOpenMap = {},
                    )
                }
            }
        }

        val link = composeRule.onNodeWithTag(ForecastTestTags.FORECAST_CAPTION_LINK)
        val caption = composeRule.onNodeWithTag(ForecastTestTags.FORECAST_CAPTION)
        // Between the button and the words, and on the other words of the caption.
        val nearMisses = mapOf<String, () -> Unit>(
            "above the words" to { link.performTouchInput { click(Offset(centerX, -1.dp.toPx())) } },
            "left of the words" to { link.performTouchInput { click(Offset(-3.dp.toPx(), centerY)) } },
            "start of the caption" to { caption.performTouchInput { click(Offset(1f, centerY)) } },
            "age of the forecast" to { caption.performTouchInput { click(Offset(right - 1f, centerY)) } },
        )
        nearMisses.forEach { (name, tap) ->
            tap()
            composeRule.runOnIdle { assertEquals(name, emptyList<String>(), openedUrls) }
        }

        link.performClick()
        composeRule.runOnIdle { assertEquals(listOf("https://open-meteo.com/"), openedUrls) }
        // Screen readers announce a link with a URL as such.
        val spoken = link.fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertEquals("open-meteo.com", spoken.text)
        assertEquals(1, spoken.getLinkAnnotations(0, spoken.length).size)
    }
}
