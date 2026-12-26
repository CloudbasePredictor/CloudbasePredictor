package com.cloudbasepredictor.screenshot

import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.DeviceConfigurationOverride
import android.graphics.Bitmap
import android.os.Environment
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.copyAsShell
import com.cloudbasepredictor.ui.components.MapAttributionOverlay
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.preview.OpenMeteoUsagePreviewData
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastFoehnPresentation
import com.cloudbasepredictor.ui.screens.about.AboutScreen
import com.cloudbasepredictor.ui.screens.forecast.DEFAULT_TOP_ALTITUDE_KM
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartViewport
import com.cloudbasepredictor.ui.screens.forecast.ForecastNoPlaceUiState
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.AndroidForecastScreenPlatform
import com.cloudbasepredictor.ui.screens.forecast.DeleteFavoriteDialog
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreen
import com.cloudbasepredictor.ui.screens.forecast.PlaceDialog
import com.cloudbasepredictor.ui.screens.forecast.forecastScreenStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.HELP_BUTTON
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.MODEL_SELECTOR_BUTTON
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.STUVE_CHART_CANVAS
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.THERMIC_VIEW
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_VIEW
import com.cloudbasepredictor.ui.screens.map.FavoritesDialogs
import com.cloudbasepredictor.ui.screens.map.MapCameraData
import com.cloudbasepredictor.ui.screens.map.MapPlacesState
import com.cloudbasepredictor.ui.screens.map.MapScreen
import com.cloudbasepredictor.ui.screens.map.MapUiState
import com.cloudbasepredictor.ui.screens.map.rememberFavoritesDialogsState
import com.cloudbasepredictor.ui.screens.settings.SettingsScreen
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Rule
import org.junit.Test
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.panes.WindowLayout
import com.cloudbasepredictor.ui.places.ForecastPlacesOverview
import com.cloudbasepredictor.ui.places.PlacesOverviewList
import com.cloudbasepredictor.ui.places.buildPlacesOverviewRows
import com.cloudbasepredictor.ui.preview.PlacesOverviewPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import java.io.File

/**
 * Broad screenshot capture set for design-system reviews.
 *
 * This class is separate from [ScreenshotCaptureTest] so the older screenshot capture task remains
 * stable. Run it explicitly:
 *   ./gradlew :app:connectedDebugAndroidTest \
 *       -Pandroid.testInstrumentationRunnerArguments.class=com.cloudbasepredictor.screenshot.DesignSystemScreenshotCaptureTest
 *
 * Screenshots are saved to /sdcard/Pictures/CloudbaseDesignSystemScreenshots/ on the device.
 */
class DesignSystemScreenshotCaptureTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun captureForecastThermicDay0Light() {
        captureForecastScreen("forecast_thermic_day0_light", ForecastMode.THERMIC, dayIndex = 0)
    }

    @Test
    fun captureForecastFoehnEveningLight() {
        captureFoehnDay("forecast_foehn_evening_light", ForecastFoehnPreviewData.eveningFoehnPresentation, false)
    }

    @Test
    fun captureForecastFoehnEveningDark() {
        captureFoehnDay("forecast_foehn_evening_dark", ForecastFoehnPreviewData.eveningFoehnPresentation, true)
    }

    @Test
    fun captureForecastFoehnRisingLight() {
        captureFoehnDay("forecast_foehn_rising_light", ForecastFoehnPreviewData.presentation(0), false)
    }

    @Test
    fun captureForecastThermicDay1Light() {
        captureForecastScreen("forecast_thermic_day1_light", ForecastMode.THERMIC, dayIndex = 1)
    }

    @Test
    fun captureForecastThermicDay2Light() {
        captureForecastScreen("forecast_thermic_day2_light", ForecastMode.THERMIC, dayIndex = 2)
    }

    @Test
    fun captureForecastStuveDay0Light() {
        captureForecastScreen("forecast_stuve_day0_light", ForecastMode.STUVE, dayIndex = 0)
    }

    @Test
    fun captureForecastStuveDay1Light() {
        captureForecastScreen("forecast_stuve_day1_light", ForecastMode.STUVE, dayIndex = 1)
    }

    @Test
    fun captureForecastStuveDay2Light() {
        captureForecastScreen("forecast_stuve_day2_light", ForecastMode.STUVE, dayIndex = 2)
    }

    @Test
    fun captureForecastWindDay0Light() {
        captureForecastScreen("forecast_wind_day0_light", ForecastMode.WIND, dayIndex = 0)
    }

    @Test
    fun captureForecastWindDay1Light() {
        captureForecastScreen("forecast_wind_day1_light", ForecastMode.WIND, dayIndex = 1)
    }

    @Test
    fun captureForecastWindDay2Light() {
        captureForecastScreen("forecast_wind_day2_light", ForecastMode.WIND, dayIndex = 2)
    }

    @Test
    fun captureForecastCloudDay0Light() {
        captureForecastScreen("forecast_cloud_day0_light", ForecastMode.CLOUD, dayIndex = 0)
    }

    @Test
    fun captureForecastCloudDay1Light() {
        captureForecastScreen("forecast_cloud_day1_light", ForecastMode.CLOUD, dayIndex = 1)
    }

    @Test
    fun captureForecastCloudDay2Light() {
        captureForecastScreen("forecast_cloud_day2_light", ForecastMode.CLOUD, dayIndex = 2)
    }

    @Test
    fun captureForecastThermicDay0Dark() {
        captureForecastScreen("forecast_thermic_day0_dark", ForecastMode.THERMIC, dayIndex = 0, darkTheme = true)
    }

    @Test
    fun captureForecastThermicDay1Dark() {
        captureForecastScreen("forecast_thermic_day1_dark", ForecastMode.THERMIC, dayIndex = 1, darkTheme = true)
    }

    @Test
    fun captureForecastThermicDay2Dark() {
        captureForecastScreen("forecast_thermic_day2_dark", ForecastMode.THERMIC, dayIndex = 2, darkTheme = true)
    }

    @Test
    fun captureForecastStuveDay0Dark() {
        captureForecastScreen("forecast_stuve_day0_dark", ForecastMode.STUVE, dayIndex = 0, darkTheme = true)
    }

    @Test
    fun captureForecastStuveDay1Dark() {
        captureForecastScreen("forecast_stuve_day1_dark", ForecastMode.STUVE, dayIndex = 1, darkTheme = true)
    }

    @Test
    fun captureForecastStuveDay2Dark() {
        captureForecastScreen("forecast_stuve_day2_dark", ForecastMode.STUVE, dayIndex = 2, darkTheme = true)
    }

    @Test
    fun captureForecastWindDay0Dark() {
        captureForecastScreen("forecast_wind_day0_dark", ForecastMode.WIND, dayIndex = 0, darkTheme = true)
    }

    @Test
    fun captureForecastWindDay1Dark() {
        captureForecastScreen("forecast_wind_day1_dark", ForecastMode.WIND, dayIndex = 1, darkTheme = true)
    }

    @Test
    fun captureForecastWindDay2Dark() {
        captureForecastScreen("forecast_wind_day2_dark", ForecastMode.WIND, dayIndex = 2, darkTheme = true)
    }

    @Test
    fun captureForecastCloudDay0Dark() {
        captureForecastScreen("forecast_cloud_day0_dark", ForecastMode.CLOUD, dayIndex = 0, darkTheme = true)
    }

    @Test
    fun captureForecastCloudDay1Dark() {
        captureForecastScreen("forecast_cloud_day1_dark", ForecastMode.CLOUD, dayIndex = 1, darkTheme = true)
    }

    @Test
    fun captureForecastCloudDay2Dark() {
        captureForecastScreen("forecast_cloud_day2_dark", ForecastMode.CLOUD, dayIndex = 2, darkTheme = true)
    }

    @Test
    fun captureForecastThermicDay2ZoomedOut() {
        captureForecastScreen(
            name = "forecast_thermic_day2_zoomed_out",
            mode = ForecastMode.THERMIC,
            dayIndex = 2,
            topAltitudeKm = 6.5f,
        )
    }

    @Test
    fun captureForecastStuveDay2ZoomedOut() {
        captureForecastScreen(
            name = "forecast_stuve_day2_zoomed_out",
            mode = ForecastMode.STUVE,
            dayIndex = 2,
            topAltitudeKm = 6.5f,
        )
    }

    @Test
    fun captureForecastWindDay2ZoomedOut() {
        captureForecastScreen(
            name = "forecast_wind_day2_zoomed_out",
            mode = ForecastMode.WIND,
            dayIndex = 2,
            topAltitudeKm = 6.5f,
        )
    }

    @Test
    fun captureForecastThermicDay2ZoomedOutDark() {
        captureForecastScreen(
            name = "forecast_thermic_day2_zoomed_out_dark",
            mode = ForecastMode.THERMIC,
            dayIndex = 2,
            topAltitudeKm = 6.5f,
            darkTheme = true,
        )
    }

    @Test
    fun captureForecastStuveDay2ZoomedOutDark() {
        captureForecastScreen(
            name = "forecast_stuve_day2_zoomed_out_dark",
            mode = ForecastMode.STUVE,
            dayIndex = 2,
            topAltitudeKm = 6.5f,
            darkTheme = true,
        )
    }

    @Test
    fun captureForecastWindDay2ZoomedOutDark() {
        captureForecastScreen(
            name = "forecast_wind_day2_zoomed_out_dark",
            mode = ForecastMode.WIND,
            dayIndex = 2,
            topAltitudeKm = 6.5f,
            darkTheme = true,
        )
    }

    @Test
    fun captureForecastThermicBestEffortFallback() {
        captureForecastScreen(
            name = "forecast_thermic_best_effort_fallback",
            mode = ForecastMode.THERMIC,
            dayIndex = 0,
            model = ForecastModel.BEST_MATCH,
            resolvedModel = ForecastModel.ICON_D2,
        )
    }

    @Test
    fun captureForecastThermicBestEffortFallbackDark() {
        captureForecastScreen(
            name = "forecast_thermic_best_effort_fallback_dark",
            mode = ForecastMode.THERMIC,
            dayIndex = 0,
            model = ForecastModel.BEST_MATCH,
            resolvedModel = ForecastModel.ICON_D2,
            darkTheme = true,
        )
    }

    @Test
    fun captureForecastThermicAromeModel() {
        captureForecastScreen(
            name = "forecast_thermic_arome_model",
            mode = ForecastMode.THERMIC,
            dayIndex = 0,
            model = ForecastModel.METEOFRANCE_AROME,
        )
    }

    @Test
    fun captureForecastThermicAromeModelDark() {
        captureForecastScreen(
            name = "forecast_thermic_arome_model_dark",
            mode = ForecastMode.THERMIC,
            dayIndex = 0,
            model = ForecastModel.METEOFRANCE_AROME,
            darkTheme = true,
        )
    }

    @Test
    fun captureForecastWindEcmwfModel() {
        captureForecastScreen(
            name = "forecast_wind_ecmwf_model",
            mode = ForecastMode.WIND,
            dayIndex = 0,
            model = ForecastModel.ECMWF_IFS,
        )
    }

    @Test
    fun captureForecastWindEcmwfModelDark() {
        captureForecastScreen(
            name = "forecast_wind_ecmwf_model_dark",
            mode = ForecastMode.WIND,
            dayIndex = 0,
            model = ForecastModel.ECMWF_IFS,
            darkTheme = true,
        )
    }

    @Test
    fun captureForecastThermicImperialUnits() {
        captureForecastScreen(
            name = "forecast_thermic_imperial_units",
            mode = ForecastMode.THERMIC,
            dayIndex = 0,
            unitPreset = UnitPreset.IMPERIAL,
        )
    }

    @Test
    fun captureForecastThermicImperialUnitsDark() {
        captureForecastScreen(
            name = "forecast_thermic_imperial_units_dark",
            mode = ForecastMode.THERMIC,
            dayIndex = 0,
            unitPreset = UnitPreset.IMPERIAL,
            darkTheme = true,
        )
    }

    @Test
    fun captureForecastWindAviationUnits() {
        captureForecastScreen(
            name = "forecast_wind_aviation_units",
            mode = ForecastMode.WIND,
            dayIndex = 0,
            unitPreset = UnitPreset.AVIATION,
        )
    }

    @Test
    fun captureForecastWindAviationUnitsDark() {
        captureForecastScreen(
            name = "forecast_wind_aviation_units_dark",
            mode = ForecastMode.WIND,
            dayIndex = 0,
            unitPreset = UnitPreset.AVIATION,
            darkTheme = true,
        )
    }

    @Test
    fun captureForecastWindGustsPartlyMissing() {
        captureWindWithEveningGustsMissing("forecast_wind_gusts_partly_missing", darkTheme = false)
    }

    @Test
    fun captureForecastWindGustsPartlyMissingDark() {
        captureWindWithEveningGustsMissing("forecast_wind_gusts_partly_missing_dark", darkTheme = true)
    }

    @Test
    fun captureForecastLoadingLight() {
        captureScreen("forecast_loading_light") {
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
    fun captureForecastErrorLight() {
        captureScreen("forecast_error_light") {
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

    @Test
    fun captureForecastErrorDark() {
        captureScreen("forecast_error_dark") {
            CloudbasePredictorTheme(darkTheme = true) {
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

    @Test
    fun captureForecastNoPlace() {
        captureScreen("forecast_no_place") {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = ForecastNoPlaceUiState(),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    @Test
    fun captureForecastNoPlaceDark() {
        captureScreen("forecast_no_place_dark") {
            CloudbasePredictorTheme(darkTheme = true) {
                ForecastScreen(
                    uiState = ForecastNoPlaceUiState(),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    @Test
    fun captureForecastThermicSelectedCell() {
        captureForecastSelectedCell(
            name = "forecast_thermic_selected_cell",
            mode = ForecastMode.THERMIC,
            viewTag = THERMIC_VIEW,
            offset = Offset(0.62f, 0.58f),
            darkTheme = false,
        )
    }

    @Test
    fun captureForecastThermicSelectedCellDark() {
        captureForecastSelectedCell(
            name = "forecast_thermic_selected_cell_dark",
            mode = ForecastMode.THERMIC,
            viewTag = THERMIC_VIEW,
            offset = Offset(0.62f, 0.58f),
            darkTheme = true,
        )
    }

    @Test
    fun captureForecastWindSelectedCell() {
        captureForecastSelectedCell(
            name = "forecast_wind_selected_cell",
            mode = ForecastMode.WIND,
            viewTag = WIND_VIEW,
            offset = Offset(0.55f, 0.52f),
            darkTheme = false,
        )
    }

    @Test
    fun captureForecastWindSelectedCellDark() {
        captureForecastSelectedCell(
            name = "forecast_wind_selected_cell_dark",
            mode = ForecastMode.WIND,
            viewTag = WIND_VIEW,
            offset = Offset(0.55f, 0.52f),
            darkTheme = true,
        )
    }

    @Test
    fun captureForecastStuveSelectedMidlevel() {
        captureForecastStuveSelectedMidlevel(
            name = "forecast_stuve_selected_midlevel",
            darkTheme = false,
        )
    }

    @Test
    fun captureForecastStuveSelectedMidlevelDark() {
        captureForecastStuveSelectedMidlevel(
            name = "forecast_stuve_selected_midlevel_dark",
            darkTheme = true,
        )
    }

    private fun captureForecastStuveSelectedMidlevel(
        name: String,
        darkTheme: Boolean,
    ) {
        val stuveState = simulatedState(ForecastMode.STUVE)
        composeRule.setContent {
            CloudbasePredictorTheme(darkTheme = darkTheme) {
                ForecastScreen(
                    uiState = stuveState.copy(
                        chartViewport = stuveState.chartViewport.copy(
                            visibleTopAltitudeKm = DEFAULT_TOP_ALTITUDE_KM,
                        ),
                    ),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(STUVE_CHART_CANVAS).performTouchInput {
            click(Offset(width * 0.48f, height * 0.47f))
        }
        composeRule.waitForIdle()
        captureCurrentContent(name)
    }

    @Test
    fun captureThermicHelpDialogLight() {
        captureForecastHelpDialog("dialog_help_thermic_light", ForecastMode.THERMIC, darkTheme = false)
    }

    @Test
    fun captureThermicHelpDialogDark() {
        captureForecastHelpDialog("dialog_help_thermic_dark", ForecastMode.THERMIC, darkTheme = true)
    }

    @Test
    fun captureStuveHelpDialogLight() {
        captureForecastHelpDialog("dialog_help_stuve_light", ForecastMode.STUVE, darkTheme = false)
    }

    @Test
    fun captureStuveHelpDialogDark() {
        captureForecastHelpDialog("dialog_help_stuve_dark", ForecastMode.STUVE, darkTheme = true)
    }

    @Test
    fun captureWindHelpDialogLight() {
        captureForecastHelpDialog("dialog_help_wind_light", ForecastMode.WIND, darkTheme = false)
    }

    @Test
    fun captureWindHelpDialogDark() {
        captureForecastHelpDialog("dialog_help_wind_dark", ForecastMode.WIND, darkTheme = true)
    }

    @Test
    fun captureCloudHelpDialogLight() {
        captureForecastHelpDialog("dialog_help_cloud_light", ForecastMode.CLOUD, darkTheme = false)
    }

    @Test
    fun captureCloudHelpDialogDark() {
        captureForecastHelpDialog("dialog_help_cloud_dark", ForecastMode.CLOUD, darkTheme = true)
    }

    @Test
    fun captureModelSelectorSheetLight() {
        captureModelSelectorSheet("sheet_model_selector_light", darkTheme = false)
    }

    @Test
    fun captureModelSelectorSheetDark() {
        captureModelSelectorSheet("sheet_model_selector_dark", darkTheme = true)
    }

    @Test
    fun captureSaveFavoriteNewDialogLight() {
        captureDialog("dialog_save_favorite_new_light") {
            PlaceDialogSample(isFavorite = false)
        }
    }

    @Test
    fun captureSaveFavoriteNewDialogDark() {
        captureDialog(
            name = "dialog_save_favorite_new_dark",
            darkTheme = true,
        ) {
            PlaceDialogSample(isFavorite = false)
        }
    }

    @Test
    fun captureSaveFavoriteEditDialogLight() {
        captureDialog("dialog_save_favorite_edit_light") {
            PlaceDialogSample(isFavorite = true)
        }
    }

    @Test
    fun captureSaveFavoriteEditDialogDark() {
        captureDialog(
            name = "dialog_save_favorite_edit_dark",
            darkTheme = true,
        ) {
            PlaceDialogSample(isFavorite = true)
        }
    }

    @Test
    fun captureDeleteFavoriteDialogLight() {
        captureDialog("dialog_delete_favorite_light") { DeleteFavoriteDialogSample() }
    }

    @Test
    fun captureDeleteFavoriteDialogDark() {
        captureDialog(name = "dialog_delete_favorite_dark", darkTheme = true) { DeleteFavoriteDialogSample() }
    }

    @Test
    fun captureMapSelectedPointLight() {
        captureMapScreen("map_selected_point_light", darkTheme = false)
    }

    @Test
    fun captureMapSelectedPointDark() {
        captureMapScreen("map_selected_point_dark", darkTheme = true)
    }

    @Test
    fun captureMapSelectedLaunchSiteLight() {
        captureMapScreen(
            name = "map_selected_launch_site_light",
            darkTheme = false,
            uiState = PreviewData.mapUiState.copy(
                selectedPlace = null,
                selectedLaunchSite = PreviewData.paraglidingLaunchSite,
            ),
        )
    }

    @Test
    fun captureMapSelectedLaunchSiteDark() {
        captureMapScreen(
            name = "map_selected_launch_site_dark",
            darkTheme = true,
            uiState = PreviewData.mapUiState.copy(
                selectedPlace = null,
                selectedLaunchSite = PreviewData.paraglidingLaunchSite,
            ),
        )
    }

    @Test
    fun captureMapTopoSelectedPointLight() {
        captureMapScreen(
            name = "map_topo_selected_point_light",
            darkTheme = false,
            uiState = PreviewData.mapUiState.copy(
                mapLayer = MapLayerPreference.OPENTOPOMAP,
            ),
        )
    }

    @Test
    fun captureMapTopoSelectedPointDark() {
        captureMapScreen(
            name = "map_topo_selected_point_dark",
            darkTheme = true,
            uiState = PreviewData.mapUiState.copy(
                mapLayer = MapLayerPreference.OPENTOPOMAP,
            ),
        )
    }

    @Test
    fun captureMapLayerMenu() {
        captureMapLayerMenu("map_layer_menu", darkTheme = false)
    }

    @Test
    fun captureMapLayerMenuDark() {
        captureMapLayerMenu("map_layer_menu_dark", darkTheme = true)
    }

    @Test
    fun captureMapAttributionDialog() {
        captureMapAttributionDialog("dialog_map_attribution", darkTheme = false)
    }

    @Test
    fun captureMapAttributionDialogDark() {
        captureMapAttributionDialog("dialog_map_attribution_dark", darkTheme = true)
    }

    @Test
    fun captureFavoritesDialogLight() {
        captureFavoritesDialog("dialog_favorites_list_light", darkTheme = false)
    }

    @Test
    fun captureFavoritesDialogDark() {
        captureFavoritesDialog("dialog_favorites_list_dark", darkTheme = true)
    }

    @Test
    fun captureLaunchSitesSheetLight() {
        capturePlacesSheet("sheet_launch_sites_light", MapTestTags.LAUNCH_SITES_CHIP, darkTheme = false)
    }

    @Test
    fun captureLaunchSitesSheetDark() {
        capturePlacesSheet("sheet_launch_sites_dark", MapTestTags.LAUNCH_SITES_CHIP, darkTheme = true)
    }

    @Test
    fun captureRecentSheetLight() {
        capturePlacesSheet("sheet_recent_light", MapTestTags.RECENT_CHIP, darkTheme = false)
    }

    @Test
    fun captureRecentSheetDark() {
        capturePlacesSheet("sheet_recent_dark", MapTestTags.RECENT_CHIP, darkTheme = true)
    }

    @Test
    fun captureFavoritesDialogEmptyLight() {
        captureFavoritesDialogEmpty("dialog_favorites_empty_light", darkTheme = false)
    }

    @Test
    fun captureFavoritesDialogEmptyDark() {
        captureFavoritesDialogEmpty("dialog_favorites_empty_dark", darkTheme = true)
    }

    @Test
    fun captureManualFavoriteDialogLight() {
        captureManualFavoriteDialog("dialog_manual_favorite_light", darkTheme = false)
    }

    @Test
    fun captureManualFavoriteDialogDark() {
        captureManualFavoriteDialog("dialog_manual_favorite_dark", darkTheme = true)
    }

    @Test
    fun captureSettingsLightRealMetric() {
        captureSettingsScreen(
            name = "settings_light_real_metric",
            darkTheme = false,
            dataSource = DataSourcePreference.REAL,
            theme = ThemePreference.LIGHT,
            unitPreset = UnitPreset.METRIC_MPS,
        )
    }

    @Test
    fun captureSettingsLightAutoMetric() {
        captureSettingsScreen(
            name = "settings_light_auto_metric",
            darkTheme = false,
            dataSource = DataSourcePreference.REAL,
            theme = ThemePreference.AUTO,
            unitPreset = UnitPreset.METRIC_MPS,
        )
    }

    @Test
    fun captureSettingsDarkSimulatedImperial() {
        captureSettingsScreen(
            name = "settings_dark_simulated_imperial",
            darkTheme = true,
            dataSource = DataSourcePreference.SIMULATED,
            theme = ThemePreference.DARK,
            unitPreset = UnitPreset.IMPERIAL,
        )
    }

    @Test
    fun captureSettingsDarkAutoMetric() {
        captureSettingsScreen(
            name = "settings_dark_auto_metric",
            darkTheme = true,
            dataSource = DataSourcePreference.REAL,
            theme = ThemePreference.AUTO,
            unitPreset = UnitPreset.METRIC_MPS,
        )
    }

    @Test
    fun captureSettingsDataSourceMenu() {
        captureSettingsDropdown(
            name = "settings_data_source_menu",
            fieldText = "Real",
            darkTheme = false,
            dataSource = DataSourcePreference.REAL,
            theme = ThemePreference.LIGHT,
            unitPreset = UnitPreset.METRIC_MPS,
        )
    }

    @Test
    fun captureSettingsDataSourceMenuDark() {
        captureSettingsDropdown(
            name = "settings_data_source_menu_dark",
            fieldText = "Real",
            darkTheme = true,
            dataSource = DataSourcePreference.REAL,
            theme = ThemePreference.DARK,
            unitPreset = UnitPreset.METRIC_MPS,
        )
    }

    @Test
    fun captureSettingsThemeMenu() {
        captureSettingsDropdown(
            name = "settings_theme_menu",
            fieldText = "Light",
            darkTheme = false,
            dataSource = DataSourcePreference.REAL,
            theme = ThemePreference.LIGHT,
            unitPreset = UnitPreset.METRIC_MPS,
        )
    }

    @Test
    fun captureSettingsThemeMenuDark() {
        captureSettingsDropdown(
            name = "settings_theme_menu_dark",
            fieldText = "Dark",
            darkTheme = true,
            dataSource = DataSourcePreference.REAL,
            theme = ThemePreference.DARK,
            unitPreset = UnitPreset.METRIC_MPS,
        )
    }

    @Test
    fun captureSettingsUnitsMenu() {
        captureSettingsDropdown(
            name = "settings_units_menu",
            fieldText = "Metric (m/s)",
            darkTheme = false,
            dataSource = DataSourcePreference.REAL,
            theme = ThemePreference.LIGHT,
            unitPreset = UnitPreset.METRIC_MPS,
        )
    }

    @Test
    fun captureSettingsUnitsMenuDark() {
        captureSettingsDropdown(
            name = "settings_units_menu_dark",
            fieldText = "Metric (m/s)",
            darkTheme = true,
            dataSource = DataSourcePreference.REAL,
            theme = ThemePreference.DARK,
            unitPreset = UnitPreset.METRIC_MPS,
        )
    }

    @Test
    fun captureAboutLight() {
        captureScreen("about_light") {
            CloudbasePredictorTheme {
                AboutScreen(onBack = {}, openMeteoUsage = OpenMeteoUsagePreviewData.usage)
            }
        }
    }

    @Test
    fun captureAboutDark() {
        captureScreen("about_dark") {
            CloudbasePredictorTheme(darkTheme = true) {
                AboutScreen(onBack = {}, openMeteoUsage = OpenMeteoUsagePreviewData.usage)
            }
        }
    }

    @Composable
    private fun PlaceDialogSample(isFavorite: Boolean) {
        PlaceDialog(
            strings = forecastScreenStrings(),
            platform = AndroidForecastScreenPlatform,
            placeId = null,
            currentName = if (isFavorite) PreviewData.savedPlace.name else "",
            isFavorite = isFavorite,
            onSave = {},
            onDelete = {},
            onShareLink = {},
            onDismiss = {},
        )
    }

    @Composable
    private fun DeleteFavoriteDialogSample() {
        DeleteFavoriteDialog(
            strings = forecastScreenStrings(),
            platform = AndroidForecastScreenPlatform,
            placeName = PreviewData.savedPlace.name,
            onDelete = {},
            onDismiss = {},
        )
    }

    private fun captureForecastScreen(
        name: String,
        mode: ForecastMode,
        dayIndex: Int,
        topAltitudeKm: Float = ForecastChartViewport().visibleTopAltitudeKm,
        model: ForecastModel = ForecastModel.ICON_SEAMLESS,
        resolvedModel: ForecastModel = model,
        unitPreset: UnitPreset = UnitPreset.METRIC_KMH,
        darkTheme: Boolean = false,
    ) {
        captureScreen(name) {
            CloudbasePredictorTheme(darkTheme = darkTheme) {
                ForecastScreen(
                    uiState = simulatedState(
                        mode = mode,
                        dayIndex = dayIndex,
                        topAltitudeKm = topAltitudeKm,
                        model = model,
                        resolvedModel = resolvedModel,
                        unitPreset = unitPreset,
                    ),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    /**
     * The foehn strip and the day chips of [presentation] over the simulated Thermic forecast: the label of the day
     * stands only on a run of the day's level.
     */
    private fun captureFoehnDay(name: String, presentation: ForecastFoehnPresentation, darkTheme: Boolean) {
        val state = simulatedState(mode = ForecastMode.THERMIC)
        captureScreen(name) {
            CloudbasePredictorTheme(darkTheme = darkTheme) {
                ForecastScreen(
                    uiState = state.copy(
                        selectedDayIndex = 0,
                        dayChips = presentation.dayChips,
                        foehn = presentation.foehn,
                    ),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    /** The gust strip with the evening hours missing, which it hatches in grey. */
    private fun captureWindWithEveningGustsMissing(name: String, darkTheme: Boolean) {
        val state = simulatedState(mode = ForecastMode.WIND)
        val surfaceWind = state.windChart.surfaceWind.map { sample ->
            if (sample.hour >= GUSTS_MISSING_FROM_HOUR) sample.copy(gustKmh = null) else sample
        }
        captureScreen(name) {
            CloudbasePredictorTheme(darkTheme = darkTheme) {
                ForecastScreen(
                    uiState = state.copy(windChart = state.windChart.copy(surfaceWind = surfaceWind)),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
    }

    private fun simulatedState(
        mode: ForecastMode,
        dayIndex: Int = 0,
        topAltitudeKm: Float = ForecastChartViewport().visibleTopAltitudeKm,
        model: ForecastModel = ForecastModel.ICON_SEAMLESS,
        resolvedModel: ForecastModel = model,
        unitPreset: UnitPreset = UnitPreset.METRIC_KMH,
    ): ForecastReadyUiState {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return SimulatedTestData.forecastUiState(
            context = context,
            mode = mode,
            dayIndex = dayIndex,
            topAltitudeKm = topAltitudeKm,
        ).copy(
            selectedModel = model,
            resolvedModel = resolvedModel,
            forecastText = "Day $dayIndex ${mode.fileName} forecast for Brauneck Sud.",
            favoritePlaces = PreviewData.favoritePlaces,
            unitPreset = unitPreset,
            displayUnits = unitPreset.resolveDisplayUnits(),
        )
    }

    private fun captureForecastSelectedCell(
        name: String,
        mode: ForecastMode,
        viewTag: String,
        offset: Offset,
        darkTheme: Boolean,
    ) {
        composeRule.setContent {
            CloudbasePredictorTheme(darkTheme = darkTheme) {
                ForecastScreen(
                    uiState = simulatedState(mode),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(viewTag).performTouchInput {
            click(Offset(width * offset.x, height * offset.y))
        }
        composeRule.waitForIdle()
        captureCurrentContent(name)
    }

    private fun captureForecastHelpDialog(
        name: String,
        mode: ForecastMode,
        darkTheme: Boolean,
    ) {
        composeRule.setContent {
            CloudbasePredictorTheme(darkTheme = darkTheme) {
                ForecastScreen(
                    uiState = simulatedState(mode),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(HELP_BUTTON).performClick()
        composeRule.waitForIdle()
        captureCurrentWindow(name)
    }

    @Test
    fun capturePlacesListLight() = capturePlacesList("places_list_light", darkTheme = false)

    @Test
    fun capturePlacesListDark() = capturePlacesList("places_list_dark", darkTheme = true)

    /** In Russian, with a row whose download failed offline and one the service asked to wait. */
    @Test
    fun capturePlacesListRussian() = capturePlacesList("places_list_ru", darkTheme = false, language = "ru")

    /** The actions of a favorite over the list: open, rename, share link and delete. */
    @Test
    fun capturePlacesListActions() = capturePlacesList(
        name = "places_list_actions",
        darkTheme = false,
        openActionsOf = PlacesOverviewPreviewData.favoritePlaces[1],
    )

    /** A phone on its side: the place name stands in the column beside the chart. */
    @Test
    fun capturePlacesListBesideChart() = capturePlacesList(
        name = "places_list_beside_chart",
        darkTheme = false,
        layout = WindowLayout(hasNavigationRail = false, isShort = true, arrangement = null),
    )

    /** The width of the sheet on a tablet and in a wide browser window: a whole week beside the names. */
    @Test
    fun capturePlacesListWide() {
        captureScreen("places_list_wide") {
            CloudbasePredictorTheme {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Surface(modifier = Modifier.width(560.dp)) {
                        val data = PlacesOverviewPreviewData
                        PlacesOverviewList(
                            strings = forecastScreenStrings().places,
                            formatAge = PlacesOverviewPreviewData::age,
                            errorText = forecastScreenStrings()::loadError,
                            rows = buildPlacesOverviewRows(data.brauneck, data.favoritePlaces, data.state),
                            days = data.dayChips,
                            selectedDate = data.dayChips[1].date,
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
    }

    /**
     * The list of places over the forecast, with the varied week of the preview data around Brauneck: the
     * showcase picture of the list.
     */
    private fun capturePlacesList(
        name: String,
        darkTheme: Boolean,
        layout: WindowLayout = WindowLayout(hasNavigationRail = false, isShort = false, arrangement = null),
        language: String = "en",
        openActionsOf: SavedPlace? = null,
    ) {
        val data = PlacesOverviewPreviewData
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.Locales(LocaleList(language))) {
                CloudbasePredictorTheme(darkTheme = darkTheme) {
                ForecastScreen(
                    uiState = simulatedState(mode = ForecastMode.THERMIC).copy(
                        selectedPlace = data.brauneck,
                        favoritePlaces = data.favoritePlaces,
                        dayChips = data.dayChips,
                        selectedDayIndex = 0,
                    ),
                    onDateSelected = {},
                    onOpenMap = {},
                    layout = layout,
                    placesOverview = ForecastPlacesOverview(data.state, data.nowMillis),
                )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ForecastTestTags.PLACE_NAME_BUTTON).performClick()
        composeRule.waitForIdle()
        if (openActionsOf != null) {
            composeRule.onNodeWithTag("${ForecastTestTags.PLACES_ACTIONS_PREFIX}${openActionsOf.id}").performClick()
            composeRule.waitForIdle()
        }
        captureCurrentWindow(name)
    }

    private fun captureModelSelectorSheet(
        name: String,
        darkTheme: Boolean,
    ) {
        composeRule.setContent {
            CloudbasePredictorTheme(darkTheme = darkTheme) {
                ForecastScreen(
                    uiState = simulatedState(
                        mode = ForecastMode.THERMIC,
                        model = ForecastModel.BEST_MATCH,
                        resolvedModel = ForecastModel.ICON_D2,
                    ),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MODEL_SELECTOR_BUTTON).performClick()
        composeRule.waitForIdle()
        captureCurrentWindow(name)
    }

    private fun captureMapScreen(
        name: String,
        darkTheme: Boolean,
        uiState: MapUiState = PreviewData.mapUiState,
    ) {
        captureScreen(name) {
            CloudbasePredictorTheme(darkTheme = darkTheme) {
                MapScreen(
                    uiState = uiState,
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onSaveCameraPosition = { _, _, _ -> },
                )
            }
        }
    }

    private fun captureMapLayerMenu(
        name: String,
        darkTheme: Boolean,
    ) {
        composeRule.setContent {
            CloudbasePredictorTheme(darkTheme = darkTheme) {
                MapScreen(
                    uiState = PreviewData.mapUiState.copy(
                        mapLayer = MapLayerPreference.ESRI_WORLD_IMAGERY,
                    ),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onSaveCameraPosition = { _, _, _ -> },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MapTestTags.LAYER_BUTTON).performClick()
        composeRule.waitForIdle()
        captureCurrentWindow(name)
    }

    private fun captureMapAttributionDialog(
        name: String,
        darkTheme: Boolean,
    ) {
        composeRule.setContent {
            CloudbasePredictorTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.BottomEnd,
                    ) {
                        MapAttributionOverlay(
                            text = "OpenFreeMap + ParaglidingEarth",
                            detailText = "OpenFreeMap, OpenStreetMap, and ParaglidingEarth attribution details.",
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MapTestTags.ATTRIBUTION_OVERLAY).performClick()
        composeRule.waitForIdle()
        captureCurrentWindow(name)
    }

    private fun showMapWithFavorites(uiState: MapUiState, darkTheme: Boolean) {
        composeRule.setContent {
            CloudbasePredictorTheme(darkTheme = darkTheme) {
                val dialogs = rememberFavoritesDialogsState()
                MapScreen(
                    uiState = uiState,
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onFavoritesClick = dialogs::open,
                    onSaveCameraPosition = { _, _, _ -> },
                )
                FavoritesDialogs(
                    state = dialogs,
                    favorites = uiState.favoritePlaces,
                    opensAtStart = false,
                    onPlaceClick = {},
                    onManualFavoriteSave = {},
                )
            }
        }
    }

    private fun captureFavoritesDialog(
        name: String,
        darkTheme: Boolean,
    ) {
        showMapWithFavorites(PreviewData.mapUiState, darkTheme)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_CHIP).performClick()
        composeRule.waitForIdle()
        captureCurrentWindow(name)
    }

    /** The sheet that [chip] opens over the map around the Brauneck, with the sites and places of the previews. */
    private fun capturePlacesSheet(name: String, chip: String, darkTheme: Boolean) {
        val center = PreviewData.mapCenter
        composeRule.setContent {
            CloudbasePredictorTheme(darkTheme = darkTheme) {
                MapScreen(
                    uiState = PreviewData.mapUiState.copy(
                        selectedPlace = null,
                        initialCamera = MapCameraData(center.latitude, center.longitude, zoom = 11.0),
                        launchSites = PlacesSheetPreviewData.launchSites,
                    ),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onSaveCameraPosition = { _, _, _ -> },
                    places = MapPlacesState(
                        // As long ago as in the previews, so that the times read "today" and "yesterday".
                        recentPlaces = PlacesSheetPreviewData.recentPlaces.map { place ->
                            val age = PlacesSheetPreviewData.NOW_MILLIS - place.openedAtMillis
                            place.copy(openedAtMillis = System.currentTimeMillis() - age)
                        },
                        loadLaunchSites = { PlacesSheetPreviewData.launchSites },
                    ),
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(chip).performClick()
        composeRule.waitForIdle()
        captureCurrentWindow(name)
    }

    private fun captureFavoritesDialogEmpty(
        name: String,
        darkTheme: Boolean,
    ) {
        showMapWithFavorites(PreviewData.mapUiState.copy(selectedPlace = null, favoritePlaces = emptyList()), darkTheme)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_CHIP).performClick()
        composeRule.waitForIdle()
        captureCurrentWindow(name)
    }

    private fun captureManualFavoriteDialog(
        name: String,
        darkTheme: Boolean,
    ) {
        showMapWithFavorites(PreviewData.mapUiState, darkTheme)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_CHIP).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MapTestTags.ADD_MANUAL_FAVORITE_BUTTON).performClick()
        composeRule.waitForIdle()
        captureCurrentWindow(name)
    }

    private fun captureSettingsScreen(
        name: String,
        darkTheme: Boolean,
        dataSource: DataSourcePreference,
        theme: ThemePreference,
        unitPreset: UnitPreset,
    ) {
        captureScreen(name) {
            CloudbasePredictorTheme(darkTheme = darkTheme) {
                SettingsScreen(
                    dataSource = dataSource,
                    onDataSourceChanged = {},
                    theme = theme,
                    onThemeChanged = {},
                    language = AppLanguage.SYSTEM,
                    onLanguageChanged = {},
                    unitPreset = unitPreset,
                    onUnitPresetChanged = {},
                    showLaunchSites = true,
                    onShowLaunchSitesChanged = {},
                    startWithFavorites = true,
                    onStartWithFavoritesChanged = {},
                    showFoehn = true,
                    onShowFoehnChanged = {},
                    onBack = {},
                    onOpenAbout = {},
                )
            }
        }
    }

    private fun captureSettingsDropdown(
        name: String,
        fieldText: String,
        darkTheme: Boolean,
        dataSource: DataSourcePreference,
        theme: ThemePreference,
        unitPreset: UnitPreset,
    ) {
        composeRule.setContent {
            CloudbasePredictorTheme(darkTheme = darkTheme) {
                SettingsScreen(
                    dataSource = dataSource,
                    onDataSourceChanged = {},
                    theme = theme,
                    onThemeChanged = {},
                    language = AppLanguage.SYSTEM,
                    onLanguageChanged = {},
                    unitPreset = unitPreset,
                    onUnitPresetChanged = {},
                    showLaunchSites = true,
                    onShowLaunchSitesChanged = {},
                    startWithFavorites = true,
                    onStartWithFavoritesChanged = {},
                    showFoehn = true,
                    onShowFoehnChanged = {},
                    onBack = {},
                    onOpenAbout = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(fieldText).performClick()
        composeRule.waitForIdle()
        captureCurrentWindow(name)
    }

    private fun captureDialog(
        name: String,
        darkTheme: Boolean = false,
        dialog: @Composable () -> Unit,
    ) {
        composeRule.setContent {
            CloudbasePredictorTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    dialog()
                }
            }
        }
        composeRule.waitForIdle()
        captureCurrentWindow(name)
    }

    private fun captureScreen(name: String, content: @Composable () -> Unit) {
        composeRule.setContent(content)
        composeRule.waitForIdle()
        captureCurrentContent(name)
    }

    private fun captureCurrentContent(name: String) {
        val bitmap = composeRule.onRoot().captureToImage()
            .let { imageBitmap ->
                val androidBitmap = Bitmap.createBitmap(
                    imageBitmap.width,
                    imageBitmap.height,
                    Bitmap.Config.ARGB_8888,
                )
                val buffer = IntArray(imageBitmap.width * imageBitmap.height)
                imageBitmap.readPixels(buffer)
                androidBitmap.setPixels(
                    buffer, 0, imageBitmap.width,
                    0, 0, imageBitmap.width, imageBitmap.height,
                )
                androidBitmap
            }

        saveBitmap(name, bitmap)
    }

    private fun captureCurrentWindow(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        composeRule.waitForIdle()
        instrumentation.waitForIdleSync()
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot()) {
            "Unable to capture device screenshot"
        }
        saveBitmap(name, bitmap)
    }

    private fun saveBitmap(name: String, bitmap: Bitmap) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(
            requireNotNull(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)),
            OUTPUT_DIR,
        )
        dir.mkdirs()
        val file = File(dir, "$name.png")
        file.outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        val sharedDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            OUTPUT_DIR,
        )
        copyAsShell(file.absolutePath, sharedDir.absolutePath)
    }

    private val ForecastMode.fileName: String
        get() = name.lowercase()

    private companion object {
        const val OUTPUT_DIR = "CloudbaseDesignSystemScreenshots"

        /** From this hour on the partly gusty forecast has no gust values. */
        const val GUSTS_MISSING_FROM_HOUR = 18
    }
}
