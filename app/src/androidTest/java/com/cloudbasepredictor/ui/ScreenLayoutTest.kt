package com.cloudbasepredictor.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.testutil.LayoutCheck
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.checkLayouts
import com.cloudbasepredictor.testutil.layoutCases
import com.cloudbasepredictor.testutil.textLayout
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.screens.about.AboutScreen
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreen
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import com.cloudbasepredictor.ui.screens.forecast.ForecastTopBar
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
    fun forecastHeader_keepsNameReadableAndStaysLow() {
        composeRule.checkLayouts(
            cases = layoutCases(),
            variants = listOf(SHORT_NAME, COORDINATE_NAME, LONG_NAME),
            content = { name ->
                Box(Modifier.testTag(HEADER_TAG).consumeWindowInsets(WindowInsets.statusBars)) {
                    ForecastTopBar(
                        placeName = name,
                        isFavorite = false,
                        selectedMode = ForecastMode.THERMIC,
                        onModeSelected = {},
                        onFavoriteClick = {},
                        isRefreshEnabled = true,
                        isRefreshing = false,
                        onRefresh = {},
                        onOpenMap = {},
                    )
                }
            },
        ) { name ->
            val buttons = listOf(R.string.cd_favorites, R.string.action_refresh, R.string.cd_open_map)
                .map { node(hasContentDescription(context.getString(it))) }
            val modeTabs = listOf(
                ForecastTestTags.STUVE_MODE_TAB,
                ForecastTestTags.WIND_MODE_TAB,
                ForecastTestTags.THERMIC_MODE_TAB,
                ForecastTestTags.CLOUD_MODE_TAB,
            ).map { node(hasTestTag(it)) }
            checkControls(buttons)
            checkControls(
                buttons + modeTabs,
                minWidth = if (case.size.width < 360.dp) NARROW_MODE_TAB_WIDTH_DP else TOUCH_TARGET_DP,
            )

            checkName(name)

            val height = node(hasTestTag(HEADER_TAG)).boundsDp().height
            val maxHeight = if (case.size.width < 600.dp) {
                NAME_STRIP_HEIGHT_DP * case.fontScale + CONTROLS_HEIGHT_DP
            } else {
                SINGLE_ROW_HEIGHT_DP
            }
            require(height <= maxHeight + 1) { "header is $height dp high, more than $maxHeight dp" }
        }
    }

    private fun LayoutCheck.checkName(name: String) {
        val layout = node(hasText(name), useUnmergedTree = true).textLayout()
        val fontSize = layout.layoutInput.style.fontSize.value
        val minFontSize = if (name == SHORT_NAME) NAME_FONT_SIZE_SP else MIN_NAME_FONT_SIZE_SP
        require(fontSize >= minFontSize) { "name is drawn at $fontSize sp" }
        require(layout.lineCount == 1) { "name takes ${layout.lineCount} lines" }
        require(layout.getLineRight(0) <= layout.size.width + 1) { "name runs out of its place" }
        require(name == LONG_NAME || !layout.isLineEllipsized(0)) { "name is cut" }
    }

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

        const val HEADER_TAG = "header"

        const val SHORT_NAME = "Partinges"
        const val COORDINATE_NAME = "-47.6523, -111.5210"
        const val LONG_NAME = "Донаудинген-Айзенбах Südstartplatz am Schwarzwaldhochstraßenrand"

        const val NAME_FONT_SIZE_SP = 16f
        const val MIN_NAME_FONT_SIZE_SP = 12f

        // The chart needs the height: only the name strip may grow, and only with the font.
        const val NAME_STRIP_HEIGHT_DP = 22f
        const val CONTROLS_HEIGHT_DP = 50f
        const val SINGLE_ROW_HEIGHT_DP = 64f

        const val TOUCH_TARGET_DP = 48f
        const val NARROW_MODE_TAB_WIDTH_DP = 42f

        // Back, four menus, two switches, About.
        const val SETTINGS_CONTROL_COUNT = 8

        // Back, three app links and ten source links.
        const val ABOUT_CONTROL_COUNT = 14
    }
}
