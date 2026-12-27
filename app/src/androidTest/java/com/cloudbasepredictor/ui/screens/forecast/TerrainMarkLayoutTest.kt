package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.LAYOUT_SCREEN_TAG
import com.cloudbasepredictor.testutil.LayoutCase
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.checkLayouts
import com.cloudbasepredictor.ui.panes.WindowLayout
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.screens.forecast.views.ChartTextProbe
import com.cloudbasepredictor.ui.screens.forecast.views.ChartTextProbeApi
import com.cloudbasepredictor.ui.screens.forecast.views.ThermicForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.chartTextProbe
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlinx.coroutines.awaitCancellation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The mark of missing terrain in the corner under the altitude axis of a narrow thermic chart. */
@OptIn(ChartTextProbeApi::class)
@RunWith(AndroidJUnit4::class)
class TerrainMarkLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val simulated =
        SimulatedTestData.forecastUiState(context, ForecastMode.THERMIC).copy(isTerrainMissing = true)

    @After
    fun stopListening() {
        chartTextProbe = null
    }

    @Test
    fun mark_fitsBesideTheTimeLabels() {
        val texts = LastFrame()
        chartTextProbe = texts
        var words = emptyList<String>()
        val foehn = ForecastFoehnPreviewData.presentation(0)
        val withFoehn = simulated.copy(selectedDayIndex = 0, dayChips = foehn.dayChips, foehn = foehn.foehn)

        composeRule.checkLayouts(
            cases = listOf("en", "de", "ru", "ka", "th").flatMap { language ->
                listOf(320.dp, 360.dp).flatMap { width ->
                    listOf(1f, 1.3f, 2f).map { LayoutCase(DpSize(width, 560.dp), it, language) }
                }
            },
            variants = listOf(false, true),
            content = { hasFoehn ->
                val strings = forecastScreenStrings()
                SideEffect { words = strings.chart.withoutTerrain.split(' ') }
                ThermicForecastView(
                    uiState = if (hasFoehn) withFoehn else simulated,
                    strings = strings.chart,
                    noThermalsMessage = strings.noThermals,
                    foehnStrings = strings.foehn,
                )
            },
        ) {
            // The host draws nothing, and so records no text, until it takes a picture.
            composeRule.onNodeWithTag(LAYOUT_SCREEN_TAG).captureToImage()
            val (size, drawn) = texts.frameWith(words)
            val mark = drawn.filter { (text, _) -> text in words }
            require(mark.map { it.first } == words) { "the mark is $mark, not $words" }
            mark.forEach { (word, box) ->
                require(box.left >= 0 && box.right <= size.width && box.top >= 0 && box.bottom <= size.height) {
                    "\"$word\" at $box is cut by the canvas $size"
                }
                drawn.filter { it !in mark && it.second.overlaps(box) }.forEach { (text, other) ->
                    require(false) { "\"$word\" at $box lies over \"$text\" at $other" }
                }
            }
            checkControls(tagged(ForecastTestTags.TERRAIN_MARK))
            val target = tagged(ForecastTestTags.TERRAIN_MARK).single().boundsDp()
            require(target.width >= 48 - ROUNDING_DP && target.height >= 48 - ROUNDING_DP) { "a tap area of $target" }
        }
    }

    @Test
    fun tapOnTheMark_opensTheHelpWithTheMissingTerrain() {
        showScreen { simulated }

        composeRule.onNodeWithTag(ForecastTestTags.TERRAIN_MARK).performClick()

        val row = listOf(R.string.help_terrain_label, R.string.help_terrain_not_loaded)
            .joinToString(" - ") { context.getString(it) }
        composeRule.onNode(hasText(row)).assertIsDisplayed()
        composeRule.onNode(hasTestTag(ForecastTestTags.THERMIC_CURSOR_PANEL)).assertDoesNotExist()
    }

    @Test
    fun message_comesOnceWithTheMarkedChartAndGoesWithIt() {
        val place = requireNotNull(simulated.selectedPlace)
        val withTerrain = simulated.copy(isTerrainMissing = false)
        val loading = ForecastLoadingUiState(selectedPlace = place)
        var state by mutableStateOf<ForecastUiState>(loading)
        var layout by mutableStateOf(WindowLayout(hasNavigationRail = false, isShort = false, arrangement = null))
        var shows = 0
        var isShown = false
        showScreen(
            layout = { layout },
            showTerrainMessage = {
                shows++
                isShown = true
                try {
                    awaitCancellation()
                } finally {
                    isShown = false
                }
            },
        ) { state }

        fun check(expectedShows: Int, expectShown: Boolean, change: () -> Unit) {
            composeRule.runOnIdle(change)
            // The frames that the message waits for are not work that the test waits for.
            composeRule.mainClock.advanceTimeBy(1_000)
            composeRule.runOnIdle { assertEquals(expectedShows to expectShown, shows to isShown) }
        }

        check(0, false) { state = loading }
        check(0, false) { state = ForecastErrorUiState(ForecastLoadError.Offline, selectedPlace = place) }
        check(0, false) { state = simulated.copy(selectedForecastMode = ForecastMode.WIND) }
        check(1, true) { state = simulated }
        composeRule.onNodeWithTag(ForecastTestTags.TERRAIN_MARK).assertIsDisplayed()
        // A turned phone, another day and a refresh leave it.
        check(1, true) { layout = layout.copy(isShort = true) }
        check(1, true) { state = simulated.copy(isRefreshing = true) }
        check(1, false) { state = loading }
        check(1, false) { state = simulated }
        // Said again after the heights had come.
        check(1, false) { state = withTerrain }
        check(2, true) { state = simulated }
        check(2, false) { state = withTerrain }
    }

    /** Without the map, which the host does not have. */
    private fun showScreen(
        layout: () -> WindowLayout = { WindowLayout(hasNavigationRail = false, isShort = false, arrangement = null) },
        showTerrainMessage: suspend () -> Unit = {},
        uiState: () -> ForecastUiState,
    ) = composeRule.setContent {
        CompositionLocalProvider(LocalInspectionMode provides true) {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = uiState(),
                    onDateSelected = {},
                    onOpenMap = {},
                    layout = layout(),
                    showTerrainMessage = showTerrainMessage,
                )
            }
        }
    }

    /** The texts of the last frame of each chart; the chart of the case before is gone from them. */
    private class LastFrame : ChartTextProbe {
        private val frames = LinkedHashMap<Any, Pair<Size, MutableList<Pair<String, Rect>>>>()

        override fun onChart(chart: Any, size: Size) {
            frames.remove(chart)
            frames[chart] = size to mutableListOf()
        }

        override fun onText(chart: Any, text: String, box: Rect) {
            frames[chart]?.second?.add(text to box)
        }

        fun frameWith(words: List<String>): Pair<Size, List<Pair<String, Rect>>> =
            frames.values.lastOrNull { (_, texts) -> texts.any { it.first in words } } ?: (Size.Zero to emptyList())
    }

    private companion object {
        const val ROUNDING_DP = 0.5f
    }
}
