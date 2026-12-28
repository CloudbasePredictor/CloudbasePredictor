package com.cloudbasepredictor.screenshot

import androidx.compose.foundation.layout.Row
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.then
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.ui.panes.MainNavigationItem
import com.cloudbasepredictor.ui.panes.MainNavigationRail
import com.cloudbasepredictor.ui.panes.WindowLayout
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_CHART_CANVAS
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.click
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.saveScreenshot
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.screens.forecast.DEFAULT_TOP_ALTITUDE_KM
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreen
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.STUVE_CHART_CANVAS
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.map.MapScreen
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Rule
import com.cloudbasepredictor.ui.screens.forecast.forecastScreenStrings
import com.cloudbasepredictor.ui.preview.PlacesOverviewPreviewData
import com.cloudbasepredictor.ui.places.buildPlacesOverviewRows
import com.cloudbasepredictor.ui.places.PlacesOverviewList
import com.cloudbasepredictor.model.ForecastModel
import androidx.compose.material3.Surface
import org.junit.Test

/**
 * Screenshot capture tests — render screens with simulated Brauneck data and save PNG screenshots.
 *
 * These tests are NOT part of the regular test suite. Run them explicitly:
 *   ./gradlew :app:connectedDebugAndroidTest \
 *       -Pandroid.testInstrumentationRunnerArguments.class=com.cloudbasepredictor.screenshot.ScreenshotCaptureTest
 *
 * Screenshots are saved to /sdcard/Pictures/CloudbaseScreenshots/ on the device.
 * Pull them with:
 *   adb pull /sdcard/Pictures/CloudbaseScreenshots/ app/screenshots/
 */
class ScreenshotCaptureTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun simulatedState(mode: ForecastMode): ForecastReadyUiState {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return SimulatedTestData.forecastUiState(context, mode = mode)
    }

    @Test
    fun captureThermicForecast() {
        captureScreen("forecast_thermic") {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = simulatedState(ForecastMode.THERMIC),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    /** The cases of the cumulus drawing side by side, from the preview data; not a forecast. */
    @Test
    fun captureThermicCloudCases() {
        captureScreen("forecast_thermic_cloud_cases") {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = ForecastPreviewData.thermicCloudEdgeCasesState,
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    @Test
    fun captureThermicCloudCasesDark() {
        captureScreen("forecast_thermic_cloud_cases_dark") {
            CloudbasePredictorTheme(darkTheme = true) {
                ForecastScreen(
                    uiState = ForecastPreviewData.thermicCloudEdgeCasesState,
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    @Test
    fun captureStuveForecast() {
        val baseState = simulatedState(ForecastMode.STUVE)
        var visibleTopAltitudeKm by mutableFloatStateOf(DEFAULT_TOP_ALTITUDE_KM)

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = baseState.copy(
                        chartViewport = baseState.chartViewport.copy(
                            visibleTopAltitudeKm = visibleTopAltitudeKm,
                        ),
                    ),
                    onDateSelected = {},
                    onForecastViewportTopChanged = { visibleTopAltitudeKm = it },
                    onOpenMap = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.waitForIdle()
        captureCurrentContent("forecast_stuve")
    }

    @Test
    fun captureStuveForecastSelectedLevel() {
        val baseState = simulatedState(ForecastMode.STUVE)
        var visibleTopAltitudeKm by mutableFloatStateOf(DEFAULT_TOP_ALTITUDE_KM)

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = baseState.copy(
                        chartViewport = baseState.chartViewport.copy(
                            visibleTopAltitudeKm = visibleTopAltitudeKm,
                        ),
                    ),
                    onDateSelected = {},
                    onForecastViewportTopChanged = { visibleTopAltitudeKm = it },
                    onOpenMap = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(STUVE_CHART_CANVAS).performTouchInput {
            click(center)
        }
        composeRule.waitForIdle()

        captureCurrentContent("forecast_stuve_selected")
    }

    @Test
    fun captureStuveForecastSelectedMidLevel() {
        val baseState = simulatedState(ForecastMode.STUVE)
        var visibleTopAltitudeKm by mutableFloatStateOf(DEFAULT_TOP_ALTITUDE_KM)

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = baseState.copy(
                        chartViewport = baseState.chartViewport.copy(
                            visibleTopAltitudeKm = visibleTopAltitudeKm,
                        ),
                    ),
                    onDateSelected = {},
                    onForecastViewportTopChanged = { visibleTopAltitudeKm = it },
                    onOpenMap = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(STUVE_CHART_CANVAS).performTouchInput {
            click(Offset(width * 0.48f, height * 0.47f))
        }
        composeRule.waitForIdle()

        captureCurrentContent("forecast_stuve_selected_midlevel")
    }

    @Test
    fun captureStuveForecastSelectedLowerMidLevel() {
        val baseState = simulatedState(ForecastMode.STUVE)
        var visibleTopAltitudeKm by mutableFloatStateOf(DEFAULT_TOP_ALTITUDE_KM)

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = baseState.copy(
                        chartViewport = baseState.chartViewport.copy(
                            visibleTopAltitudeKm = visibleTopAltitudeKm,
                        ),
                    ),
                    onDateSelected = {},
                    onForecastViewportTopChanged = { visibleTopAltitudeKm = it },
                    onOpenMap = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(STUVE_CHART_CANVAS).performTouchInput {
            click(Offset(width * 0.58f, height * 0.66f))
        }
        composeRule.waitForIdle()

        captureCurrentContent("forecast_stuve_selected_lower_midlevel")
    }

    @Test
    fun captureWindForecast() {
        captureScreen("forecast_wind") {
            CloudbasePredictorTheme(darkTheme = false) {
                ForecastScreen(
                    uiState = simulatedState(ForecastMode.WIND),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    // The 10 m row of the wind chart with hours without a value (9-10 h) and calm hours (15-20 h).
    @Test
    fun captureWindForecastSurfaceEdgeCases() {
        val state = simulatedState(ForecastMode.WIND).let { state ->
            state.copy(
                windChart = state.windChart.copy(
                    surfaceWind = state.windChart.surfaceWind.map { sample ->
                        when (sample.hour) {
                            9, 10 -> sample.copy(speedKmh = null, directionDeg = null)
                            in 15..20 -> sample.copy(speedKmh = 0.4f)
                            else -> sample
                        }
                    },
                ),
            )
        }
        captureScreen("forecast_wind_edge") {
            CloudbasePredictorTheme(darkTheme = false) {
                ForecastScreen(
                    uiState = state,
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    /** Run on a 320 dp wide screen: two-digit m/s values up to the last hour of the 10 m row. */
    @Test
    fun captureWindForecastSurfaceNarrowMetersPerSecond() {
        val state = simulatedState(ForecastMode.WIND).let { state ->
            state.copy(
                unitPreset = UnitPreset.METRIC_MPS,
                displayUnits = UnitPreset.METRIC_MPS.resolveDisplayUnits(),
                windChart = state.windChart.copy(
                    surfaceWind = state.windChart.surfaceWind.map { sample ->
                        if (sample.hour >= 17) sample.copy(speedKmh = 45f) else sample
                    },
                ),
            )
        }
        captureScreen("forecast_wind_narrow_mps") {
            CloudbasePredictorTheme(darkTheme = false) {
                ForecastScreen(
                    uiState = state,
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    /** Two-digit km/h in the last hours of the 10 m row, so the last number goes left of its arrow. */
    @Test
    fun captureWindForecastSurfaceTwoDigitKmh() {
        val state = simulatedState(ForecastMode.WIND).let { state ->
            state.copy(
                windChart = state.windChart.copy(
                    surfaceWind = state.windChart.surfaceWind.map { sample ->
                        if (sample.hour >= 18) sample.copy(speedKmh = 24f + sample.hour - 18) else sample
                    },
                ),
            )
        }
        captureScreen("forecast_wind_two_digit") {
            CloudbasePredictorTheme(darkTheme = false) {
                ForecastScreen(
                    uiState = state,
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    @Test
    fun captureCloudForecast() {
        captureScreen("forecast_cloud") {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = simulatedState(ForecastMode.CLOUD),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    @Test
    fun captureForecastLoading() {
        captureScreen("forecast_loading") {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = PreviewData.forecastLoadingUiState.copy(
                        selectedPlace = SimulatedTestData.brauneckPlace,
                    ),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    @Test
    fun captureForecastLoadingDark() {
        captureScreen("forecast_loading_dark") {
            CloudbasePredictorTheme(darkTheme = true) {
                ForecastScreen(
                    uiState = PreviewData.forecastLoadingUiState.copy(
                        selectedPlace = SimulatedTestData.brauneckPlace,
                    ),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    @Test
    fun captureForecastError() {
        captureScreen("forecast_error") {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = PreviewData.forecastErrorUiState.copy(
                        selectedPlace = SimulatedTestData.brauneckPlace,
                    ),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    /** The only picture with the real map: it shows as much of it as has come from the network. */
    @Test
    fun captureMapSelectedPoint() {
        captureScreen("map_selected_point") {
            CloudbasePredictorTheme {
                MapScreen(
                    uiState = PreviewData.mapUiState,
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onSaveCameraPosition = { _, _, _ -> },
                )
            }
        }
    }

    // ── Raised map variants ───────────────────────────

    @Test
    fun captureThermicForecastWithMap() {
        captureScreenWithMapPanel("forecast_thermic_map") {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = simulatedState(ForecastMode.THERMIC),
                    onDateSelected = {},
                    onOpenMap = {},
                    initiallyExpandedMap = true,
                )
            }
        }
    }

    @Test
    fun captureWindForecastWithMap() {
        captureScreenWithMapPanel("forecast_wind_map") {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = simulatedState(ForecastMode.WIND),
                    onDateSelected = {},
                    onOpenMap = {},
                    initiallyExpandedMap = true,
                )
            }
        }
    }

    @Test
    fun captureCloudForecastWithMap() {
        captureScreenWithMapPanel("forecast_cloud_map") {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = simulatedState(ForecastMode.CLOUD),
                    onDateSelected = {},
                    onOpenMap = {},
                    initiallyExpandedMap = true,
                )
            }
        }
    }

    @Test
    fun captureStuveForecastWithMap() {
        captureScreenWithMapPanel("forecast_stuve_map") {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = simulatedState(ForecastMode.STUVE),
                    onDateSelected = {},
                    onOpenMap = {},
                    initiallyExpandedMap = true,
                )
            }
        }
    }

    // ── Large screens ───────────────────────────────────

    /** The forecast pane above the map of a tablet in portrait, 800 x 1280 dp less the rail. */
    @Test
    fun captureCloudForecastTabletPortrait() {
        captureScreen("large_cloud_tablet_portrait") {
            Sized(DpSize(720.dp, 816.dp)) {
                ForecastScreen(uiState = simulatedState(ForecastMode.CLOUD), onDateSelected = {}, onOpenMap = {})
            }
        }
    }

    /** The same tablet at font scale 2: the grown hour labels keep to their strip. */
    @Test
    fun captureCloudForecastTabletPortraitFont200() {
        captureScreen("large_cloud_tablet_portrait_font200") {
            Sized(DpSize(720.dp, 816.dp), fontScale = 2f) {
                ForecastScreen(uiState = simulatedState(ForecastMode.CLOUD), onDateSelected = {}, onOpenMap = {})
            }
        }
    }

    /** The rail of a phone on its side in German at font scale 1.3, beside the forecast. */
    @Test
    fun captureRailGermanLargeFont() {
        captureScreen("large_rail_de_font130") {
            Sized(DpSize(731.dp, 411.dp), fontScale = 1.3f, language = "de") {
                val labels = listOf(
                    R.string.cd_favorites,
                    R.string.settings_map,
                    R.string.title_forecast,
                    R.string.cd_settings,
                ).map { stringResource(it) }
                Row {
                    MainNavigationRail(
                        label = { labels[it.ordinal] },
                        selected = setOf(MainNavigationItem.FORECAST),
                        onClick = {},
                    )
                    ForecastScreen(
                        uiState = simulatedState(ForecastMode.THERMIC),
                        onDateSelected = {},
                        onOpenMap = {},
                        layout = WindowLayout(hasNavigationRail = true, isShort = true, arrangement = null),
                    )
                }
            }
        }
    }

    /** The one-row bar of the forecast beside the map of a phone on its side, in German at font scale 1.3. */
    @Test
    fun captureCompactBarGermanLargeFont() {
        captureScreen("large_compact_bar_de_font130") {
            Sized(DpSize(412.dp, 411.dp), fontScale = 1.3f, language = "de") {
                ForecastScreen(
                    uiState = simulatedState(ForecastMode.THERMIC),
                    onDateSelected = {},
                    onOpenMap = {},
                    layout = WindowLayout(hasNavigationRail = true, isShort = true, arrangement = null),
                    onClose = {},
                )
            }
        }
    }

    /** A tap in the middle of a narrow wind chart, where the read-out has room on neither side. */
    @Test
    fun captureWindReadOutNarrow() {
        composeRule.setContent {
            Sized(DpSize(320.dp, 411.dp), fontScale = 1.3f) {
                ForecastScreen(
                    uiState = simulatedState(ForecastMode.WIND),
                    onDateSelected = {},
                    onOpenMap = {},
                    layout = WindowLayout(hasNavigationRail = true, isShort = true, arrangement = null),
                    onClose = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(WIND_CHART_CANVAS).performTouchInput {
            click(Offset(width * 0.6f, height * 0.45f))
        }
        composeRule.waitForIdle()
        captureCurrentContent("large_wind_readout_narrow")
    }

    @Composable
    private fun Sized(
        size: DpSize,
        fontScale: Float = 1f,
        language: String = "en",
        content: @Composable () -> Unit,
    ) {
        DeviceConfigurationOverride(
            DeviceConfigurationOverride.ForcedSize(size) then
                DeviceConfigurationOverride.FontScale(fontScale) then
                DeviceConfigurationOverride.Locales(LocaleList(language)),
        ) {
            CloudbasePredictorTheme { content() }
        }
    }

    /** The list of places around Brauneck in a varied week, from the preview data; the showcase of the list. */
    @Test
    fun capturePlacesList() {
        captureScreen("places_list") {
            CloudbasePredictorTheme {
                Surface {
                    val data = PlacesOverviewPreviewData
                    PlacesOverviewList(
                        strings = forecastScreenStrings().places,
                        formatAge = PlacesOverviewPreviewData::age,
                        errorText = forecastScreenStrings()::loadError,
                        rows = buildPlacesOverviewRows(data.brauneck, data.favoritePlaces, data.state),
                        days = data.dayChips,
                        selectedDate = data.dayChips.first().date,
                        modelName = ForecastModel.ICON_SEAMLESS.displayName,
                        units = UnitPreset.METRIC_KMH.resolveDisplayUnits(),
                        nowMillis = data.nowMillis,
                        onDaySelected = { _, _ -> },
                        onPlaceSelected = {},
                        onLoad = {},
                    )
                }
            }
        }
    }

    // ── Dark theme variants ─────────────────────────────

    @Test
    fun captureThermicForecastDark() {
        captureScreen("forecast_thermic_dark") {
            CloudbasePredictorTheme(darkTheme = true) {
                ForecastScreen(
                    uiState = simulatedState(ForecastMode.THERMIC),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    @Test
    fun captureStuveForecastDark() {
        captureScreen("forecast_stuve_dark") {
            CloudbasePredictorTheme(darkTheme = true) {
                ForecastScreen(
                    uiState = simulatedState(ForecastMode.STUVE),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    @Test
    fun captureWindForecastDark() {
        captureScreen("forecast_wind_dark") {
            CloudbasePredictorTheme(darkTheme = true) {
                ForecastScreen(
                    uiState = simulatedState(ForecastMode.WIND),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    @Test
    fun captureCloudForecastDark() {
        captureScreen("forecast_cloud_dark") {
            CloudbasePredictorTheme(darkTheme = true) {
                ForecastScreen(
                    uiState = simulatedState(ForecastMode.CLOUD),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    private fun captureScreen(name: String, content: @Composable () -> Unit) {
        composeRule.setContent(content)
        composeRule.waitForIdle()
        captureCurrentContent(name)
    }

    /**
     * The map is a plain panel here (inspection mode). A real one fills up as its style and tiles come from
     * the network, so its picture would depend on the moment of the capture.
     */
    private fun captureScreenWithMapPanel(name: String, content: @Composable () -> Unit) {
        captureScreen(name) {
            CompositionLocalProvider(LocalInspectionMode provides true, content = content)
        }
    }

    private fun captureCurrentContent(name: String) {
        saveScreenshot(name, composeRule.onRoot().captureToImage())
    }
}
