package com.cloudbasepredictor.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.TextUnit
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.datasource.SimulatedForecastDataSource
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.AppShell
import com.cloudbasepredictor.testutil.COMPACT_NAME_FONT_SIZE
import com.cloudbasepredictor.testutil.LargeWindows
import com.cloudbasepredictor.testutil.LayoutCheck
import com.cloudbasepredictor.testutil.OWN_LINE_NAME_FONT_SIZE
import com.cloudbasepredictor.testutil.PLACE_ROW_HEIGHT_DP
import com.cloudbasepredictor.testutil.ROW_NAME_FONT_SIZE
import com.cloudbasepredictor.testutil.SHELL_FORECAST_PANE
import com.cloudbasepredictor.testutil.SHELL_MAP_PANE
import com.cloudbasepredictor.testutil.ShellCase
import com.cloudbasepredictor.testutil.ShownPanes
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.SystemInsets
import com.cloudbasepredictor.testutil.checkCaption
import com.cloudbasepredictor.testutil.checkName
import com.cloudbasepredictor.testutil.checkNothingOnThePlot
import com.cloudbasepredictor.testutil.headerMaxHeight
import com.cloudbasepredictor.testutil.largeWindow
import com.cloudbasepredictor.testutil.textLayout
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.panes.MainNavigationItem
import com.cloudbasepredictor.ui.panes.NAVIGATION_RAIL_WIDTH_DP
import com.cloudbasepredictor.ui.panes.PANE_BORDER_DP
import com.cloudbasepredictor.ui.panes.PaneArrangement
import com.cloudbasepredictor.ui.panes.PaneTestTags
import com.cloudbasepredictor.ui.screens.forecast.ForecastControls
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import kotlin.math.abs
import org.junit.Rule
import org.junit.Test

/**
 * The real app shell, with the rail, the panes and the real forecast and map screens, in the windows of
 * phones on their side, foldables, tablets and split screens. Fixed numbers are compared only for what text
 * does not size (panes, border, chart area); controls sized by their text get relations: inside their pane,
 * apart, whole.
 */
class LargeScreenLayoutTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fixtures = mutableMapOf<ForecastMode, ForecastReadyUiState>()

    @Test
    fun landscapeWindows_showTheirLayout() =
        shell(isLandscape = true).check(cases(isLandscape = true)) { checkShell(it) }

    @Test
    fun portraitWindows_showTheirLayout() =
        shell(isLandscape = false).check(cases(isLandscape = false)) { checkShell(it) }

    @Test
    fun landscapeWindows_keepClearOfTheSystemBars() =
        shell(isLandscape = true).check(INSETS_CASES.filter { it.window.isLandscape }) { checkShell(it) }

    @Test
    fun portraitWindows_keepClearOfTheSystemBars() =
        shell(isLandscape = false).check(INSETS_CASES.filterNot { it.window.isLandscape }) { checkShell(it) }

    private fun shell(isLandscape: Boolean) = AppShell(composeRule, isLandscape) { mode ->
        fixtures.getOrPut(mode) { SimulatedTestData.forecastUiState(context, mode = mode) }
    }

    /**
     * Every window in the pane states it has, at the corners of the text: English at the normal font, German
     * and Russian enlarged; the cloud view, which fills the height in its own way, in English.
     */
    private fun cases(isLandscape: Boolean): List<ShellCase> = LargeWindows.filter { it.isLandscape == isLandscape }
        .flatMap { window ->
            val states = if (window.arrangement == null) {
                listOf(ShownPanes.FORECAST, ShownPanes.MAP)
            } else {
                ShownPanes.entries
            }
            TEXT_CORNERS.flatMap { (language, fontScale) ->
                states.map { ShellCase(window, it, language = language, fontScale = fontScale) }
            } + states.filter { it.forecast }.map { ShellCase(window, it, mode = ForecastMode.CLOUD) }
        }

    private fun LayoutCheck.checkShell(case: ShellCase) {
        val insets = case.insets
        val safe = Rect(insets.left, insets.top, screen.right - insets.right, screen.bottom - insets.bottom)
        val forecast = tagged(SHELL_FORECAST_PANE).singleOrNull()?.boundsDp()
        val map = tagged(SHELL_MAP_PANE).singleOrNull()?.boundsDp()
        val border = tagged(PaneTestTags.BORDER).singleOrNull()?.boundsDp()

        // The structure the window asks for.
        require((forecast != null) == case.panes.forecast) { "forecast pane shown: ${forecast != null}" }
        require((map != null) == case.panes.map) { "map pane shown: ${map != null}" }
        require((border != null) == (case.panes == ShownPanes.BOTH)) { "border shown: ${border != null}" }
        val rail = MainNavigationItem.entries.mapNotNull { item ->
            tagged(item.testTag).singleOrNull()?.boundsDp()
                .also { require(it != null) { "no ${item.name} in the rail" } }
        }
        if (rail.size < MainNavigationItem.entries.size) return

        checkRail(case, rail, safe)
        listOfNotNull(forecast, map).forEach { pane ->
            // The rail keeps its width in every language, so the panes get the room the layout gave them.
            val start = if (case.arrangement?.isSideBySide == false || pane == forecast || forecast == null) {
                safe.left + NAVIGATION_RAIL_WIDTH_DP
            } else {
                pane.left
            }
            require(abs(pane.left - start) <= 1) { "a pane at $pane does not start at $start dp, beside the rail" }
            require(pane.right <= safe.right + 1) { "a pane at $pane ends under the system bar" }
        }
        checkPageAndClose(case)
        if (forecast != null && map != null && border != null) checkPanes(case, forecast, border, map)
        map?.let { checkMap(it.intersect(safe)) }
        forecast?.let { checkForecast(case, it, safe) }
    }

    private fun LayoutCheck.checkRail(case: ShellCase, rail: List<Rect>, safe: Rect) {
        rail.forEach { item ->
            require(item.left >= safe.left - 1 && item.right <= safe.left + NAVIGATION_RAIL_WIDTH_DP + 1) {
                "rail item at $item is not in the rail beside the cutout"
            }
            require(item.height >= 48 - 1) { "rail item at $item is lower than a touch target" }
        }
        MainNavigationItem.entries.forEach { item ->
            val label = nodes(hasAnyAncestor(hasTestTag(item.testTag)) and hasTextLayout, useUnmergedTree = true)
            require(label.size == 1) { "${item.name} has ${label.size} labels" }
            label.forEach {
                val layout = it.textLayout()
                val isWhole = !layout.isLineEllipsized(0) && layout.getLineRight(0) <= layout.size.width + 1
                require(layout.lineCount == 1 && isWhole) {
                    "the ${item.name} label is cut at ${layout.layoutInput.style.fontSize}"
                }
            }
        }
        // The rail scrolls, but at the normal font all four are in sight from a phone on its side.
        if (case.fontScale == 1f) {
            require(rail.all { it.top >= safe.top - 1 && it.bottom <= safe.bottom + 1 }) {
                "rail items out of sight: $rail"
            }
        }
    }

    /** The rail highlights the one page, the forecast; only the map beside it closes. */
    private fun LayoutCheck.checkPageAndClose(case: ShellCase) {
        val selected = MainNavigationItem.entries.filter { item ->
            tagged(item.testTag).single().config.getOrNull(SemanticsProperties.Selected) == true
        }
        val page = if (case.panes.forecast) MainNavigationItem.FORECAST else MainNavigationItem.MAP
        require(selected == listOf(page)) { "the rail highlights $selected, not $page" }
        val closes = tagged(ForecastTestTags.CLOSE_BUTTON).size + tagged(MapTestTags.CLOSE_BUTTON).size
        val expected = if (case.panes == ShownPanes.BOTH) 1 else 0
        require(closes == expected) { "$closes close buttons, not $expected" }
        if (case.panes == ShownPanes.BOTH) {
            require(tagged(MapTestTags.CLOSE_BUTTON).size == 1) { "the map does not close" }
        }
    }

    private fun LayoutCheck.checkPanes(case: ShellCase, forecast: Rect, border: Rect, map: Rect) {
        val arrangement = checkNotNull(case.arrangement)
        val isSideBySide = arrangement.isSideBySide
        // The touch area of the border reaches over the forecast, so only its middle is in order.
        val isInOrder = if (isSideBySide) {
            forecast.right <= map.left + 1 && border.center.x in forecast.right - 1..map.left + 1
        } else {
            forecast.bottom <= map.top + 1 && border.center.y in forecast.bottom - 1..map.top + 1
        }
        require(isInOrder) { "panes out of order: forecast $forecast, border $border, map $map" }
        require(arrangement == case.arrangement && isSideBySide == (abs(forecast.top - map.top) <= 1)) {
            "the panes are not ${arrangement.name.lowercase()}: forecast $forecast, map $map"
        }
        val forecastSize = if (isSideBySide) forecast.width else forecast.height
        val mapSize = if (isSideBySide) map.width else map.height
        val room = (if (isSideBySide) map.right - forecast.left else map.bottom - forecast.top) - PANE_BORDER_DP
        val expected = arrangement.forecastSize(arrangement.defaultShare, room)
        require(abs(forecastSize - expected) <= 2) { "the forecast takes $forecastSize dp of $room, not $expected" }
        val (minForecast, minMap) = if (arrangement == PaneArrangement.BESIDE) 360f to 280f else 320f to 200f
        require(forecastSize >= minForecast - 1 && mapSize >= minMap - 1) {
            "panes too small: $forecastSize, $mapSize dp"
        }
        require((if (isSideBySide) border.width else border.height) >= 48 - 1) { "the border is only $border to touch" }
    }

    private fun LayoutCheck.checkMap(area: Rect) {
        val controls = MAP_CONTROLS.flatMap { tagged(it) }
        require(controls.any { it.config.contains(SemanticsActions.OnClick) }) {
            "no map controls"
        }
        checkControls(controls, area = area)
    }

    private fun LayoutCheck.checkForecast(case: ShellCase, pane: Rect, safe: Rect) {
        val controlsStyle = when {
            !case.isShort -> ForecastControls.AROUND_CHART
            case.panes.map -> ForecastControls.ONE_ROW
            else -> ForecastControls.BESIDE_CHART
        }
        val chart = tagged(ForecastTestTags.FORECAST_CHART_AREA).singleOrNull()?.boundsDp()
        require(chart != null) { "no chart" }
        if (chart == null) return
        checkDays(controlsStyle, chart)
        val area = pane.intersect(safe)
        if (controlsStyle == ForecastControls.BESIDE_CHART) {
            // The column is not sized by its text: narrower, its views and days crowd.
            require(abs(chart.left - area.left - SIDE_COLUMN_DP) <= 1) {
                "the controls beside the chart take ${chart.left - area.left} dp, not $SIDE_COLUMN_DP"
            }
        }


        checkControls(FORECAST_CONTROLS.flatMap { tagged(it) }, area = area)
        require(chart.top >= safe.top - 1) { "the chart at $chart starts under the status bar" }
        require(chart.left >= pane.left - 1 && chart.right <= pane.right + 1 && chart.bottom <= area.bottom + 1) {
            "the chart at $chart leaves its pane $area"
        }
        checkNothingOnThePlot()
        checkCaption(container = pane)
        checkChartRoom(case, controlsStyle, chart, room = area.height)
        if (case.mode == ForecastMode.CLOUD) checkCloudRows(case, chart)
        checkName(PLACE_NAME, container = pane, fullSize = nameSize(controlsStyle), mayBeCut = true)
    }

    /** The days below the chart, in the column beside it, or behind a button in the one row. */
    private fun LayoutCheck.checkDays(controlsStyle: ForecastControls, chart: Rect) {
        val dayButton = tagged(ForecastTestTags.DAY_BUTTON).singleOrNull()
        val firstDay = tagged(FIRST_DAY).singleOrNull()?.boundsDp()
        when (controlsStyle) {
            ForecastControls.ONE_ROW -> require(dayButton != null) { "no day button in the one row" }
            ForecastControls.BESIDE_CHART ->
                require(dayButton == null && firstDay != null && firstDay.right <= chart.left + 1) {
                    "the days are not beside the chart: $firstDay, chart $chart"
                }
            ForecastControls.AROUND_CHART ->
                require(dayButton == null && firstDay != null && firstDay.top >= chart.bottom - 1) {
                    "the days are not below the chart: $firstDay, chart $chart"
                }
        }
    }

    /** The chart gets the [room] that the controls leave. */
    private fun LayoutCheck.checkChartRoom(case: ShellCase, controlsStyle: ForecastControls, chart: Rect, room: Float) {
        val textGrowth = (case.fontScale - 1f) * TEXT_GROWTH_PER_FONT_SCALE_DP
        val budget = when (controlsStyle) {
            ForecastControls.AROUND_CHART ->
                headerMaxHeight(case.fontScale, isOneRow = false, isNameOnOwnLine = true) + DAY_ROW_DP + textGrowth
            ForecastControls.ONE_ROW -> ONE_ROW_BAR_DP + textGrowth
            ForecastControls.BESIDE_CHART -> BESIDE_CHART_MARGIN_DP
        }
        require(chart.height >= room - budget - 1) { "the chart gets ${chart.height} of $room dp, budget $budget dp" }
    }

    /** The full size of the place name where the controls put it. */
    private fun LayoutCheck.nameSize(controlsStyle: ForecastControls): TextUnit = when (controlsStyle) {
        ForecastControls.ONE_ROW -> COMPACT_NAME_FONT_SIZE
        ForecastControls.BESIDE_CHART -> OWN_LINE_NAME_FONT_SIZE
        ForecastControls.AROUND_CHART -> {
            val nameBottom = node(hasText(PLACE_NAME), useUnmergedTree = true).boundsDp().bottom
            val firstView = node(hasTestTag(ForecastTestTags.STUVE_MODE_TAB)).boundsDp()
            if (nameBottom <= firstView.top - PLACE_ROW_HEIGHT_DP + 1) OWN_LINE_NAME_FONT_SIZE else ROW_NAME_FONT_SIZE
        }
    }

    /**
     * In every pane of a window that is no phone, however narrow, the rows of the cloud view grow and fill the
     * chart without empty bands between them. A phone on its side keeps the rows at their size.
     */
    private fun LayoutCheck.checkCloudRows(case: ShellCase, chart: Rect) {
        val rows = CLOUD_ROWS.mapNotNull { tagged(it).singleOrNull()?.boundsDp() }.sortedBy { it.top }
        require(rows.size == CLOUD_ROWS.size) { "${rows.size} cloud rows" }
        if (rows.size < CLOUD_ROWS.size) return
        if (case.isShort) {
            val layers = tagged(ForecastTestTags.CLOUD_LAYERS_ROW).single().boundsDp()
            require(abs(layers.height - PHONE_CLOUD_LAYERS_DP) <= 1) {
                "a phone on its side grows its cloud layers to ${layers.height} dp"
            }
            return
        }
        val gaps = rows.zipWithNext { above, below -> below.top - above.bottom }
        require(gaps.all { it <= 2 }) { "empty bands of $gaps dp between the cloud rows" }
        require(abs(rows.last().bottom - chart.bottom) <= 1 && abs(rows.first().top - chart.top) <= 1) {
            "the cloud rows span ${rows.first().top}..${rows.last().bottom} dp, the chart ${chart.top}..${chart.bottom}"
        }
    }

    private companion object {
        const val PLACE_NAME = SimulatedForecastDataSource.PLACE_NAME
        val TEXT_CORNERS = listOf("en" to 1f, "de" to 1.3f, "ru" to 1.3f)

        val INSETS_CASES = listOf(
            ShellCase(largeWindow(731, 411), ShownPanes.BOTH, insets = SystemInsets.SIDEWAYS),
            // Less the cutout and the buttons it is a phone on its side.
            ShellCase(
                largeWindow(1001, 479),
                ShownPanes.BOTH,
                insets = SystemInsets.SIDEWAYS,
                isShort = true,
                arrangement = PaneArrangement.SHORT,
            ),
            ShellCase(largeWindow(841, 701), ShownPanes.BOTH, insets = SystemInsets.SIDEWAYS),
            ShellCase(largeWindow(1280, 800), ShownPanes.BOTH, insets = SystemInsets.SIDEWAYS),
        ) + listOf(largeWindow(701, 841), largeWindow(800, 1280)).flatMap { window ->
            listOf(SystemInsets.GESTURES, SystemInsets.BUTTONS).map { ShellCase(window, ShownPanes.BOTH, insets = it) }
        }

        val hasTextLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        const val FIRST_DAY = "${ForecastTestTags.DAY_CHIP_PREFIX}0"
        val FORECAST_CONTROLS = listOf(
            ForecastTestTags.HELP_BUTTON,
            ForecastTestTags.MODEL_SELECTOR_BUTTON,
            ForecastTestTags.CLOSE_BUTTON,
            ForecastTestTags.DAY_BUTTON,
            FIRST_DAY,
            ForecastTestTags.STUVE_MODE_TAB,
            ForecastTestTags.WIND_MODE_TAB,
            ForecastTestTags.THERMIC_MODE_TAB,
            ForecastTestTags.CLOUD_MODE_TAB,
        )
        val MAP_CONTROLS = listOf(
            MapTestTags.CLOSE_BUTTON,
            MapTestTags.LAYER_BUTTON,
            MapTestTags.CURRENT_LOCATION_BUTTON,
            MapTestTags.SETTINGS_BUTTON,
            MapTestTags.FAVORITES_BUTTON,
        )

        // What the controls may take of the height, a little more than measured on the emulator: below the
        // header the row of days (40 dp), the one row beside the map (52 dp), and nothing beside the column.
        const val DAY_ROW_DP = 44f
        const val ONE_ROW_BAR_DP = 56f
        const val BESIDE_CHART_MARGIN_DP = 4f
        const val TEXT_GROWTH_PER_FONT_SCALE_DP = 24f

        val CLOUD_ROWS = listOf(
            ForecastTestTags.CLOUD_SUNSHINE_ROW,
            ForecastTestTags.CLOUD_RADIATION_ROW,
            ForecastTestTags.CLOUD_RAIN_ROW,
            ForecastTestTags.CLOUD_LAYERS_ROW,
            ForecastTestTags.CLOUD_TIME_AXIS_ROW,
        )
        // CLOUD_LAYERS_HEIGHT of the cloud view and SIDE_CONTROLS_WIDTH of the controls beside the chart.
        const val PHONE_CLOUD_LAYERS_DP = 144f
        const val SIDE_COLUMN_DP = 216f
    }
}
