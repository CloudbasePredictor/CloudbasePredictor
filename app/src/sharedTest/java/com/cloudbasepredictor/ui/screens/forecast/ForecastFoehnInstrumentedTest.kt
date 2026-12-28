package com.cloudbasepredictor.ui.screens.forecast

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.FOEHN_DAY_MARK_PREFIX
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.FOEHN_PROBABILITY
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.FOEHN_SHEET
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.FOEHN_STRIP
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.THERMIC_CURSOR_PANEL
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.THERMIC_VIEW
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

/** The foehn on the forecast screen: the strip of a day with foehn, the marks of the days and the sheet. */
@RunWith(AndroidJUnit4::class)
class ForecastFoehnInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var uiState: ForecastUiState by mutableStateOf(ForecastFoehnPreviewData.readyState(ForecastMode.THERMIC))

    private fun show() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(uiState = uiState, onDateSelected = {}, onOpenMap = {})
            }
        }
    }

    private fun count(tag: String): Int = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().size

    private fun markedDays(): List<Int> =
        (0 until ForecastFoehnPreviewData.dayChips.size).filter { count(FOEHN_DAY_MARK_PREFIX + it) == 1 }

    @Test
    fun aDayWithFoehn_hasTheStripOnThermicAndWind_andItOpensTheSheet() {
        show()

        composeRule.onNodeWithTag(FOEHN_STRIP).assertIsDisplayed()
        // Dangerous, likely, none, none (north foehn counts only south of the ridge), missing values.
        assertEquals(listOf(0, 1, 4), markedDays())

        uiState = ForecastFoehnPreviewData.readyState(ForecastMode.WIND)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(FOEHN_STRIP).assertIsDisplayed()

        assertEquals(0, count(FOEHN_SHEET))
        composeRule.onNodeWithTag(FOEHN_STRIP).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) { count(FOEHN_SHEET) == 1 }
        // The numbers of the day as days of 10, with where they were counted.
        assertEquals(1, count(FOEHN_PROBABILITY))
        assertEquals(1, countText(englishForecastFoehnStrings.smallPrint))
    }

    @Test
    fun aTapOnTheLowestRowOfTheThermicPlot_showsTheCursor_notTheSheet() {
        show()

        // The plot ends 60 dp above the bottom of the view: the time axis (38 dp) and the strip (22 dp) lie below
        // it. A tap 6 dp above that end hits the lowest row of cells.
        composeRule.onNodeWithTag(FOEHN_STRIP).assertIsDisplayed()
        val view = composeRule.onNodeWithTag(THERMIC_VIEW).fetchSemanticsNode().boundsInRoot
        val dp = composeRule.density.density
        val lowestRow = Offset(x = view.width / 2f, y = view.height - (PLOT_BOTTOM_ABOVE_VIEW_BOTTOM_DP + 6f) * dp)
        composeRule.onNodeWithTag(THERMIC_VIEW).performTouchInput { click(lowestRow) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(THERMIC_CURSOR_PANEL).assertExists()
        assertEquals(0, count(FOEHN_SHEET))
    }

    @Test
    fun aDayWithoutFoehn_hasNoStrip_butTheOtherDaysKeepTheirMarks() {
        uiState = ForecastFoehnPreviewData.readyState(ForecastMode.THERMIC, selectedDayIndex = 2)
        show()

        assertEquals(0, count(FOEHN_STRIP))
        assertEquals(listOf(0, 1, 4), markedDays())
    }

    @Test
    fun whileAnotherPlaceLoadsOrFails_theDaysStayWithoutTheMarksOfThePlaceBefore() {
        val ready = ForecastFoehnPreviewData.readyState(ForecastMode.THERMIC)
        val otherPlace = SavedPlace.fromCoordinates(latitude = 45.9, longitude = 13.6)
        show()

        // The same place with another model keeps them: the foehn does not depend on the model.
        uiState = ForecastLoadingUiState(
            selectedPlace = ready.selectedPlace,
            selectedModel = ForecastModel.GFS_SEAMLESS,
        )
        composeRule.waitForIdle()
        assertEquals(listOf(0, 1, 4), markedDays())

        listOf(
            ForecastLoadingUiState(selectedPlace = otherPlace),
            ForecastErrorUiState(error = ForecastLoadError.Offline, selectedPlace = otherPlace),
        ).forEach { state ->
            uiState = state
            composeRule.waitForIdle()
            composeRule.onNodeWithText(ready.dayChips.first().title).assertIsDisplayed()
            assertEquals(emptyList<Int>(), markedDays())
        }
    }

    @Test
    fun aDayWithMissingValues_hasTheStrip() {
        uiState = ForecastFoehnPreviewData.readyState(ForecastMode.WIND, selectedDayIndex = 4)
        show()

        composeRule.onNodeWithTag(FOEHN_STRIP).assertIsDisplayed()
    }

    @Test
    fun outsideTheRegion_thereIsNoFoehnAtAll() {
        uiState = ForecastPreviewData.stateForMode(ForecastMode.THERMIC)
        show()

        assertEquals(0, count(FOEHN_STRIP))
        assertEquals(emptyList<Int>(), markedDays())

        uiState = ForecastPreviewData.stateForMode(ForecastMode.WIND)
        composeRule.waitForIdle()
        assertEquals(0, count(FOEHN_STRIP))
    }

    @Test
    fun afterAFailedDownload_theSheetSaysNoDataAndWhy_withoutALevel() {
        uiState = ForecastFoehnPreviewData.unavailableState(ForecastMode.THERMIC)
        show()

        composeRule.onNodeWithTag(FOEHN_STRIP).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) { count(FOEHN_SHEET) == 1 }
        val strings = englishForecastFoehnStrings
        assertEquals(1, countText(strings.noFoehnData))
        assertEquals(1, countText(strings.downloadFailed, substring = true))
        assertEquals(0, count(FOEHN_PROBABILITY))
        listOf(strings.southFoehn, strings.strongSouthFoehn, strings.likelySouthFoehn, strings.possibleSouthFoehn)
            .forEach { assertEquals(0, countText(it)) }
    }

    @Test
    fun theHelpHasTheFoehnOnlyAtPlacesOfTheRegion() {
        var helpState: ForecastReadyUiState by mutableStateOf(ForecastFoehnPreviewData.readyState(ForecastMode.THERMIC))
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastHelpContent(
                    uiState = helpState,
                    strings = ForecastPreviewData.helpStrings,
                    formatDateTime = { "" },
                    foehnStrings = englishForecastFoehnStrings,
                )
            }
        }
        assertEquals(1, countText(englishForecastFoehnStrings.helpStrip))

        helpState = ForecastPreviewData.stateForMode(ForecastMode.THERMIC)
        composeRule.waitForIdle()
        assertEquals(0, countText(englishForecastFoehnStrings.helpStrip))
    }

    @Test
    fun theSheetAndTheHelpAreInTheUnitsOfTheSettings() {
        val aviation = UnitPreset.AVIATION.resolveDisplayUnits()
        val state = ForecastFoehnPreviewData.readyState(ForecastMode.WIND).copy(displayUnits = aviation)
        uiState = state
        var isHelp by mutableStateOf(false)
        composeRule.setContent {
            CloudbasePredictorTheme {
                if (isHelp) {
                    ForecastHelpContent(
                        uiState = state,
                        strings = ForecastPreviewData.helpStrings,
                        formatDateTime = { "" },
                        foehnStrings = englishForecastFoehnStrings,
                    )
                } else {
                    ForecastScreen(uiState = uiState, onDateSelected = {}, onOpenMap = {})
                }
            }
        }

        composeRule.onNodeWithTag(FOEHN_STRIP).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) { count(FOEHN_SHEET) == 1 }
        val miles = (ForecastFoehnPreviewData.foehn.distanceKm * 0.621371).roundToInt()
        assertEquals("the distance to the ridge", 1, countText("$miles mi"))
        assertEquals("the gusts of dangerous foehn", 1, countText("gusts of 22 kt or more", substring = true))
        assertEquals(0, countText("km", substring = true))

        isHelp = true
        composeRule.waitForIdle()
        assertEquals("the rule of the help", 1, countText("gusts of 22 kt or more", substring = true))
        assertEquals(0, countText("km/h", substring = true))
    }

    private fun countText(text: String, substring: Boolean = false): Int =
        composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().size

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
        const val PLOT_BOTTOM_ABOVE_VIEW_BOTTOM_DP = 60f
    }
}
