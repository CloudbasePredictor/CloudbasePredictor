@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import com.cloudbasepredictor.ui.screens.forecast.fittingFontSize
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * Draws [text], one word a line, at the bottom of [area], the corner under the altitude axis: smaller where the font
 * scale or the first time label leaves less room, and as far right as the axis labels where it can.
 */
internal fun DrawScope.drawTerrainMark(textMeasurer: TextMeasurer, text: String, style: TextStyle, area: Rect) {
    val words = text.split(' ')
    fun layouts(size: Float) = words.map { textMeasurer.measureCanvasText(it, style.copy(fontSize = size.sp)) }
    val left = area.left + MARK_MIN_START.toPx()
    val bottom = area.bottom - MARK_BOTTOM.toPx()
    val size = fittingFontSize(
        maxSize = CHART_TEXT_MIN_SIZE.value,
        minSize = MARK_MIN_SIZE.toSp().value,
        step = MARK_SIZE_STEP,
    ) { size ->
        val lines = layouts(size)
        lines.maxOf { it.size.width } <= area.right - left && lines.sumOf { it.size.height } <= bottom - area.top
    }
    val lines = layouts(size)
    val x = (area.right - lines.maxOf { it.size.width }).coerceIn(left, area.left + MARK_START.toPx())
    var top = bottom - lines.sumOf { it.size.height }
    lines.forEach { line ->
        drawCanvasLayout(line, x, top + line.firstBaseline)
        top += line.size.height
    }
}

@Composable
internal fun terrainMarkStyle(): TextStyle =
    TextStyle(color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)

/** The touch area over the mark that [drawTerrainMark] draws: a tap opens the help, which says what is missing. */
@Composable
internal fun TerrainMarkButton(
    description: String,
    openHelp: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(width = THERMIC_AXIS_WIDTH, height = MARK_TOUCH_HEIGHT)
            .testTag(ForecastTestTags.TERRAIN_MARK)
            .clickable(onClickLabel = openHelp, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
    )
}

// Where the labels of the altitude axis start.
private val MARK_START = 8.dp
private val MARK_MIN_START = 4.dp
private val MARK_BOTTOM = 3.dp
// Reached only by long words at twice the font size, whose time labels leave the least room.
private val MARK_MIN_SIZE = 4.dp
private const val MARK_SIZE_STEP = 0.5f
private val MARK_TOUCH_HEIGHT = 48.dp

@Preview(name = "Thermic without terrain", showBackground = true, widthDp = 360, heightDp = 560)
@Composable
private fun ThermicTerrainMarkPreview() {
    CloudbasePredictorTheme {
        ThermicForecastView(
            strings = ForecastPreviewData.chartStrings,
            noThermalsMessage = ForecastPreviewData.noThermalsMessage,
            uiState = ForecastPreviewData.stateForMode(ForecastMode.THERMIC).copy(isTerrainMissing = true),
        )
    }
}

@Preview(name = "Thermic without terrain 2x", showBackground = true, widthDp = 360, heightDp = 560, fontScale = 2f)
@Composable
private fun ThermicTerrainMarkLargeFontPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        ThermicForecastView(
            strings = ForecastPreviewData.chartStrings,
            noThermalsMessage = ForecastPreviewData.noThermalsMessage,
            uiState = ForecastPreviewData.stateForMode(ForecastMode.THERMIC).copy(isTerrainMissing = true),
        )
    }
}
