package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.ui.places.ForecastPlacesOverview
import com.cloudbasepredictor.data.places.PlacesOverviewState
import android.content.Intent
import androidx.core.content.IntentCompat
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.ForecastLink
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.CLOUD_LAYERS_ROW
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.CLOUD_RADIATION_ROW
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.CLOUD_RAIN_ROW
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.CLOUD_SCROLL
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.CLOUD_SUNSHINE_ROW
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.CLOUD_TIME_AXIS_ROW
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.CLOUD_VIEW
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.DAY_CHIP_PREFIX
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.FORECAST_CHART_AREA
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.MAP_PANEL
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.MAP_PANEL_SURFACE
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.MODEL_OPTION_PREFIX
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.MODEL_SELECTOR_BUTTON
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.STUVE_SELECTED_HOUR
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.STUVE_TIME_SLIDER
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.THERMIC_CURSOR_PANEL
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.THERMIC_VIEW
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_TIME_AXIS
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_VIEW
import com.cloudbasepredictor.ui.screens.forecast.views.CloudForecastView
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ForecastScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun forecastScreen_rendersProvidedUiState() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val uiState = SimulatedTestData.forecastUiState(context)

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = uiState,
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }

        composeRule.onNodeWithTag(THERMIC_VIEW).assertIsDisplayed()
        composeRule.onNodeWithText(uiState.selectedPlace?.name.orEmpty()).assertIsDisplayed()
        composeRule.onNodeWithText(uiState.dayChips[uiState.selectedDayIndex].title).assertIsDisplayed()
    }

    @Test
    fun forecastScreen_clickingDayChipInvokesCallbackWithCorrectIndex() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var selectedDate: String? = null
        val uiState = SimulatedTestData.forecastUiState(context).copy(
            selectedPlace = SimulatedTestData.brauneckPlace,
            selectedDayIndex = 0,
            dayChips = listOf(
                ForecastDayChipUiModel(title = "Day 1", subtitle = "Now", date = "2026-07-11"),
                ForecastDayChipUiModel(title = "Day 2", subtitle = "Next", date = "2026-07-12"),
            ),
            forecastText = "Forecast text",
        )

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = uiState,
                    onDateSelected = { selectedDate = it },
                    onOpenMap = {},
                )
            }
        }

        composeRule.onNodeWithText("Day 2").performClick()
        composeRule.runOnIdle {
            assertEquals("2026-07-12", selectedDate)
        }
    }

    @Test
    fun forecastScreen_refreshActionInvokesCallback() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val refreshDescription = context.getString(R.string.action_refresh)
        var refreshRequested = false

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context),
                    onDateSelected = {},
                    onRetryLoad = { refreshRequested = true },
                    onOpenMap = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription(refreshDescription)
            .assertIsDisplayed()
            .performClick()

        composeRule.runOnIdle {
            assertTrue(refreshRequested)
        }
    }

    @Test
    fun forecastScreen_loadingStateShowsProgress() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val placeName = SimulatedTestData.brauneckPlace.name
        val expectedLoadingMessage = context.getString(R.string.loading_forecast_for_place, placeName)

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = ForecastLoadingUiState(selectedPlace = SimulatedTestData.brauneckPlace),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }

        composeRule.onNodeWithText(expectedLoadingMessage).assertIsDisplayed()
        composeRule.onAllNodesWithTag(THERMIC_VIEW).assertCountEquals(0)
    }

    @Test
    fun forecastScreen_loadingStateShowsModelSelectorAndHandlesSelection() {
        var selectedModel: ForecastModel? = null

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = ForecastLoadingUiState(
                        selectedPlace = SimulatedTestData.brauneckPlace,
                        selectedModel = ForecastModel.ICON_SEAMLESS,
                    ),
                    onDateSelected = {},
                    onModelSelected = { selectedModel = it },
                    onOpenMap = {},
                )
            }
        }

        composeRule.onNodeWithTag(MODEL_SELECTOR_BUTTON)
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithTag(MODEL_OPTION_PREFIX + ForecastModel.ICON_D2.apiName)
            .performClick()

        composeRule.runOnIdle {
            assertEquals(ForecastModel.ICON_D2, selectedModel)
        }
    }

    @Test
    fun forecastScreen_placeNameOpensTheListOfPlaces() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val zurichPlace = SavedPlace(
            id = "favorite-zurich",
            name = "Zurich",
            latitude = 47.3769,
            longitude = 8.5417,
            isFavorite = true,
        )
        val favoritePlaces = listOf(SimulatedTestData.brauneckPlace, zurichPlace)
        var selectedPlace: SavedPlace? = null
        var loadedPlace: SavedPlace? = null
        var isListShown = false

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context).copy(
                        favoritePlaces = favoritePlaces,
                    ),
                    onDateSelected = {},
                    onFavoriteSelected = { selectedPlace = it },
                    onOpenMap = {},
                    placesOverview = ForecastPlacesOverview(PlacesOverviewState.EMPTY, nowMillis = 0L),
                    onPlacesShown = { isListShown = it },
                    onLoadPlaceForecast = { loadedPlace = it },
                )
            }
        }

        composeRule.onNodeWithTag(ForecastTestTags.PLACE_NAME_BUTTON).performClick()
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LIST).assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(true, isListShown) }
        // Zurich has no forecast yet: the list offers to load it.
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LOAD_PREFIX + zurichPlace.id).performClick()
        composeRule.runOnIdle { assertEquals(zurichPlace, loadedPlace) }

        composeRule.onNodeWithText(zurichPlace.name).assertIsDisplayed().performClick()

        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LIST).assertDoesNotExist()
        composeRule.runOnIdle {
            assertEquals(zurichPlace, selectedPlace)
            assertEquals(false, isListShown)
        }
    }

    @Test
    fun forecastScreen_placeDialogSharesTheLink() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var shared = 0

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context),
                    onDateSelected = {},
                    onShareLink = { shared++ },
                    onOpenMap = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription(context.getString(R.string.cd_favorites)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.action_share_link)).performClick()

        composeRule.onNodeWithText(context.getString(R.string.action_share_link)).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, shared) }
    }

    @Test
    fun forecastScreen_placeDialogSurvivesRotationButNotAnotherPlace() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val brauneck = SimulatedTestData.forecastUiState(context)
        val zurich = SavedPlace("favorite-zurich", "Zurich", latitude = 47.3769, longitude = 8.5417, isFavorite = true)
        var uiState by mutableStateOf(brauneck)
        val rotation = StateRestorationTester(composeRule)
        rotation.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(uiState = uiState, onDateSelected = {}, onOpenMap = {})
            }
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.cd_favorites)).performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("West launch")

        rotation.emulateSavedInstanceStateRestore()
        composeRule.onNode(hasSetTextAction()).assertTextContains("West launch")

        composeRule.runOnIdle { uiState = brauneck.copy(selectedPlace = zurich) }
        composeRule.onNode(hasSetTextAction()).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(context.getString(R.string.cd_favorites)).performClick()
        composeRule.onNode(hasSetTextAction()).assertTextContains("Zurich")
    }

    @Test
    fun forecastScreen_scrollsToTheSelectedDay() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val days = (11..24).map { day ->
            ForecastDayChipUiModel(title = "Day $day", subtitle = "Jul $day", date = "2026-07-$day")
        }
        var uiState by mutableStateOf(
            SimulatedTestData.forecastUiState(context).copy(dayChips = days, selectedDayIndex = 9),
        )
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = uiState,
                    onDateSelected = {},
                    onOpenMap = {},
                    modifier = Modifier.width(360.dp),
                )
            }
        }
        composeRule.onNodeWithTag("${DAY_CHIP_PREFIX}9").assertIsDisplayed().assertIsSelected()

        for (index in listOf(13, 0)) {
            composeRule.runOnIdle { uiState = uiState.copy(selectedDayIndex = index) }
            composeRule.onNodeWithTag("$DAY_CHIP_PREFIX$index").assertIsDisplayed().assertIsSelected()
        }
    }

    @Test
    fun shareIntent_offersTheLinkAsText() {
        val link = ForecastLink(PlaceLocation(latitude = 47.6631, longitude = 11.5217, name = "Brauneck"))

        val chooser = link.toShareIntent()
        val send = requireNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))

        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("text/plain", send.type)
        assertEquals(link.toUrl(), send.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun forecastScreen_windModeShowsWindView() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.WIND),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }

        composeRule.onNodeWithTag(WIND_VIEW).assertIsDisplayed()
    }

    @Test
    fun forecastScreen_stuveModeShowsSelectedHour() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.STUVE),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }

        composeRule.onNodeWithTag(STUVE_TIME_SLIDER).assertIsDisplayed()
        composeRule.onNodeWithTag(STUVE_SELECTED_HOUR)
            .assertIsDisplayed()
            .assertTextEquals("12:00")
    }

    @Test
    fun forecastScreen_thermicModeShowsThermicView() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.THERMIC),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }

        composeRule.onNodeWithTag(THERMIC_VIEW).assertIsDisplayed()
    }

    @Test
    fun forecastScreen_thermicCursorPanelAvoidsSelectedPointAndRemainsTouchable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val touchYFraction = 0.72f

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.THERMIC),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }

        val thermicBoundsBeforeTouch = composeRule.onNodeWithTag(THERMIC_VIEW)
            .fetchSemanticsNode()
            .boundsInRoot
        val touchXInRoot = thermicBoundsBeforeTouch.left + thermicBoundsBeforeTouch.width * 0.55f
        val touchYInRoot = thermicBoundsBeforeTouch.top + thermicBoundsBeforeTouch.height * touchYFraction

        composeRule.onNodeWithTag(THERMIC_VIEW)
            .performTouchInput {
                click(Offset(width * 0.55f, height * touchYFraction))
            }

        val panelBounds = composeRule.onNodeWithTag(THERMIC_CURSOR_PANEL)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        val chartBounds = composeRule.onNodeWithTag(FORECAST_CHART_AREA)
            .fetchSemanticsNode()
            .boundsInRoot
        val thermicBounds = composeRule.onNodeWithTag(THERMIC_VIEW)
            .fetchSemanticsNode()
            .boundsInRoot
        val avoidRadiusPx = with(composeRule.density) { 28.dp.toPx() }

        assertFalse(
            "Thermic cursor panel should not overlap the selected point marker",
            panelOverlapsPoint(
                panelBounds = panelBounds,
                pointX = touchXInRoot,
                pointY = touchYInRoot,
                radiusPx = avoidRadiusPx,
            ),
        )
        assertTrue(
            "Thermic view exceeds chart area",
            thermicBounds.bottom <= chartBounds.bottom + 1f,
        )

        val firstPanelText = thermicCursorPanelText()
        val panelCenterX = (panelBounds.left + panelBounds.right) / 2f
        val panelCenterY = (panelBounds.top + panelBounds.bottom) / 2f
        composeRule.onNodeWithTag(THERMIC_CURSOR_PANEL)
            .performTouchInput {
                click(center)
            }
        val secondPanelText = thermicCursorPanelText()
        val secondPanelBounds = composeRule.onNodeWithTag(THERMIC_CURSOR_PANEL)
            .fetchSemanticsNode()
            .boundsInRoot

        assertNotEquals(
            "Tapping the cursor panel area should update the thermic cursor underneath it",
            firstPanelText,
            secondPanelText,
        )
        assertFalse(
            "Thermic cursor panel should move away from the newly selected point marker",
            panelOverlapsPoint(
                panelBounds = secondPanelBounds,
                pointX = panelCenterX,
                pointY = panelCenterY,
                radiusPx = avoidRadiusPx,
            ),
        )
    }

    @Test
    fun forecastScreen_windModeShowsChartArea() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.WIND),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }

        composeRule.onNodeWithTag(FORECAST_CHART_AREA).assertIsDisplayed()
    }

    @Test
    fun forecastScreen_windModeKeepsTimeAxisVisibleAboveMapPanel() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.WIND),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }

        composeRule.onNodeWithTag(WIND_TIME_AXIS).assertIsDisplayed()

        val timeAxisBounds = composeRule.onNodeWithTag(WIND_TIME_AXIS)
            .fetchSemanticsNode().boundsInRoot
        val mapSurfaceBounds = composeRule.onNodeWithTag(MAP_PANEL_SURFACE)
            .fetchSemanticsNode().boundsInRoot

        assertTrue(
            "Wind time axis should stay above the collapsed map panel",
            timeAxisBounds.bottom <= mapSurfaceBounds.top + 1f,
        )
    }

    @Test
    fun forecastScreen_mapPanelDoesNotOverlapChartWhenCollapsed() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }

        val chartBounds = composeRule.onNodeWithTag(FORECAST_CHART_AREA)
            .fetchSemanticsNode().boundsInRoot
        val thermicBounds = composeRule.onNodeWithTag(THERMIC_VIEW)
            .fetchSemanticsNode().boundsInRoot

        // The thermic view should be within the chart area
        assertTrue(
            "Thermic view exceeds chart area",
            thermicBounds.bottom <= chartBounds.bottom + 1f,
        )
    }

    @Test
    fun forecastScreen_expandedMapPanelReducesCloudForecastHeight() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.CLOUD),
                    onDateSelected = {},
                    onOpenMap = {},
                    initiallyExpandedMap = true,
                )
            }
        }

        val expandedPanelHeightPx = with(composeRule.density) { 80.dp.toPx() }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onNodeWithTag(MAP_PANEL_SURFACE)
                .fetchSemanticsNode()
                .boundsInRoot
                .height > expandedPanelHeightPx
        }

        val cloudBounds = composeRule.onNodeWithTag(CLOUD_VIEW)
            .fetchSemanticsNode().boundsInRoot
        val timeAxisBounds = composeRule.onNodeWithTag(CLOUD_TIME_AXIS_ROW)
            .fetchSemanticsNode().boundsInRoot
        val mapSurfaceBounds = composeRule.onNodeWithTag(MAP_PANEL_SURFACE)
            .fetchSemanticsNode().boundsInRoot

        assertTrue(
            "Expanded map panel should reduce cloud forecast height instead of overlaying it",
            cloudBounds.bottom <= mapSurfaceBounds.top + 1f,
        )
        assertTrue(
            "Cloud time axis should stay above the expanded map panel",
            timeAxisBounds.bottom <= mapSurfaceBounds.top + 1f,
        )
    }

    @Test
    fun forecastScreen_cloudModeShowsAllRows() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.CLOUD),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }

        composeRule.onNodeWithTag(CLOUD_VIEW).assertIsDisplayed()
        composeRule.onNodeWithTag(CLOUD_SCROLL).assertIsDisplayed()
        composeRule.onNodeWithTag(CLOUD_SUNSHINE_ROW).assertIsDisplayed()
        composeRule.onNodeWithTag(CLOUD_RADIATION_ROW).assertIsDisplayed()
        composeRule.onNodeWithTag(CLOUD_LAYERS_ROW).assertIsDisplayed()
        composeRule.onNodeWithTag(CLOUD_RAIN_ROW).assertIsDisplayed()
        composeRule.onNodeWithTag(CLOUD_TIME_AXIS_ROW).assertIsDisplayed()
    }

    @Test
    fun forecastScreen_cloudModeRowsAreOrderedTopToBottom() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.CLOUD),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }

        val sunshineTop = composeRule.onNodeWithTag(CLOUD_SUNSHINE_ROW)
            .fetchSemanticsNode().boundsInRoot.top
        val radiationTop = composeRule.onNodeWithTag(CLOUD_RADIATION_ROW)
            .fetchSemanticsNode().boundsInRoot.top
        val layersTop = composeRule.onNodeWithTag(CLOUD_LAYERS_ROW)
            .fetchSemanticsNode().boundsInRoot.top
        val rainTop = composeRule.onNodeWithTag(CLOUD_RAIN_ROW)
            .fetchSemanticsNode().boundsInRoot.top

        assertTrue("Sunshine should be above radiation", sunshineTop < radiationTop)
        assertTrue("Radiation should be above cloud layers", radiationTop < layersTop)
        assertTrue("Cloud layers should be above rain", layersTop < rainTop)
    }

    /** An upright phone: the rows grow to fill the chart down to the time axis, with no empty bands. */
    @Test
    fun cloudForecastView_fillsAPhoneChartWithItsRows() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            CloudbasePredictorTheme {
                CloudForecastView(
                    strings = ForecastPreviewData.chartStrings,
                    uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.CLOUD),
                    modifier = Modifier
                        .width(360.dp)
                        .height(640.dp),
                )
            }
        }

        val onePx = 1f
        // No controls lie over the chart, so nothing keeps the rows from its top.
        val topPx = with(composeRule.density) { 8.dp.toPx() }
        val rows = listOf(CLOUD_SUNSHINE_ROW, CLOUD_RADIATION_ROW, CLOUD_LAYERS_ROW, CLOUD_RAIN_ROW)
            .map { composeRule.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
        val axis = composeRule.onNodeWithTag(CLOUD_TIME_AXIS_ROW).fetchSemanticsNode().boundsInRoot

        assertTrue("Cloud rows should start at the top of the chart", rows.first().top <= topPx)
        rows.zipWithNext().forEach { (upper, lower) ->
            assertTrue("Rows should touch, not leave a band: $upper, $lower", lower.top - upper.bottom <= onePx)
        }
        assertTrue("The rows should reach the time axis", axis.top - rows.last().bottom <= onePx)
        val layersHeight = with(composeRule.density) { rows[2].height.toDp() }
        assertTrue("Cloud layers should grow past 144 dp, are $layersHeight", layersHeight > 144.dp)
    }

    @Test
    fun cloudForecastView_scrollsRowsWhenHeightIsTight() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            CloudbasePredictorTheme {
                CloudForecastView(
                    strings = ForecastPreviewData.chartStrings,
                    uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.CLOUD),
                    modifier = Modifier
                        .width(360.dp)
                        .height(220.dp),
                )
            }
        }

        composeRule.onNodeWithTag(CLOUD_RAIN_ROW)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(CLOUD_TIME_AXIS_ROW).assertIsDisplayed()
    }

    @Test
    fun cloudForecastView_removesRowGapsWhenOnlyMinimumHeightFits() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            CloudbasePredictorTheme {
                CloudForecastView(
                    strings = ForecastPreviewData.chartStrings,
                    uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.CLOUD),
                    modifier = Modifier
                        .width(360.dp)
                        .height(300.dp),
                )
            }
        }

        val sunshineBounds = composeRule.onNodeWithTag(CLOUD_SUNSHINE_ROW)
            .fetchSemanticsNode().boundsInRoot
        val radiationBounds = composeRule.onNodeWithTag(CLOUD_RADIATION_ROW)
            .fetchSemanticsNode().boundsInRoot
        val layersBounds = composeRule.onNodeWithTag(CLOUD_LAYERS_ROW)
            .fetchSemanticsNode().boundsInRoot
        val rainBounds = composeRule.onNodeWithTag(CLOUD_RAIN_ROW)
            .fetchSemanticsNode().boundsInRoot

        assertTrue(
            "Sunshine and radiation rows should touch at minimum height",
            radiationBounds.top - sunshineBounds.bottom <= 1f,
        )
        assertTrue(
            "Radiation and cloud layer rows should touch at minimum height",
            layersBounds.top - radiationBounds.bottom <= 1f,
        )
        assertTrue(
            "Cloud layer and rain rows should touch at minimum height",
            rainBounds.top - layersBounds.bottom <= 1f,
        )
    }

    private fun thermicCursorPanelText(): String {
        val text = composeRule.onNodeWithTag(THERMIC_CURSOR_PANEL)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
        return text.joinToString(separator = "\n") { it.text }
    }

    private fun panelOverlapsPoint(
        panelBounds: Rect,
        pointX: Float,
        pointY: Float,
        radiusPx: Float,
    ): Boolean {
        return panelBounds.left < pointX + radiusPx &&
            panelBounds.right > pointX - radiusPx &&
            panelBounds.top < pointY + radiusPx &&
            panelBounds.bottom > pointY - radiusPx
    }
}
