package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.LayoutCase
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.checkLayouts
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.screens.forecast.views.ChartTextProbe
import com.cloudbasepredictor.ui.screens.forecast.views.ChartTextProbeApi
import com.cloudbasepredictor.ui.screens.forecast.views.ThermicForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.chartTextProbe
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** The mark of missing terrain in the corner under the altitude axis of a 360 dp wide thermic chart. */
@OptIn(ChartTextProbeApi::class)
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
            cases = listOf("en", "de", "ru").flatMap { language ->
                listOf(1f, 1.3f, 2f).map { LayoutCase(DpSize(360.dp, 560.dp), it, language) }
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
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(uiState = simulated, onDateSelected = {}, onOpenMap = {})
            }
        }

        composeRule.onNodeWithTag(ForecastTestTags.TERRAIN_MARK).performClick()

        val row = listOf(R.string.help_terrain_label, R.string.help_terrain_not_loaded)
            .joinToString(" - ") { context.getString(it) }
        composeRule.onNode(hasText(row)).assertIsDisplayed()
        composeRule.onNode(hasTestTag(ForecastTestTags.THERMIC_CURSOR_PANEL)).assertDoesNotExist()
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
