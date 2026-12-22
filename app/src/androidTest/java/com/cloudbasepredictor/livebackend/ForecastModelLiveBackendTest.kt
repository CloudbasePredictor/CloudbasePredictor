package com.cloudbasepredictor.livebackend

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.CloudbasePredictorApplication
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.screens.forecast.ChartRequestedModelKey
import com.cloudbasepredictor.ui.screens.forecast.ForecastRoute
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.FORECAST_ERROR_MESSAGE
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.MODEL_OPTION_PREFIX
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.MODEL_SELECTOR_BUTTON
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.THERMIC_VIEW
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import dev.zacsweers.metrox.viewmodel.LocalMetroViewModelFactory
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Live backend tests (real Open-Meteo API).
 *
 * Each test opens the forecast on the thermic tab for a known European location
 * and verifies that selecting each weather model loads successfully and renders a chart.
 *
 * Run with: ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.cloudbasepredictor.livebackend.ForecastModelLiveBackendTest
 */
@RunWith(AndroidJUnit4::class)
class ForecastModelLiveBackendTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ForecastTestActivity>()

    /** Innsbruck, Austria — Central Europe, covered by ICON D2 and AROME fallback chain. */
    private val testPlace = SavedPlace(
        id = "live_innsbruck",
        name = "Innsbruck",
        latitude = 47.2692,
        longitude = 11.4041,
        isFavorite = false,
    )

    private val loadTimeoutMs = 60_000L
    private val startingModel = ForecastModel.ICON_SEAMLESS

    @Before
    fun setUp() {
        val appGraph = (composeRule.activity.application as CloudbasePredictorApplication).appGraph
        appGraph.forecastModelRepository.selectModel(startingModel)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalMetroViewModelFactory provides appGraph.metroViewModelFactory,
            ) {
                CloudbasePredictorTheme {
                    ForecastRoute(
                        placeLocation = PlaceLocation.fromSavedPlace(testPlace),
                        onOpenMap = {},
                        onPlaceLocationChanged = {},
                    )
                }
            }
        }
    }

    @Test
    fun bestMatch_loadsAndShowsThermicChart() {
        selectModelAndVerifyChart(ForecastModel.BEST_MATCH)
    }

    @Test
    fun iconD2_loadsAndShowsThermicChart() {
        selectModelAndVerifyChart(ForecastModel.ICON_D2)
    }

    @Test
    fun iconEu_loadsAndShowsThermicChart() {
        selectModelAndVerifyChart(ForecastModel.ICON_EU)
    }

    @Test
    fun iconGlobal_loadsAndShowsThermicChart() {
        selectModelAndVerifyChart(ForecastModel.ICON_GLOBAL)
    }

    @Test
    fun iconSeamless_loadsAndShowsThermicChart() {
        selectModelAndVerifyChart(ForecastModel.ICON_SEAMLESS)
    }

    @Test
    fun meteofranceArome_loadsAndShowsThermicChart() {
        selectModelAndVerifyChart(ForecastModel.METEOFRANCE_AROME)
    }

    @Test
    fun meteofranceArpege_loadsAndShowsThermicChart() {
        selectModelAndVerifyChart(ForecastModel.METEOFRANCE_ARPEGE)
    }

    @Test
    fun ecmwfIfs_loadsAndShowsThermicChart() {
        selectModelAndVerifyChart(ForecastModel.ECMWF_IFS)
    }

    private fun selectModelAndVerifyChart(model: ForecastModel) {
        waitForChartLoaded(startingModel)

        composeRule.onNodeWithTag(MODEL_SELECTOR_BUTTON).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag(MODEL_OPTION_PREFIX + model.apiName)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(MODEL_OPTION_PREFIX + model.apiName).performClick()

        waitForChartLoaded(model)
        composeRule.onNode(thermicChartFor(model)).assertIsDisplayed()
    }

    private fun waitForChartLoaded(model: ForecastModel) {
        composeRule.waitUntil(timeoutMillis = loadTimeoutMs) {
            val error = composeRule.onAllNodesWithTag(FORECAST_ERROR_MESSAGE)
                .fetchSemanticsNodes().firstOrNull()
            if (error != null) {
                val message = error.config[SemanticsProperties.Text].joinToString { it.text }
                throw AssertionError("${model.displayName} (${model.apiName}) forecast failed: $message")
            }
            composeRule.onAllNodes(thermicChartFor(model))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun thermicChartFor(model: ForecastModel): SemanticsMatcher =
        hasTestTag(THERMIC_VIEW) and SemanticsMatcher.expectValue(ChartRequestedModelKey, model)
}
