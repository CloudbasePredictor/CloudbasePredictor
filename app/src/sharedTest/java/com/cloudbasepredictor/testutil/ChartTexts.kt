package com.cloudbasepredictor.testutil

import android.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import com.cloudbasepredictor.ui.screens.forecast.views.ChartTextProbe
import com.cloudbasepredictor.ui.screens.forecast.views.ChartTextProbeApi
import com.cloudbasepredictor.ui.screens.forecast.views.chartTextProbe
import org.junit.rules.ExternalResource
import kotlin.math.abs

/** The texts in the last frame of the one chart that a test shows. */
@OptIn(ChartTextProbeApi::class)
class ChartTexts : ExternalResource() {
    private val texts = mutableListOf<Pair<String, Rect>>()

    override fun before() {
        chartTextProbe = object : ChartTextProbe {
            override fun onChart(chart: Any, size: Size) = texts.clear()

            override fun onText(chart: Any, text: String, box: Rect) {
                texts += text to box
            }
        }
    }

    override fun after() {
        chartTextProbe = null
    }

    /** What [chart] shows now. The host draws nothing, and so records no text, until it takes a picture. */
    fun of(chart: SemanticsNodeInteraction): List<String> {
        chart.captureToImage()
        return texts.map { it.first }
    }

    /** Where [chart] shows its only text that [isWanted]. */
    fun boxOf(chart: SemanticsNodeInteraction, isWanted: (String) -> Boolean): Rect {
        chart.captureToImage()
        return texts.single { isWanted(it.first) }.second
    }
}

/** Whether a pixel of a picture has the [target] color, give or take [tolerance] in each channel. */
internal fun isNearColor(color: Int, target: Int, tolerance: Int): Boolean =
    abs(Color.red(color) - Color.red(target)) <= tolerance &&
        abs(Color.green(color) - Color.green(target)) <= tolerance &&
        abs(Color.blue(color) - Color.blue(target)) <= tolerance
