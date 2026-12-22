package com.cloudbasepredictor.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.testutil.LayoutCheck
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.checkLayouts
import com.cloudbasepredictor.testutil.layoutCases
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.screens.about.AboutScreen
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreen
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import com.cloudbasepredictor.ui.screens.map.MapScreen
import com.cloudbasepredictor.ui.screens.map.MapUiState
import com.cloudbasepredictor.ui.screens.settings.SettingsScreen
import org.junit.Rule
import org.junit.Test

/** Main controls on the narrowest and widest screens and at large font scales. */
class ScreenLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun forecastScreen_keepsControlsApart() {
        val uiState = SimulatedTestData.forecastUiState(context).copy(
            selectedModel = ForecastModel.BEST_MATCH,
            resolvedModel = ForecastModel.ICON_SEAMLESS,
        )
        composeRule.checkLayouts(
            cases = layoutCases(),
            variants = ForecastMode.entries,
            content = { mode ->
                ForecastScreen(
                    uiState = uiState.copy(selectedForecastMode = mode),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            },
        ) {
            checkControls(
                listOf(
                    ForecastTestTags.HELP_BUTTON,
                    ForecastTestTags.MODEL_SELECTOR_BUTTON,
                    "${ForecastTestTags.DAY_CHIP_PREFIX}0",
                ).map { node(hasTestTag(it)) },
            )
        }
    }

    @Test
    fun mapScreen_keepsControlsApart() {
        val longNamePlace = PreviewData.savedPlace.copy(name = LONG_NAME)
        composeRule.checkLayouts(
            cases = layoutCases(*LANGUAGES),
            variants = listOf(
                MapUiState(selectedPlace = longNamePlace),
                MapUiState(selectedLaunchSite = PreviewData.paraglidingLaunchSite),
            ),
            content = { uiState ->
                // The map itself draws nothing in inspection mode; only the controls matter here.
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    MapScreen(
                        uiState = uiState,
                        onMapTapped = { _, _ -> },
                        onFavoriteTapped = {},
                        onLaunchSiteTapped = {},
                        onOpenForecast = {},
                        onFavoriteClick = {},
                        onSaveCameraPosition = { _, _, _ -> },
                    )
                }
            },
        ) {
            checkControls(
                listOf(
                    MapTestTags.FAVORITES_BUTTON,
                    MapTestTags.SETTINGS_BUTTON,
                    MapTestTags.CURRENT_LOCATION_BUTTON,
                    MapTestTags.LAYER_BUTTON,
                ).map { node(hasTestTag(it)) },
            )
            // A tall card may cover the map buttons until it is dismissed, so it is checked apart.
            checkControls(
                listOf(
                    MapTestTags.SELECTION_CARD_DISMISS_ICON,
                    MapTestTags.SELECTION_CARD_CLOSE_BUTTON,
                    MapTestTags.SELECTION_CARD_OPEN_BUTTON,
                ).map { node(hasTestTag(it)) },
            )
        }
    }

    @Test
    fun settingsScreen_keepsControlsApart() {
        composeRule.checkLayouts(
            cases = layoutCases(*LANGUAGES),
            variants = listOf(Unit),
            content = {
                SettingsScreen(
                    dataSource = PreviewData.settingsRealDataSource,
                    onDataSourceChanged = {},
                    theme = PreviewData.settingsAutoTheme,
                    onThemeChanged = {},
                    language = AppLanguage.SYSTEM,
                    onLanguageChanged = {},
                    unitPreset = PreviewData.settingsImperialUnits,
                    onUnitPresetChanged = {},
                    showLaunchSites = true,
                    onShowLaunchSitesChanged = {},
                    startWithFavorites = false,
                    onStartWithFavoritesChanged = {},
                    onBack = {},
                    onOpenAbout = {},
                )
            },
        ) {
            checkScrollingControls(expectedCount = SETTINGS_CONTROL_COUNT)
        }
    }

    @Test
    fun aboutScreen_keepsControlsApart() {
        composeRule.checkLayouts(
            cases = layoutCases(*LANGUAGES),
            variants = listOf(Unit),
            content = { AboutScreen(onBack = {}) },
        ) {
            checkScrollingControls(expectedCount = ABOUT_CONTROL_COUNT)
        }
    }

    private fun LayoutCheck.checkScrollingControls(expectedCount: Int) {
        val controls = nodes(hasClickAction())
        require(controls.size == expectedCount) { "${controls.size} controls instead of $expectedCount" }
        checkControls(controls, scrolling = true)
    }

    private companion object {
        val LANGUAGES = arrayOf("en", "de", "ru")

        const val LONG_NAME = "Донаудинген-Айзенбах Südstartplatz am Schwarzwaldhochstraßenrand"

        // Back, four menus, two switches, About.
        const val SETTINGS_CONTROL_COUNT = 8

        // Back, three app links and ten source links.
        const val ABOUT_CONTROL_COUNT = 14
    }
}
