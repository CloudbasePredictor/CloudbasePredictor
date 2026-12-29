package com.cloudbasepredictor.ui.screens.forecast.views

import android.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.ChartTexts
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.FOEHN_STRIP
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.THERMIC_CURSOR_PANEL
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** The cursor that a tap leaves on a chart, and the values beside it. */
@RunWith(AndroidJUnit4::class)
class ChartCursorTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val chartTexts = ChartTexts()

    private var size by mutableStateOf(UPRIGHT)

    /** Null for that of the device. */
    private var density by mutableStateOf<Float?>(null)
    private val chart get() = composeRule.onNodeWithTag(CHART)

    @Test
    fun wind_keepsTheHourAndTheAltitudeOfTheCursorWhenThePhoneIsTurned() {
        showSimulated(ForecastMode.WIND)
        // Such as "14h  2.2 km".
        val readout = { chartTexts.of(chart).single { it.endsWith(" km") && "h  " in it } }
        tap(x = 0.7f, y = 0.3f)
        val upright = readout()

        turn()

        assertSameHourAndAltitude(upright, readout())
    }

    @Test
    fun wind_keepsTheCursorInTheSurfaceRowWhenThePhoneIsTurned() {
        showSimulated(ForecastMode.WIND)
        val readout = { chartTexts.of(chart).filter { it.endsWith("h  10 m") } }
        // From the bottom up to the row right below the plot.
        val height = chart.fetchSemanticsNode().size.height
        val inRow = (height - 1 downTo 0 step height / 60).first { y ->
            chart.performTouchInput { click(Offset(width * 0.7f, y.toFloat())) }
            readout().isNotEmpty()
        }
        val upright = readout()
        assertTrue("a tap at $inRow", upright.size == 1)

        turn()

        assertEquals(upright, readout())
    }

    @Test
    fun thermic_keepsTheTimeAndTheAltitudeOfTheCursorWhenThePhoneIsTurned() {
        showSimulated(ForecastMode.THERMIC)
        tap(x = 0.7f, y = 0.4f)
        val upright = panelTexts().first()

        turn()

        assertSameHourAndAltitude(upright, panelTexts().first())
    }

    /**
     * A narrow plot holds several hours in a column, and the last column of an odd number of hours is as wide as the
     * others. The densities are those of the web page and of two phones, whose plots hold 4, 2 and 1 hours a column.
     */
    @Test
    fun thermic_keepsTheTimeWhenTheTurnedChartGroupsTheHoursInAnotherWay() {
        showSimulated(ForecastMode.THERMIC)
        val changed = mutableListOf<String>()
        listOf(1f, 2.625f, 3.375f).forEach { value ->
            density = value
            // From the axis to the right edge, on borders of columns and between them.
            for (percent in 30..99 step 3) {
                size = UPRIGHT
                tap(x = percent / 100f, y = 0.4f)
                val upright = panelTexts().first().substringBefore(' ')
                turn()
                val turned = panelTexts().first().substringBefore(' ')
                if (turned != upright) changed += "density $value, $percent %: $upright to $turned"
            }
        }
        assertEquals(emptyList<String>(), changed)
    }

    /** In a low window the values need the height down to the time axis. */
    @Test
    fun thermic_showsTheValuesOverTheFoehnStrip() {
        size = LOW
        var openedFoehn = 0
        composeRule.setContent {
            CloudbasePredictorTheme {
                Box(Modifier.size(size).testTag(CHART)) {
                    ThermicForecastView(
                        uiState = ForecastFoehnPreviewData.readyState(ForecastMode.THERMIC),
                        strings = ForecastPreviewData.chartStrings,
                        noThermalsMessage = "",
                        onOpenFoehn = { openedFoehn++ },
                    )
                }
            }
        }
        composeRule.onNodeWithTag(FOEHN_STRIP).performClick()
        assertEquals("the strip takes its taps", 1, openedFoehn)
        composeRule.onNodeWithTag(THERMIC_CURSOR_PANEL).assertDoesNotExist()
        val before = chart.captureToImage()

        tap(x = 0.6f, y = 0.4f)

        val origin = chart.fetchSemanticsNode().boundsInRoot
        val panel = composeRule.onNodeWithTag(THERMIC_CURSOR_PANEL).fetchSemanticsNode().boundsInRoot
        val strip = composeRule.onNodeWithTag(FOEHN_STRIP).fetchSemanticsNode().boundsInRoot
        val shared = panel.intersect(strip).translate(-origin.left, -origin.top)
        assertTrue("the values reach the strip: $panel, $strip", shared.width > 0 && shared.height > 0)
        val after = chart.captureToImage()
        val pixelsBefore = IntArray(before.width * before.height).also(before::readPixels)
        val pixelsAfter = IntArray(after.width * after.height).also(after::readPixels)
        var ofStrip = 0
        var stillShown = 0
        for (y in shared.top.toInt() until shared.bottom.toInt()) {
            for (x in shared.left.toInt() until shared.right.toInt()) {
                val color = pixelsBefore[y * before.width + x]
                if (!isColorful(color)) continue
                ofStrip++
                if (isColorful(pixelsAfter[y * after.width + x])) stillShown++
            }
        }
        assertTrue("the strip was seen there", ofStrip > 0)
        assertEquals("pixels of the strip over the values", 0, stillShown)
    }

    private fun showSimulated(mode: ForecastMode) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val state = SimulatedTestData.forecastUiState(context, mode)
        val strings = ForecastPreviewData.chartStrings
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides (density?.let(::Density) ?: LocalDensity.current)) {
                CloudbasePredictorTheme {
                    Box(Modifier.size(size).testTag(CHART)) {
                        if (mode == ForecastMode.WIND) {
                            WindForecastView(uiState = state, strings = strings)
                        } else {
                            ThermicForecastView(uiState = state, strings = strings, noThermalsMessage = "")
                        }
                    }
                }
            }
        }
    }

    private fun tap(x: Float, y: Float) {
        chart.performTouchInput { click(Offset(width * x, height * y)) }
        composeRule.waitForIdle()
    }

    private fun turn() {
        size = DpSize(UPRIGHT.height, UPRIGHT.width)
        composeRule.waitForIdle()
    }

    private fun panelTexts(): List<String> = composeRule.onNodeWithTag(THERMIC_CURSOR_PANEL)
        .fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }

    /** Both start with the time and go on with an altitude in km. */
    private fun assertSameHourAndAltitude(expected: String, actual: String) {
        assertEquals(expected.substringBefore(' '), actual.substringBefore(' '))
        val (before, after) = listOf(expected, actual).map { ALTITUDE.find(it)!!.groupValues[1].toFloat() }
        assertEquals("$expected and $actual", before, after, ALTITUDE_TOLERANCE_KM)
    }

    /** The level of the strip, unlike the grey and white of the values. */
    private fun isColorful(color: Int): Boolean {
        val channels = listOf(Color.red(color), Color.green(color), Color.blue(color))
        return abs(channels.max() - channels.min()) > COLORFUL_SPREAD
    }

    private companion object {
        const val CHART = "chart"
        val UPRIGHT = DpSize(210.dp, 320.dp)
        val LOW = DpSize(320.dp, 170.dp)
        val ALTITUDE = Regex("""(\d+(?:\.\d+)?) km""")
        // The plot is shorter in the turned window, so its rows of cells can be higher.
        const val ALTITUDE_TOLERANCE_KM = 0.25f
        const val COLORFUL_SPREAD = 60
    }
}
