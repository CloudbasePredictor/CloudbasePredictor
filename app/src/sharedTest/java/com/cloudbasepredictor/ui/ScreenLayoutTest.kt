package com.cloudbasepredictor.ui

import com.cloudbasepredictor.data.search.PlaceSearch
import com.cloudbasepredictor.data.search.PlaceSearchState
import com.cloudbasepredictor.data.search.SearchOrigin
import com.cloudbasepredictor.ui.places.MapSearchTestTags
import com.cloudbasepredictor.ui.screens.map.MapPlacesState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import android.content.res.Configuration
import android.os.LocaleList
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastAgeUnit
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.testutil.LayoutCase
import com.cloudbasepredictor.testutil.LayoutCheck
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.SystemBars
import com.cloudbasepredictor.testutil.TOUCH_TARGET
import com.cloudbasepredictor.testutil.checkLayouts
import com.cloudbasepredictor.testutil.layoutCases
import com.cloudbasepredictor.testutil.MIN_NAME_FONT_SIZE
import com.cloudbasepredictor.testutil.OWN_LINE_NAME_FONT_SIZE
import com.cloudbasepredictor.testutil.PLACE_ROW_HEIGHT_DP
import com.cloudbasepredictor.testutil.ROW_NAME_FONT_SIZE
import com.cloudbasepredictor.testutil.checkCaption
import com.cloudbasepredictor.testutil.checkName
import com.cloudbasepredictor.testutil.checkNothingOnThePlot
import com.cloudbasepredictor.testutil.headerMaxHeight
import com.cloudbasepredictor.testutil.largeWindow
import com.cloudbasepredictor.testutil.layoutCasesWithRail
import com.cloudbasepredictor.testutil.isWholeLine
import com.cloudbasepredictor.testutil.textLayout
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.components.ReadableContentMaxWidth
import com.cloudbasepredictor.ui.components.rememberRestingMapLoader
import com.cloudbasepredictor.ui.panes.MainNavigationItem
import com.cloudbasepredictor.ui.panes.MainNavigationRail
import com.cloudbasepredictor.ui.panes.NAVIGATION_RAIL_WIDTH_DP
import com.cloudbasepredictor.ui.panes.WindowLayout
import com.cloudbasepredictor.ui.preview.OpenMeteoUsagePreviewData
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.screens.about.AboutScreen
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreen
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import com.cloudbasepredictor.ui.screens.forecast.ForecastTopBar
import com.cloudbasepredictor.ui.screens.forecast.buildForecastDayChip
import com.cloudbasepredictor.ui.screens.forecast.forecastScreenStrings
import com.cloudbasepredictor.ui.screens.map.MapPane
import com.cloudbasepredictor.ui.screens.map.MapScreen
import com.cloudbasepredictor.ui.screens.map.MapUiState
import com.cloudbasepredictor.ui.screens.settings.SettingsScreen
import com.cloudbasepredictor.ui.text.AndroidForecastTexts
import com.cloudbasepredictor.ui.text.AndroidStringResources
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Main controls on the narrowest and widest screens and at large font scales. */
@RunWith(AndroidJUnit4::class)
class ScreenLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun forecastHeader_keepsNameReadableAndStaysLow() {
        val state = SimulatedTestData.forecastUiState(context).copy(
            selectedModel = ForecastModel.ICON_SEAMLESS,
            resolvedModel = ForecastModel.ICON_SEAMLESS,
        )
        composeRule.checkLayouts(
            cases = HEADER_CASES,
            variants = listOf(SHORT_NAME, COORDINATE_NAME, MEDIUM_NAME, MEDIUM_LONG_NAME, LONG_NAME),
            content = { name ->
                Box(Modifier.testTag(HEADER_TAG).consumeWindowInsets(WindowInsets.statusBars)) {
                    ForecastTopBar(
                        strings = forecastScreenStrings(),
                        placeName = name,
                        isFavorite = false,
                        selectedMode = ForecastMode.THERMIC,
                        onModeSelected = {},
                        onFavoriteClick = {},
                        selectedModel = state.selectedModel,
                        resolvedModel = state.resolvedModel,
                        age = state.age,
                        isOutdated = false,
                        onModelClick = {},
                        isHelpEnabled = true,
                        onHelpClick = {},
                        isRefreshEnabled = true,
                        isRefreshing = false,
                        onRefresh = {},
                        onOpenMap = {},
                    )
                }
            },
        ) { name ->
            val buttons = listOf(R.string.cd_favorites, R.string.action_refresh, R.string.cd_open_map)
                .map { node(hasContentDescription(string(it))) } +
                nodes(hasTestTag(ForecastTestTags.HELP_BUTTON)) +
                node(hasTestTag(ForecastTestTags.MODEL_SELECTOR_BUTTON))
            val modeTabs = listOf(
                ForecastTestTags.STUVE_MODE_TAB,
                ForecastTestTags.WIND_MODE_TAB,
                ForecastTestTags.THERMIC_MODE_TAB,
                ForecastTestTags.CLOUD_MODE_TAB,
            ).map { node(hasTestTag(it)) }
            checkControls(buttons + modeTabs)
            val isOneRow = abs(modeTabs.first().boundsDp().center.y - buttons.first().boundsDp().center.y) < 1
            // Help leaves for the model list only from a single row; in two rows the name gives way instead.
            if (!isOneRow) {
                require(nodes(hasTestTag(ForecastTestTags.HELP_BUTTON)).isNotEmpty()) { "help left the place row" }
            }

            val nameOnOwnLine = node(hasText(name), useUnmergedTree = true).boundsDp().bottom <=
                modeTabs.first().boundsDp().top - PLACE_ROW_HEIGHT_DP + 1
            val header = node(hasTestTag(HEADER_TAG)).boundsDp()
            // In the place row the name is always whole: it stays there only where it fits.
            val fullSize = if (nameOnOwnLine) OWN_LINE_NAME_FONT_SIZE else ROW_NAME_FONT_SIZE
            checkName(name, container = header, fullSize = fullSize, mayBeCut = nameOnOwnLine)
            checkCaption()

            val maxHeight = headerMaxHeight(case.fontScale, isOneRow = isOneRow, isNameOnOwnLine = nameOnOwnLine)
            require(header.height <= maxHeight + 1) { "header is ${header.height} dp high, more than $maxHeight dp" }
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
                nodes(hasTestTag(ForecastTestTags.HELP_BUTTON)) +
                    listOf(
                        ForecastTestTags.MODEL_SELECTOR_BUTTON,
                        "${ForecastTestTags.DAY_CHIP_PREFIX}0",
                    ).map { node(hasTestTag(it)) },
            )
            checkNothingOnThePlot()
        }
    }

    /** Help, the model button and its caption stay off the chart in every arrangement and view. */
    @Test
    fun forecastControls_stayOffThePlot() {
        val base = SimulatedTestData.forecastUiState(context).copy(selectedModel = ForecastModel.ICON_D2)
        val states = ForecastMode.entries.flatMap { mode ->
            listOf(
                base.copy(selectedForecastMode = mode),
                base.copy(selectedForecastMode = mode, isStale = true, age = ForecastAge(3, ForecastAgeUnit.DAYS)),
            )
        }
        val short = WindowLayout(hasNavigationRail = true, isShort = true, arrangement = null)
        // Alone, and beside the map, where the bar also holds the close button.
        val variants = listOf(false, true).flatMap { besideMap -> states.map { ControlsCase(besideMap, it) } }
        composeRule.checkLayouts(
            cases = LANDSCAPE_CASES,
            variants = variants,
            content = { (state, besideMap) ->
                ForecastScreen(
                    uiState = state,
                    onDateSelected = {},
                    onOpenMap = {},
                    layout = short,
                    onClose = if (besideMap) ({}) else null,
                )
            },
        ) {
            // Help goes into the model list where the views leave no room for it.
            checkControls(
                nodes(hasTestTag(ForecastTestTags.HELP_BUTTON)) +
                    node(hasTestTag(ForecastTestTags.MODEL_SELECTOR_BUTTON)),
                scrolling = true,
            )
            checkNothingOnThePlot()
            checkCaption()
        }
    }

    /** The one row of controls beside the map of a phone on its side keeps its touch targets apart. */
    @Test
    fun compactBar_keepsTouchTargetsApart() {
        val state = SimulatedTestData.forecastUiState(context).copy(selectedModel = ForecastModel.BEST_MATCH)
        val short = WindowLayout(hasNavigationRail = true, isShort = true, arrangement = null)
        composeRule.checkLayouts(
            cases = LANGUAGES.flatMap { language -> LANDSCAPE_CASES.map { it.copy(language = language) } },
            variants = listOf(Unit),
            content = {
                // Beside the map, as the app shows it: the forecast is the page and has no close button.
                ForecastScreen(
                    uiState = state,
                    onDateSelected = {},
                    onOpenMap = {},
                    layout = short,
                    onClose = null,
                    isBesideMap = true,
                )
            },
        ) {
            val row = node(hasTestTag(ForecastTestTags.DAY_BUTTON)).boundsDp()
            // The source under the model button is a link in running text, which needs no 48 dp (WCAG 2.5.8).
            val bar = nodes(hasClickAction() and !hasTestTag(ForecastTestTags.FORECAST_CAPTION_LINK))
                .filter { it.boundsDp().center.y in row.top..row.bottom }
            require(bar.size >= COMPACT_BAR_MIN_CONTROLS) { "${bar.size} controls in the bar" }
            checkControls(bar)
            // The name shrinks before it is cut.
            val name = node(hasText(checkNotNull(state.selectedPlace).name), useUnmergedTree = true).textLayout()
            val isCut = name.isLineEllipsized(0) || name.getLineRight(0) > name.size.width + 1
            require(!isCut || name.layoutInput.style.fontSize == MIN_NAME_FONT_SIZE) {
                "name is cut at ${name.layoutInput.style.fontSize}"
            }
        }
    }

    /**
     * On a phone on its side without the map, the column beside the chart keeps the chosen day in sight,
     * also the last one, and at the normal font holds all six days where three fit in a row.
     */
    @Test
    fun sideColumn_keepsTheChosenDayInSight() {
        val base = SimulatedTestData.forecastUiState(context)
        val variants = SIDE_COLUMN_LANGUAGES.flatMap { language ->
            val configuration = Configuration(context.resources.configuration)
            configuration.setLocales(LocaleList.forLanguageTags(language))
            val texts = AndroidForecastTexts(AndroidStringResources(context.createConfigurationContext(configuration)))
            val chips = SIDE_COLUMN_DATES.mapIndexed { index, date -> buildForecastDayChip(date, index == 0, texts) }
            listOf(0, chips.lastIndex).map { day ->
                Named("$language, day $day", base.copy(dayChips = chips, selectedDayIndex = day))
            }
        }
        val short = WindowLayout(hasNavigationRail = true, isShort = true, arrangement = null)
        composeRule.checkLayouts(
            cases = SIDE_COLUMN_CASES,
            variants = variants,
            // The cases are the height below the status bar, so the bar of the test device takes none of it.
            content = {
                Box(Modifier.consumeWindowInsets(WindowInsets.statusBars)) {
                    ForecastScreen(uiState = it.value, onDateSelected = {}, onOpenMap = {}, layout = short)
                }
            },
        ) { variant ->
            val chips = variant.value.dayChips.indices
                .map { node(hasTestTag("${ForecastTestTags.DAY_CHIP_PREFIX}$it")) }
            checkControls(listOf(chips[variant.value.selectedDayIndex]))
            val rows = chips.map { it.boundsDp().top.roundToInt() }.distinct().size
            Log.i(SIDE_COLUMN_LOG_TAG, "$case, $variant: $rows rows of days")
            // Three days to a row, so at the normal font all six are in sight without a scroll.
            if (case.fontScale == 1f) {
                require(rows == 2) { "the days take $rows rows" }
                checkControls(chips)
            }
        }
    }

    /** A day chosen after the column was shown, out of sight below, is scrolled into sight. */
    @Test
    fun sideColumn_bringsANewlyChosenDayIntoSight() {
        val base = SimulatedTestData.forecastUiState(context)
        val texts = AndroidForecastTexts(AndroidStringResources(context))
        val chips = SIDE_COLUMN_DATES.mapIndexed { index, date -> buildForecastDayChip(date, index == 0, texts) }
        var state by mutableStateOf(base.copy(dayChips = chips, selectedDayIndex = 0))
        val short = WindowLayout(hasNavigationRail = true, isShort = true, arrangement = null)
        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(651.dp, 312.dp)) then
                    DeviceConfigurationOverride.FontScale(1.3f),
            ) {
                CloudbasePredictorTheme {
                    Box(Modifier.fillMaxSize().testTag(SIDE_SCREEN_TAG).consumeWindowInsets(WindowInsets.statusBars)) {
                        ForecastScreen(uiState = state, onDateSelected = {}, onOpenMap = {}, layout = short)
                    }
                }
            }
        }
        val last = "${ForecastTestTags.DAY_CHIP_PREFIX}${chips.lastIndex}"
        fun lastDayBottom(): Float {
            val node = composeRule.onNodeWithTag(last).fetchSemanticsNode()
            val screen = composeRule.onNodeWithTag(SIDE_SCREEN_TAG).fetchSemanticsNode()
            // Not boundsInRoot: that is cut to the visible part of the column.
            val bottom = node.positionInRoot.y + node.size.height - screen.positionInRoot.y
            return bottom / node.layoutInfo.density.density
        }
        // At this font the days take three rows, and the last one starts below the column.
        check(lastDayBottom() > 312f) { "the last day is in sight before it is chosen: ${lastDayBottom()} dp" }

        composeRule.runOnIdle { state = state.copy(selectedDayIndex = chips.lastIndex) }
        composeRule.waitForIdle()

        check(lastDayBottom() <= 312f + 1) { "the chosen last day ends at ${lastDayBottom()} dp, below the column" }
    }

    @Test
    fun forecastCaption_keepsTheSourceAndTheAgeWholeAndTheModelButtonInPlace() {
        val ages = listOf(
            null,
            ForecastAge(59, ForecastAgeUnit.MINUTES),
            ForecastAge(47, ForecastAgeUnit.HOURS),
            ForecastAge(3, ForecastAgeUnit.DAYS),
        )
        val base = SimulatedTestData.forecastUiState(context).copy(selectedModel = ForecastModel.ICON_D2)
        val states = (ages.map { base.copy(age = it) } + ages.map { base.copy(age = it, isStale = true) })
            .map { Named("age ${it.age?.value} ${it.age?.unit}${if (it.isStale) " outdated" else ""}", it) }
        val buttons = mutableMapOf<Pair<LayoutCase, Boolean>, Rect>()
        composeRule.checkLayouts(
            cases = layoutCases(*LANGUAGES),
            variants = states,
            content = { (_, state) -> ForecastScreen(uiState = state, onDateSelected = {}, onOpenMap = {}) },
        ) { (_, state) ->
            // Whatever the age, the button keeps its top and end; the line of an outdated age may widen it
            // towards the views and centre it a little higher, so each kind is compared with its own.
            val button = node(hasTestTag(ForecastTestTags.MODEL_SELECTOR_BUTTON)).boundsDp()
            val expected = buttons.getOrPut(case to (state.isOutdated && state.age != null)) { button }
            require(abs(button.top - expected.top) <= 1 && abs(button.right - expected.right) <= 1) {
                "model button moved from $expected to $button"
            }
            checkCaption()

            val caption = node(hasTestTag(ForecastTestTags.FORECAST_CAPTION), useUnmergedTree = true)
            val shown = caption.config.getOrNull(SemanticsProperties.Text)?.joinToString().orEmpty()
            val spoken = caption.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: shown
            require(spoken.contains(string(R.string.model_selector_attribution))) { "screen reader text is $spoken" }
            require(spoken.contains(string(R.string.cd_forecast_outdated)) == state.isOutdated) {
                "screen reader text is $spoken"
            }
            val age = state.age
            require(age == null || state.isOutdated == shown.contains(age.value.toString())) {
                "the age is ${if (state.isOutdated) "missing" else "shown"}: $shown"
            }
        }
    }

    @Test
    fun cloudForecast_startsAtTheTopOfTheChart() {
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
            val chartTop = node(hasTestTag(ForecastTestTags.FORECAST_CHART_AREA)).boundsDp().top
            val firstRowTop = node(hasTestTag(ForecastTestTags.CLOUD_SUNSHINE_ROW)).boundsDp().top
            require(abs(firstRowTop - chartTop) <= 1) { "chart starts at $chartTop, first row at $firstRowTop" }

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
                MapUiState(),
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
                        places = MAP_WITH_SEARCH,
                    )
                }
            },
        ) { uiState ->
            val hasCard = uiState.selectedPlace != null || uiState.selectedLaunchSite != null
            checkMapChrome(topTags = MAP_TOP_WITH_SETTINGS, hasCard)
            if (!hasCard) return@checkLayouts

            val cardControls = listOf(
                MapTestTags.SELECTION_CARD_CLOSE_BUTTON,
                MapTestTags.SELECTION_CARD_OPEN_BUTTON,
            ).map { node(hasTestTag(it)) }
            checkControls(cardControls)
            // The buttons sit at the edges of the card, not always at the same distance from them.
            checkReadableWidth(cardControls, isCentred = false)
        }
    }

    /**
     * On a 360 dp phone at the normal font size the search bar ends before the gap to the settings button, and
     * under them every chip shows whole, in every language, and ends before the edge; a row that ran on would
     * hide its last chip under its fade.
     */
    @Test
    fun mapChips_fitUnderTheSearchOnAPhone() {
        composeRule.checkLayouts(
            cases = RAIL_LANGUAGES.map { LayoutCase(DpSize(360.dp, 800.dp), 1f, it) },
            variants = listOf(MapUiState()),
            content = { uiState ->
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    MapScreen(
                        uiState = uiState,
                        onMapTapped = { _, _ -> },
                        onFavoriteTapped = {},
                        onLaunchSiteTapped = {},
                        onOpenForecast = {},
                        onSaveCameraPosition = { _, _, _ -> },
                        places = MAP_WITH_SEARCH,
                    )
                }
            },
        ) {
            val settings = node(hasTestTag(MapTestTags.SETTINGS_BUTTON)).boundsDp()
            val bar = node(hasTestTag(MapSearchTestTags.BAR)).boundsDp()
            require(bar.right <= settings.left - MAP_BUTTON_GAP_DP + PIXEL_SLACK_DP) {
                "the search bar ends at ${bar.right} dp, under the settings button at ${settings.left} dp"
            }
            val chips = listOf(MapTestTags.FAVORITES_CHIP, MapTestTags.RECENT_CHIP, MapTestTags.LAUNCH_SITES_CHIP)
                .map { tag -> tag to node(hasTestTag(tag)).boundsDp() }
            val (lastTag, last) = chips.last()
            require(chips.all { (_, chip) -> chip.top >= bar.bottom + MAP_BUTTON_GAP_DP - PIXEL_SLACK_DP }) {
                "a chip climbs over the search bar, which ends at ${bar.bottom} dp"
            }
            require(last.right <= settings.right + PIXEL_SLACK_DP) {
                "$lastTag ends at ${last.right} dp, past the edge of the buttons at ${settings.right} dp"
            }
            chips.zipWithNext().forEach { (left, right) ->
                require(left.second.right <= right.second.left) { "${left.first} overlaps ${right.first}" }
            }
        }
    }

    /**
     * A phone on its side with the forecast beside the map leaves the map a short, narrow pane; the
     * narrowest is that of a 640 x 360 dp phone, with gesture or three-button navigation at the bottom.
     * With the tall card of a launch site at font scale 2, the credits still keep one whole line.
     */
    @Test
    fun mapPaneBesideForecast_keepsControlsApart() {
        val site = PreviewData.paraglidingLaunchSite
        composeRule.checkLayouts(
            cases = LANGUAGES.flatMap { language ->
                listOf(1f, 1.3f, 2f).flatMap { font ->
                    listOf(
                        LayoutCase(MAP_PANE_BESIDE_FORECAST, font, language, SystemBars.SIDE_BUTTONS),
                        LayoutCase(NARROWEST_MAP_PANE, font, language, SystemBars.GESTURE),
                        LayoutCase(NARROWEST_MAP_PANE, font, language, SystemBars.THREE_BUTTON),
                    )
                }
            },
            variants = listOf(MapUiState(), MapUiState(selectedLaunchSite = site)),
            content = { uiState ->
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    MapScreen(
                        uiState = uiState,
                        onMapTapped = { _, _ -> },
                        onFavoriteTapped = {},
                        onLaunchSiteTapped = {},
                        onOpenForecast = {},
                        onSaveCameraPosition = { _, _, _ -> },
                        places = MAP_WITH_SEARCH,
                        hasNavigationRail = true,
                        pane = MapPane(
                            place = PlaceLocation(site.latitude, site.longitude, site.name),
                            isForecastOpen = true,
                            isBelowForecast = false,
                            onClose = {},
                            loader = rememberRestingMapLoader(),
                        ),
                    )
                }
            },
        ) { uiState ->
            val hasCard = uiState.selectedLaunchSite != null
            checkMapChrome(topTags = MAP_TOP_WITH_CLOSE, hasCard)
            if (hasCard) {
                checkControls(listOf(node(hasTestTag(MapTestTags.SELECTION_CARD_CLOSE_BUTTON))))
                // At twice the font a long label of Close, as in German, wraps in the narrow card and leaves the
                // name less than a line.
                if (case.fontScale <= 1.3f) checkCardNameShows(site.name)
            }
        }
    }

    /**
     * The map under the forecast of a tablet or foldable held upright, dragged to its least height of
     * 200 dp: a tap on the close button of the map always reaches it. The card of a launch site keeps its own
     * Close button whole and the first line of its name, also where that means drawing over the search and the
     * chips. The status bar stands above the forecast, which takes the top inset of the window.
     */
    @Test
    fun mapPaneBelowForecast_keepsItsCloseButtonAndTheCardUsable() {
        val site = PreviewData.paraglidingLaunchSite
        var closed = 0
        composeRule.checkLayouts(
            cases = LANGUAGES.flatMap { language ->
                MAP_PANES_BELOW_FORECAST.flatMap { size ->
                    listOf(1f, 1.3f).flatMap { font ->
                        listOf(SystemBars.GESTURE, SystemBars.THREE_BUTTON).map { bars ->
                            LayoutCase(size, font, language, bars.belowOtherPane())
                        }
                    }
                }
            },
            variants = listOf(MapUiState(), MapUiState(selectedLaunchSite = site)),
            content = { uiState ->
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    MapScreen(
                        uiState = uiState,
                        onMapTapped = { _, _ -> },
                        onFavoriteTapped = {},
                        onLaunchSiteTapped = {},
                        onOpenForecast = {},
                        onSaveCameraPosition = { _, _, _ -> },
                        places = MAP_WITH_SEARCH,
                        hasNavigationRail = true,
                        pane = MapPane(
                            place = PlaceLocation(site.latitude, site.longitude, site.name),
                            isForecastOpen = true,
                            isBelowForecast = true,
                            onClose = { closed++ },
                            loader = rememberRestingMapLoader(),
                        ),
                    )
                }
            },
        ) { uiState ->
            val selected = uiState.selectedLaunchSite
            checkMapChrome(topTags = MAP_TOP_WITH_CHIPS_AND_CLOSE, hasCard = selected != null)
            if (selected != null) {
                checkControls(listOf(node(hasTestTag(MapTestTags.SELECTION_CARD_CLOSE_BUTTON))))
                checkShowsWhole(MapTestTags.SELECTION_CARD_CLOSE_BUTTON)
                checkCardNameShows(selected.name)
            }
            closed = 0
            composeRule.onNodeWithTag(MapTestTags.CLOSE_BUTTON).performClick()
            composeRule.waitForIdle()
            require(closed == 1) { "a tap on the close button of the map closed it $closed times" }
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
            content = { AboutScreen(onBack = {}, openMeteoUsage = OpenMeteoUsagePreviewData.usage) },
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

    /** The rail keeps its width in every language and at every font size, and each label stays whole. */
    @Test
    fun navigationRail_keepsItsWidthAndWholeLabels() {
        composeRule.checkLayouts(
            cases = RAIL_LANGUAGES.flatMap { language ->
                listOf(DpSize(800.dp, 360.dp), DpSize(800.dp, 1280.dp)).flatMap { size ->
                    listOf(1f, 1.3f, 2f).map { LayoutCase(size, it, language) }
                }
            },
            variants = listOf(Unit),
            content = {
                val labels = RAIL_LABELS.mapValues { (_, id) -> stringResource(id) }
                MainNavigationRail(
                    label = { labels.getValue(it) },
                    selected = setOf(MainNavigationItem.FORECAST),
                    onClick = {},
                    modifier = Modifier.testTag(RAIL_TAG),
                )
            },
        ) {
            val rail = node(hasTestTag(RAIL_TAG)).boundsDp()
            require(abs(rail.width - NAVIGATION_RAIL_WIDTH_DP) <= 1) { "the rail is ${rail.width} dp wide" }
            RAIL_LABELS.forEach { (item, id) ->
                val label = node(hasText(string(id)), useUnmergedTree = true)
                val layout = label.textLayout()
                require(layout.isWholeLine()) {
                    "${item.name} is cut at ${layout.layoutInput.style.fontSize}"
                }
                require(label.boundsDp().right <= rail.right + 1) { "${item.name} leaves the rail" }
            }
            checkControls(MainNavigationItem.entries.map { node(hasTestTag(it.testTag)) }, scrolling = true)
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
        // The band stands in what the navigation bar at the side leaves free.
        val width = case.size.width.value - case.systemBars.navigationEnd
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
        /** The map as the app shows it: with the bar of the search, which answers nothing here. */
        val MAP_WITH_SEARCH = MapPlacesState(
            placeSearch = object : PlaceSearch {
                override fun results(queries: Flow<String>, origin: () -> SearchOrigin?) = emptyFlow<PlaceSearchState>()
            },
        )

        /** The search bar, under it the first chip, and the button at the right end of the bar. */
        val MAP_TOP_WITH_SETTINGS = MapTestTags.run { listOf(MapSearchTestTags.BAR, FAVORITES_CHIP, SETTINGS_BUTTON) }
        val MAP_TOP_WITH_CLOSE = MapTestTags.run { listOf(MapSearchTestTags.BAR, FAVORITES_CHIP, CLOSE_BUTTON) }

        val MAP_TOP_WITH_CHIPS_AND_CLOSE = MapTestTags.run {
            listOf(MapSearchTestTags.BAR, FAVORITES_CHIP, RECENT_CHIP, LAUNCH_SITES_CHIP, CLOSE_BUTTON)
        }

        val LANGUAGES = arrayOf("en", "de", "ru")

        // Every language of the app; German and Georgian have the longest names.
        val RAIL_LANGUAGES = listOf("en", "de", "ru", "fr", "es", "pt", "ka", "th", "zh-CN")
        val RAIL_LABELS = mapOf(
            MainNavigationItem.FAVORITES to R.string.cd_favorites,
            MainNavigationItem.MAP to R.string.settings_map,
            MainNavigationItem.FORECAST to R.string.title_forecast,
            MainNavigationItem.SETTINGS to R.string.cd_settings,
        )
        const val RAIL_TAG = "rail"

        // Phones at every font scale; the forecast panes of the large windows that have the header (the
        // foldable beside the map, the lowest window that is not short, the foldable upright and the tablet
        // on its side) and a desktop window, also with the long German and Russian texts.
        val HEADER_CASES = listOf(320, 360, 412).flatMap { width ->
            listOf(1f, 1.3f, 2f).map { LayoutCase(DpSize(width.dp, 800.dp), it) }
        } + (
            listOf(largeWindow(841, 701), largeWindow(1001, 479), largeWindow(701, 841), largeWindow(1280, 800))
                .map { it.forecastPane(besideMap = true).width.value } + 1000f
            ).flatMap { width ->
            (listOf(1f, 1.3f, 2f).map { LayoutCase(DpSize(width.dp, 800.dp), it) }) +
                listOf("de", "ru").map { LayoutCase(DpSize(width.dp, 800.dp), 1.3f, it) }
        }

        // A phone on its side, alone (731 x 411 dp less the rail) and beside the map (the forecast pane of a
        // 914 x 411 dp phone), also with the long German and Russian texts.
        val LANDSCAPE_CASES = listOf(largeWindow(731, 411).forecastPane(besideMap = false), DpSize(412.dp, 411.dp))
            .flatMap { size ->
                listOf(1f to "en", 1.3f to "en", 1.3f to "de", 1.3f to "ru").map { (font, language) ->
                    LayoutCase(size, font, language)
                }
            }

        // The column beside the chart of a phone on its side, 360 and 412 dp high: the window less the
        // status and navigation bars (24 dp each), beside the rail.
        val SIDE_COLUMN_CASES = listOf(312.dp, 364.dp).flatMap { height ->
            listOf(1f, 1.3f).map { LayoutCase(DpSize(651.dp, height), it) }
        }
        val SIDE_COLUMN_LANGUAGES = listOf("en", "de", "ru")
        val SIDE_COLUMN_DATES = (25..30).map { "2026-12-$it" }
        const val SIDE_COLUMN_LOG_TAG = "SideColumnDays"
        const val SIDE_SCREEN_TAG = "side_screen"

        // Every form factor, landscape included, at normal and slightly enlarged fonts.
        val CLOUD_CASES = layoutCases().filter { it.fontScale <= 1.3f }.flatMap { case ->
            listOf(case, case.copy(size = DpSize(case.size.height, case.size.width)))
        }

        const val HEADER_TAG = "header"

        // Star, place and day, model, refresh.
        const val COMPACT_BAR_MIN_CONTROLS = 4

        /** The map beside the forecast on a phone on its side: 800 x 360 dp less the rail and the forecast. */
        val MAP_PANE_BESIDE_FORECAST = DpSize(264.dp, 320.dp)

        /** The map beside the forecast of a 640 x 360 dp phone on its side: the room less the forecast's 60 %. */
        val NARROWEST_MAP_PANE = DpSize(214.dp, 360.dp)

        /**
         * The map under the forecast of a foldable and of a tablet held upright, with the border dragged to the map's
         * least height, and a little higher, where the card keeps its least room and its buttons stay under the name.
         */
        val MAP_PANES_BELOW_FORECAST = listOf(
            DpSize(520.dp, 200.dp),
            DpSize(600.dp, 200.dp),
            DpSize(600.dp, 240.dp),
        )

        const val SHORT_NAME = "Partinges"
        const val COORDINATE_NAME = "-47.6523, -111.5210"
        const val LONG_NAME = "Донаудинген-Айзенбах Südstartplatz am Schwarzwaldhochstraßenrand"

        // About as wide as the room beside star, help, refresh and map on 320 and 360 dp phones.
        const val MEDIUM_NAME = "Brauneck, Bavaria"
        const val MEDIUM_LONG_NAME = "Brauneck, Bavaria, Germany"

        // Back, four menus, three switches (launch sites, favorites, foehn), About.
        const val SETTINGS_CONTROL_COUNT = 9

        // Back, four app links, eleven source links, the town search with its geocoder, GeoNames and their license,
        // the license of the forecast data and the library licenses.
        const val ABOUT_CONTROL_COUNT = 29
    }
}

private class ControlsCase(val besideMap: Boolean, val state: ForecastReadyUiState) {
    operator fun component1() = state
    operator fun component2() = besideMap
    override fun toString() = listOfNotNull(
        state.selectedForecastMode.name,
        "outdated".takeIf { state.isStale },
        "beside the map".takeIf { besideMap },
    ).joinToString(" ")
}

/** A variant whose [label] stands for it in the problems, instead of the whole state. */
private data class Named<T>(val label: String, val value: T) {
    override fun toString() = label
}
