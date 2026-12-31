package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.units.WindSpeedUnit
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.LAYOUT_SCREEN_TAG
import com.cloudbasepredictor.testutil.LayoutCase
import com.cloudbasepredictor.testutil.LayoutCheck
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.checkLayouts
import com.cloudbasepredictor.testutil.checkNothingOnThePlot
import com.cloudbasepredictor.testutil.isWholeLine
import com.cloudbasepredictor.testutil.textLayout
import com.cloudbasepredictor.ui.panes.WindowLayout
import com.cloudbasepredictor.ui.screens.forecast.views.ChartTextProbe
import com.cloudbasepredictor.ui.screens.forecast.views.ChartTextProbeApi
import com.cloudbasepredictor.ui.screens.forecast.views.StuveForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.WindForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.chartTextProbe
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The forecast of a phone at the largest system font: nothing cut, broken or run together. */
@OptIn(ChartTextProbeApi::class)
@RunWith(AndroidJUnit4::class)
class LargestFontForecastTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @After
    fun stopListening() {
        chartTextProbe = null
    }

    /** Beside the map the source took the room of the place name, and the chosen day under it was cut. */
    @Test
    fun besideTheMap_theChosenDayAndTheSourceStandWhole() = checkPhoneOnItsSide(isBesideMap = true, PANES_BESIDE_MAP) {
        val inButton = hasAnyAncestor(hasTestTag(ForecastTestTags.DAY_BUTTON))
        val texts = nodes(hasText("", substring = true) and inButton, useUnmergedTree = true)
        require(texts.size >= 2) { "${texts.size} texts for the place and its day" }
        texts.map { it.textLayout() }.forEach { layout ->
            // A long name may end in an ellipsis, but its line has its whole height.
            val lineHeight = layout.multiParagraph.height
            require(layout.size.height >= lineHeight - 1) {
                "\"${layout.layoutInput.text}\" is cut from $lineHeight to ${layout.size.height} px"
            }
        }
    }

    @Test
    fun besideTheChart_theSourceStandsWhole() = checkPhoneOnItsSide(isBesideMap = false, PANES_ALONE) {}

    /** The speeds of the legend touched each other, and so did the last two temperatures. */
    @Test
    fun chartNumbersInARowStandApart() {
        val texts = mutableListOf<Pair<String, Rect>>()
        var chartWidth = 0f
        chartTextProbe = object : ChartTextProbe {
            override fun onChart(chart: Any, size: Size) {
                chartWidth = size.width
                texts.clear()
            }

            override fun onText(chart: Any, text: String, box: Rect) {
                texts += text to box
            }
        }
        composeRule.checkLayouts(
            cases = CHARTS.map { LayoutCase(it, LARGEST_FONT) },
            variants = listOf(
                ForecastMode.STUVE to WindSpeedUnit.KMH,
                ForecastMode.WIND to WindSpeedUnit.KMH,
                ForecastMode.WIND to WindSpeedUnit.MPS,
            ),
            content = { (mode, windUnit) ->
                val state = SimulatedTestData.forecastUiState(context, mode)
                val uiState = state.copy(displayUnits = state.displayUnits.copy(windSpeed = windUnit))
                val strings = forecastScreenStrings().chart
                when (mode) {
                    ForecastMode.STUVE -> StuveForecastView(uiState, strings)
                    else -> WindForecastView(uiState, strings)
                }
            },
        ) { (mode, windUnit) ->
            // The host draws nothing, and so records no text, until it takes a picture.
            composeRule.onNodeWithTag(LAYOUT_SCREEN_TAG).captureToImage()
            // The temperatures end in a degree sign, the speeds of the legend stand in the row of their unit.
            val legendTop = texts.firstOrNull { (text, _) -> text == windUnit.label }?.second?.top
            val row = texts.filter { (text, box) ->
                if (mode == ForecastMode.STUVE) {
                    TEMPERATURE.matches(text)
                } else {
                    box.top == legendTop && text != windUnit.label
                }
            }.sortedBy { (_, box) -> box.left }
            require(row.size >= 2) { "$row gives no scale" }
            if (mode == ForecastMode.WIND && windUnit == WindSpeedUnit.MPS) {
                val last = row.single { (text, _) -> text == "16.7" }.second
                require(last.right <= chartWidth) { "16.7 ends at ${last.right} px in a ${chartWidth} px chart" }
                val (before, box) = row[row.lastIndex - 1]
                val digit = last.width / "16.7".length
                require(last.left - box.right >= digit - 1f) { "$before and 16.7 read as one number" }
            }
            row.zipWithNext().forEach { (left, right) ->
                val digit = left.second.width / left.first.length
                val gap = right.second.left - left.second.right
                require(gap >= digit / 5) { "${left.first} and ${right.first} are $gap px apart, a digit has $digit" }
            }
        }
    }

    private fun checkPhoneOnItsSide(isBesideMap: Boolean, sizes: List<DpSize>, check: LayoutCheck.() -> Unit) =
        composeRule.checkLayouts(
            cases = listOf("en", "de").flatMap { language -> sizes.map { LayoutCase(it, LARGEST_FONT, language) } },
            variants = listOf(ForecastMode.STUVE),
            content = { mode ->
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context, mode),
                    onDateSelected = {},
                    onOpenMap = {},
                    layout = WindowLayout(hasNavigationRail = true, isShort = true, arrangement = null),
                    isBesideMap = isBesideMap,
                )
            },
        ) {
            val caption = node(hasTestTag(ForecastTestTags.FORECAST_CAPTION), useUnmergedTree = true).textLayout()
            require(caption.isWholeLine()) { "the source takes ${caption.lineCount} lines" }
            checkNothingOnThePlot()
            check()
        }

    private companion object {
        const val LARGEST_FONT = 2f
        val TEMPERATURE = Regex("-?\\d+°")

        /** The forecast beside the map of phones on their side 320 dp (a split screen), 360 and 412 dp high. */
        val PANES_BESIDE_MAP = listOf(DpSize(320.dp, 296.dp), DpSize(382.dp, 336.dp), DpSize(487.dp, 388.dp))

        /** The same phones without the map, less the navigation rail. */
        val PANES_ALONE = listOf(DpSize(488.dp, 296.dp), DpSize(660.dp, 336.dp), DpSize(835.dp, 388.dp))

        /** The chart of phones 320, 360 and 412 dp wide, and beside the map of a phone on its side. */
        val CHARTS =
            listOf(DpSize(320.dp, 280.dp), DpSize(360.dp, 440.dp), DpSize(412.dp, 580.dp), DpSize(310.dp, 250.dp))
    }
}
