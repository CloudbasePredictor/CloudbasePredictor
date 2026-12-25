package com.cloudbasepredictor.ui

import android.content.res.Configuration
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastAgeUnit
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.testutil.LayoutCase
import com.cloudbasepredictor.testutil.LayoutCheck
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.TOUCH_TARGET
import com.cloudbasepredictor.testutil.checkLayouts
import com.cloudbasepredictor.testutil.layoutCases
import com.cloudbasepredictor.testutil.layoutCasesWithRail
import com.cloudbasepredictor.testutil.textLayout
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.components.ReadableContentMaxWidth
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.screens.about.AboutScreen
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreen
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import com.cloudbasepredictor.ui.screens.forecast.ForecastTopBar
import com.cloudbasepredictor.ui.screens.forecast.forecastScreenStrings
import com.cloudbasepredictor.ui.screens.map.MapScreen
import com.cloudbasepredictor.ui.screens.map.MapUiState
import com.cloudbasepredictor.ui.screens.settings.SettingsScreen
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

/** Main controls on the narrowest and widest screens and at large font scales. */
class ScreenLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val textMeasurer = TextMeasurer(
        defaultFontFamilyResolver = createFontFamilyResolver(context),
        defaultDensity = Density(context),
        defaultLayoutDirection = LayoutDirection.Ltr,
    )

    @Test
    fun forecastHeader_keepsNameReadableAndStaysLow() {
        composeRule.checkLayouts(
            cases = layoutCases(),
            variants = listOf(SHORT_NAME, COORDINATE_NAME, LONG_NAME),
            content = { name ->
                Box(Modifier.testTag(HEADER_TAG).consumeWindowInsets(WindowInsets.statusBars)) {
                    ForecastTopBar(
                        strings = forecastScreenStrings(),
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
                minTarget = if (case.size.width < 360.dp) NARROW_MODE_TAB else TOUCH_TARGET,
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
        val nameNode = node(hasText(name), useUnmergedTree = true)
        val layout = nameNode.textLayout()
        require(layout.lineCount == 1) { "name takes ${layout.lineCount} lines" }

        // Auto-sized text reports the requested font size, so its drawn width shows the real one.
        val minFontSize = if (name == SHORT_NAME) NAME_FONT_SIZE else MIN_NAME_FONT_SIZE
        val drawn = layout.getHorizontalPosition(NAME_SAMPLE_LENGTH, usePrimaryDirection = true)
        val smallest = textMeasurer.measure(
            text = name,
            style = layout.layoutInput.style.copy(fontSize = minFontSize),
            density = layout.layoutInput.density,
        ).getHorizontalPosition(NAME_SAMPLE_LENGTH, usePrimaryDirection = true)
        require(drawn >= smallest - 1) { "name is drawn smaller than $minFontSize: $drawn < $smallest px" }

        val header = node(hasTestTag(HEADER_TAG)).boundsDp()
        require(header.inflate(1f).contains(nameNode.boundsDp().topLeft)) { "name starts outside the header" }
        require(header.inflate(1f).contains(nameNode.boundsDp().bottomRight)) { "name ends outside the header" }

        // API 34 reports an ellipsized line wider than it is drawn, so its width is not compared.
        val fits = layout.getLineRight(0) <= layout.size.width + 1
        require(if (name == LONG_NAME) fits || layout.isLineEllipsized(0) else fits && !layout.isLineEllipsized(0)) {
            "name is cut"
        }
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
    fun forecastCaption_fitsBesideTheHelpButtonAndKeepsTheModelButtonInPlace() {
        val ages = listOf(
            null,
            ForecastAge(59, ForecastAgeUnit.MINUTES),
            ForecastAge(47, ForecastAgeUnit.HOURS),
            ForecastAge(3, ForecastAgeUnit.DAYS),
        )
        val base = SimulatedTestData.forecastUiState(context).copy(selectedModel = ForecastModel.ICON_D2)
        val states = ages.map { base.copy(age = it) } + ages.map { base.copy(age = it, isStale = true) }
        val buttons = mutableMapOf<LayoutCase, Rect>()
        composeRule.checkLayouts(
            cases = layoutCases(*LANGUAGES),
            variants = states,
            content = { state -> ForecastScreen(uiState = state, onDateSelected = {}, onOpenMap = {}) },
        ) { state ->
            val button = node(hasTestTag(ForecastTestTags.MODEL_SELECTOR_BUTTON)).boundsDp()
            val expected = buttons.getOrPut(case) { button }
            require(button == expected) { "model button moved from $expected to $button" }

            val caption = node(hasTestTag(ForecastTestTags.FORECAST_CAPTION))
            val help = node(hasTestTag(ForecastTestTags.HELP_BUTTON)).boundsDp()
            require(caption.boundsDp().left >= help.right) { "caption covers the help button" }
            require(caption.boundsDp().right <= case.size.width.value) { "caption leaves the screen" }
            val spoken = caption.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            require((spoken != null) == state.isOutdated) { "screen reader text is $spoken" }
        }
    }

    @Test
    fun cloudForecast_startsBelowModelCredit() {
        val uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.CLOUD)
        composeRule.checkLayouts(
            cases = CLOUD_CASES,
            variants = listOf(ForecastModel.ECMWF_IFS, ForecastModel.BEST_MATCH),
            content = { model ->
                ForecastScreen(
                    uiState = uiState.copy(selectedModel = model, resolvedModel = ForecastModel.ICON_SEAMLESS),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            },
        ) {
            val creditBottom = node(hasTestTag(ForecastTestTags.FORECAST_CAPTION)).boundsDp().bottom
            val firstRowTop = node(hasTestTag(ForecastTestTags.CLOUD_SUNSHINE_ROW)).boundsDp().top
            require(firstRowTop >= creditBottom - 1) {
                "credit ends at $creditBottom, first row starts at $firstRowTop"
            }

            if (case.size == DpSize(360.dp, 740.dp) && case.fontScale == 1f) {
                val scroll = node(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
                    .config[SemanticsProperties.VerticalScrollAxisRange].maxValue()
                require(scroll == 0f) { "the rows need $scroll px of scrolling" }
            }
        }
    }

    @Test
    fun mapScreen_keepsControlsApart() {
        val longNamePlace = PreviewData.savedPlace.copy(name = LONG_NAME)
        composeRule.checkLayouts(
            cases = layoutCasesWithRail(*LANGUAGES),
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
            val cardControls = listOf(
                MapTestTags.SELECTION_CARD_DISMISS_ICON,
                MapTestTags.SELECTION_CARD_CLOSE_BUTTON,
                MapTestTags.SELECTION_CARD_OPEN_BUTTON,
            ).map { node(hasTestTag(it)) }
            checkControls(cardControls)
            // The buttons sit at the edges of the card, not always at the same distance from them.
            checkReadableWidth(cardControls, isCentred = false)
        }
    }

    @Test
    fun settingsScreen_keepsControlsApart() {
        composeRule.checkLayouts(
            cases = layoutCasesWithRail(*LANGUAGES),
            // Beside the navigation rail the settings have no back button.
            variants = listOf(true, false),
            content = { hasBack ->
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
                    showFoehn = true,
                    onShowFoehnChanged = {},
                    onBack = if (hasBack) ({}) else null,
                    onOpenAbout = {},
                )
            },
        ) { hasBack ->
            val controls = nodes(hasClickAction())
            val expectedControls = if (hasBack) SETTINGS_CONTROL_COUNT else SETTINGS_CONTROL_COUNT - 1
            require(controls.size == expectedControls) { "${controls.size} controls" }
            checkControls(controls, scrolling = true)
            // The menus fill the content width, so they show where it starts and ends.
            val back = nodes(hasContentDescription(string(R.string.cd_back))).map { it.id }
            checkReadableWidth(controls.filterNot { it.id in back }, isCentred = true)
        }
    }

    @Test
    fun aboutScreen_keepsTextApart() {
        composeRule.checkLayouts(
            cases = layoutCasesWithRail(*LANGUAGES),
            variants = listOf(Unit),
            content = { AboutScreen(onBack = {}) },
        ) {
            val controls = nodes(hasClickAction())
            require(controls.size == ABOUT_CONTROL_COUNT) { "${controls.size} controls" }
            // Links in running text need no 48 dp target (WCAG 2.5.8), so only the drawn text counts.
            val content = nodes(hasClickAction() or SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
            checkControls(content, scrolling = true, minTarget = DpSize.Zero)
            // Most of the text is shorter than a line and starts on the left, so only the band is checked.
            val back = node(hasContentDescription(string(R.string.cd_back)))
            val title = node(hasText(string(R.string.title_about)))
            checkReadableWidth(content.filterNot { it.id == back.id || it.id == title.id }, isCentred = false)
        }
    }

    /** The text that the screen shows in the language of the case. */
    private fun LayoutCheck.string(@StringRes id: Int): String {
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocales(LocaleList.forLanguageTags(case.language))
        return context.createConfigurationContext(configuration).getString(id)
    }

    /**
     * On a window wider than [ReadableContentMaxWidth], [content] stays in a band of that width in the
     * middle; [isCentred] content also keeps the same margin on both sides.
     */
    private fun LayoutCheck.checkReadableWidth(content: List<SemanticsNode>, isCentred: Boolean) {
        val width = case.size.width.value
        val maxWidth = ReadableContentMaxWidth.value
        if (width <= maxWidth) return
        val bounds = content.map { it.boundsDp() }
        val left = bounds.minOf { it.left }
        val right = bounds.maxOf { it.right }
        val bandLeft = (width - maxWidth) / 2
        require(left >= bandLeft - 1 && right <= bandLeft + maxWidth + 1) {
            "content spans $left..$right dp, wider than the $bandLeft..${bandLeft + maxWidth} dp band"
        }
        require(!isCentred || abs(left - (width - right)) <= 1) {
            "content is not centred: $left dp on the left, ${width - right} dp on the right"
        }
    }

    private companion object {
        val LANGUAGES = arrayOf("en", "de", "ru")

        // Every form factor, landscape included, at normal and slightly enlarged fonts.
        val CLOUD_CASES = layoutCases().filter { it.fontScale <= 1.3f }.flatMap { case ->
            listOf(case, case.copy(size = DpSize(case.size.height, case.size.width)))
        }

        const val HEADER_TAG = "header"

        const val SHORT_NAME = "Partinges"
        const val COORDINATE_NAME = "-47.6523, -111.5210"
        const val LONG_NAME = "Донаудинген-Айзенбах Südstartplatz am Schwarzwaldhochstraßenrand"

        // 16 sp less one auto-size step: 0.5 sp, or 1 sp with non-linear font scaling at 2.0.
        val NAME_FONT_SIZE = 15.sp
        val MIN_NAME_FONT_SIZE = 12.sp
        const val NAME_SAMPLE_LENGTH = 8

        // The chart needs the height: only the name strip may grow, and only with the font.
        const val NAME_STRIP_HEIGHT_DP = 22f
        const val CONTROLS_HEIGHT_DP = 50f
        const val SINGLE_ROW_HEIGHT_DP = 64f

        // Four tabs share what the 48 dp buttons leave of a 320 dp screen.
        val NARROW_MODE_TAB = DpSize(42.dp, 48.dp)

        // Back, four menus, three switches (launch sites, favorites, foehn), About.
        const val SETTINGS_CONTROL_COUNT = 9

        // Back, three app links, ten source links, the license of the forecast data and the library licenses.
        const val ABOUT_CONTROL_COUNT = 16
    }
}
