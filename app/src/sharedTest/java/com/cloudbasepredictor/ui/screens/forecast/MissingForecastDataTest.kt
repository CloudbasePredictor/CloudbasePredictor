package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.screens.forecast.views.CloudForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.StuveForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.ThermicForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.WindForecastView
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Each view says that its data is missing; missing data does not read as a day without thermals, wind or sun. */
@RunWith(AndroidJUnit4::class)
class MissingForecastDataTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = ForecastPreviewData.chartStrings
    private val missing = ForecastPreviewData.missingDataState

    @Test
    fun thermicViewSaysThatDataIsMissingNotThatNoThermalsAreExpected() {
        show { ThermicForecastView(missing, strings, ForecastPreviewData.noThermalsMessage) }

        composeRule.onNodeWithText(strings.dataMissing).assertIsDisplayed()
        composeRule.onAllNodesWithText(ForecastPreviewData.noThermalsMessage).assertCountEquals(0)
    }

    @Test
    fun thermicViewKeepsItsTextForADayWithoutThermals() {
        // A dark hour without data has no thermals either.
        val calm = missing.copy(thermicChart = missing.thermicChart.copy(missingHeatingSlots = emptyList()))
        show { ThermicForecastView(calm, strings, ForecastPreviewData.noThermalsMessage) }

        composeRule.onNodeWithText(ForecastPreviewData.noThermalsMessage).assertIsDisplayed()
        composeRule.onAllNodesWithText(strings.dataMissing).assertCountEquals(0)
    }

    @Test
    fun stuveViewSaysThatDataIsMissing() {
        show { StuveForecastView(missing, strings) }

        composeRule.onNodeWithText(strings.dataMissing).assertIsDisplayed()
    }

    @Test
    fun windViewSaysThatDataIsMissing() {
        show { WindForecastView(missing, strings) }

        composeRule.onNodeWithText(strings.windNoData).assertIsDisplayed()
    }

    @Test
    fun cloudViewNamesTheRowsWithoutData() {
        show { CloudForecastView(missing, strings) }

        // Sunshine and radiation; the cloud layers and the rain are there.
        composeRule.onAllNodesWithText(strings.limitMissingData).assertCountEquals(2)
    }

    private fun show(view: @Composable () -> Unit) {
        composeRule.setContent { CloudbasePredictorTheme { view() } }
    }
}
