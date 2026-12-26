@file:Suppress("FunctionNaming", "MagicNumber", "TooManyFunctions")

package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastFoehnStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import com.cloudbasepredictor.ui.screens.forecast.foehnStrongestSignal
import com.cloudbasepredictor.ui.screens.forecast.isLevel
import com.cloudbasepredictor.ui.screens.forecast.englishForecastFoehnStrings
import com.cloudbasepredictor.ui.screens.forecast.stripLabels
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlin.math.sqrt

/** The height the strip takes from a chart, only on a day that has one. */
val FOEHN_STRIP_HEIGHT: Dp = 22.dp

/**
 * The strip's touch area is this much taller than the drawn strip, for a target of 48 dp. Each chart splits it
 * above and below the strip so that it covers no part of its plot, and places the strip by the part below.
 */
val FOEHN_STRIP_TOUCH_EXTRA: Dp = 26.dp

/**
 * The colours of the levels; the pattern of the strip and the shape of the day's dot carry the level, the colour
 * repeats it.
 */
data class FoehnColors(
    val possible: Color,
    val likely: Color,
    val strong: Color,
    val onStrong: Color,
    val noData: Color,
    val background: Color,
    val onBackground: Color,
    val outline: Color,
) {
    fun of(signal: FoehnSignal): Color = when (signal) {
        FoehnSignal.POSSIBLE -> possible
        FoehnSignal.LIKELY -> likely
        FoehnSignal.STRONG -> strong
        FoehnSignal.NO_DATA, FoehnSignal.NONE -> noData
    }
}

@Composable
fun foehnColors(): FoehnColors {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    return remember(scheme, isDark) {
        FoehnColors(
            // Darker than the mockup's yellow on light surfaces, for 3:1 of the dots against them.
            possible = if (isDark) Color(0xFFF5C04A) else Color(0xFFB07D00),
            likely = if (isDark) Color(0xFFF0803C) else Color(0xFFEC6A1B),
            // Dark enough in both themes for 4.5:1 of the white word.
            strong = if (isDark) Color(0xFFD1373C) else Color(0xFFB3261E),
            onStrong = Color.White,
            noData = scheme.outline,
            background = scheme.surface,
            onBackground = scheme.onSurface,
            outline = scheme.outlineVariant,
        )
    }
}

/** How a level fills its part of the strip. */
enum class FoehnStripFill { DOTS, HATCH, SOLID, NO_DATA }

/** The fill of [this] in the strip, or null for an hour without foehn. */
val FoehnSignal.stripFill: FoehnStripFill?
    get() = when (this) {
        FoehnSignal.POSSIBLE -> FoehnStripFill.DOTS
        FoehnSignal.LIKELY -> FoehnStripFill.HATCH
        FoehnSignal.STRONG -> FoehnStripFill.SOLID
        FoehnSignal.NO_DATA -> FoehnStripFill.NO_DATA
        FoehnSignal.NONE -> null
    }

/** True where the thermals are hatched too: at likely and strong foehn. */
val FoehnSignal.hatchesThermals: Boolean
    get() = this == FoehnSignal.LIKELY || this == FoehnSignal.STRONG

/**
 * Neighbouring columns of a chart with the same signal, without the columns of no foehn. [first] and [count] count
 * columns; the signal of a column of several hours is its [foehnStrongestSignal].
 */
data class FoehnStripRun(val first: Int, val count: Int, val signal: FoehnSignal)

/** The runs of the chart [columns], each a list of local hours; an hour without a signal has no data. */
fun foehnStripRuns(columns: List<List<Int>>, signals: Map<Int, FoehnSignal>): List<FoehnStripRun> {
    val columnSignals = columns.map { hours ->
        foehnStrongestSignal(hours.map { signals[it] ?: FoehnSignal.NO_DATA }) ?: FoehnSignal.NONE
    }
    val runs = mutableListOf<FoehnStripRun>()
    var start = 0
    while (start < columnSignals.size) {
        var end = start
        while (end < columnSignals.size && columnSignals[end] == columnSignals[start]) end++
        if (columnSignals[start] != FoehnSignal.NONE) runs += FoehnStripRun(start, end - start, columnSignals[start])
        start = end
    }
    return runs
}

/** The runs as words with their hours, such as "likely 11:00–15:00, strong 15:00–23:00". */
fun foehnRunsText(runs: List<FoehnStripRun>, columns: List<List<Int>>, strings: ForecastFoehnStrings): String =
    runs.joinToString(", ") { run ->
        val from = columns[run.first].first()
        val to = columns[run.first + run.count - 1].last() + 1
        "${strings.level(run.signal)} ${hourText(from)}–${hourText(to)}"
    }

private fun hourText(hour: Int): String = "${hour.toString().padStart(2, '0')}:00"

/**
 * The strip of the foehn hours for a chart whose plot starts [plotStart] from the left and fills the rest. The
 * columns of the plot come from [columnsForWidth], which gets the plot width in pixels. A tap opens the sheet.
 * [labels] name the day, longest first, such as "Foehn likely · 6 of 10", "likely · 6/10" and "6/10": the first
 * that fits, measured, stands on the longest run of [labelLevel], the level of the day, with an hour in
 * [labelHours], the hours that level comes from; else in the widest free part of the strip, else at its start in
 * place of the title. It never stands on a run of another level.
 */
@Composable
fun ForecastFoehnStrip(
    signals: Map<Int, FoehnSignal>,
    columnsForWidth: (Float) -> List<List<Int>>,
    strings: ForecastFoehnStrings,
    plotStart: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    touchBelow: Dp = FOEHN_STRIP_TOUCH_EXTRA / 2,
    labels: List<String> = emptyList(),
    labelLevel: FoehnSignal? = null,
    labelHours: IntRange? = null,
) {
    val colors = foehnColors()
    val wordStyle = remember(colors) {
        TextStyle(color = colors.onBackground, fontSize = CHART_TEXT_MIN_SIZE, fontWeight = FontWeight.Bold)
    }
    // The name lists the hours as they are, without the columns of a narrow chart.
    val hourColumns = remember(signals) { signals.keys.sorted().map(::listOf) }
    val description = remember(signals, strings, labels) {
        val text = foehnRunsText(foehnStripRuns(hourColumns, signals), hourColumns, strings)
        // The title first: the name starts with it on every day.
        listOfNotNull("${strings.title}: $text", labels.firstOrNull()).joinToString(". ")
    }
    // The touch area is taller than the drawn strip: by touchBelow below it and the rest of the extra above it.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(FOEHN_STRIP_HEIGHT + FOEHN_STRIP_TOUCH_EXTRA)
            .testTag(ForecastTestTags.FOEHN_STRIP)
            .clickable(onClickLabel = strings.openDetails, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.TopStart,
    ) {
        FoehnStripCanvas(
            signals = signals,
            columnsForWidth = columnsForWidth,
            strings = strings,
            plotStart = plotStart,
            colors = colors,
            wordStyle = wordStyle,
            label = FoehnStripLabel(labels, labelLevel, labelHours),
            modifier = Modifier.padding(top = FOEHN_STRIP_TOUCH_EXTRA - touchBelow),
        )
    }
}

@Composable
private fun FoehnStripCanvas(
    signals: Map<Int, FoehnSignal>,
    columnsForWidth: (Float) -> List<List<Int>>,
    strings: ForecastFoehnStrings,
    plotStart: Dp,
    colors: FoehnColors,
    wordStyle: TextStyle,
    label: FoehnStripLabel,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer(cacheSize = CHART_TEXT_CACHE_SIZE)
    // A chart canvas, so that the label test sees the words of the strip too.
    ChartCanvas(modifier = modifier.fillMaxWidth().height(FOEHN_STRIP_HEIGHT)) {
        val plotLeft = plotStart.toPx()
        val plotWidth = size.width - plotLeft
        if (plotWidth <= 0f) return@ChartCanvas
        val barTop = 1.dp.toPx()
        val barHeight = size.height - 2.dp.toPx()
        drawLine(
            color = colors.outline,
            start = Offset(plotLeft, size.height - 0.5.dp.toPx()),
            end = Offset(size.width, size.height - 0.5.dp.toPx()),
            strokeWidth = 1.dp.toPx(),
        )
        val columns = columnsForWidth(plotWidth)
        if (columns.isEmpty()) {
            drawStripStart(strings.title, null, plotLeft, textMeasurer, wordStyle, colors)
            return@ChartCanvas
        }
        val columnWidth = plotWidth / columns.size
        val runs = foehnStripRuns(columns, signals)
        fun rectOf(first: Int, count: Int) = Rect(
            left = plotLeft + first * columnWidth + 1.dp.toPx(),
            top = barTop,
            right = plotLeft + (first + count) * columnWidth - 1.dp.toPx(),
            bottom = barTop + barHeight,
        )
        val labelled = labelledRun(runs, columns, label.level, label.hours)
        val margin = 8.dp.toPx()
        // The label goes where its longest form fits: on the labelled run first, else in the widest free part.
        val places = listOfNotNull(labelled?.let { it to rectOf(it.first, it.count) }) +
            foehnStripGaps(runs, columns.size).sortedByDescending { it.count() }
                .map { null to rectOf(it.first, it.count()) }
        val placed = label.texts.asSequence().mapNotNull { text ->
            val width = textMeasurer.measureCanvasText(text, wordStyle).size.width + margin
            places.firstOrNull { (_, rect) -> width <= rect.width }?.let { (run, rect) -> Triple(text, run, rect) }
        }.firstOrNull()
        // Nowhere on the plot: the start of the strip, where the title stands, takes the label if it fits there.
        drawStripStart(strings.title, label.texts.takeIf { placed == null }, plotLeft, textMeasurer, wordStyle, colors)
        runs.forEach { run ->
            val rect = rectOf(run.first, run.count)
            if (rect.width <= 0f) return@forEach
            drawFoehnFill(run.signal, rect, colors)
            val words = if (placed != null && placed.second == run) {
                listOf(placed.first)
            } else {
                listOf(strings.level(run.signal))
            }
            drawFoehnWord(words, run.signal, rect, textMeasurer, wordStyle, colors)
        }
        if (placed != null && placed.second == null) {
            val layout = textMeasurer.measureCanvasText(placed.first, wordStyle)
            val left = placed.third.center.x - layout.size.width / 2f
            drawCanvasText(textMeasurer, placed.first, left, centeredBaseline(layout), wordStyle)
        }
    }
}

/** The ranges of columns without foehn, between and around [runs] of a strip of [columnCount] columns. */
fun foehnStripGaps(runs: List<FoehnStripRun>, columnCount: Int): List<IntRange> {
    val gaps = mutableListOf<IntRange>()
    var next = 0
    runs.sortedBy { it.first }.forEach { run ->
        if (run.first > next) gaps += next until run.first
        next = maxOf(next, run.first + run.count)
    }
    if (next < columnCount) gaps += next until columnCount
    return gaps
}

/** The texts of the day's label, longest first, the level of the day and the local hours that level comes from. */
internal data class FoehnStripLabel(val texts: List<String>, val level: FoehnSignal?, val hours: IntRange?)

/**
 * The run that carries the label of the day: the longest run of the day's [level] with an hour of the chart
 * [columns] in [hours], the hours that level comes from (any hour when null). Null without a level or without such
 * a run: a run of another level never carries it, since its word would then disagree with the run.
 */
fun labelledRun(
    runs: List<FoehnStripRun>,
    columns: List<List<Int>>,
    level: FoehnSignal?,
    hours: IntRange?,
): FoehnStripRun? {
    if (level == null || !level.isLevel) return null
    fun inHours(run: FoehnStripRun) =
        hours == null || (run.first until run.first + run.count).any { column -> columns[column].any { it in hours } }
    return runs.filter { it.signal == level && inHours(it) }.maxByOrNull { it.count }
}

/**
 * The start of the strip, left of the plot: the foehn sign with the title, or the first of [labels] that fits
 * there in place of both.
 */
private fun DrawScope.drawStripStart(
    title: String,
    labels: List<String>?,
    plotLeft: Float,
    textMeasurer: TextMeasurer,
    wordStyle: TextStyle,
    colors: FoehnColors,
) {
    val start = 5.dp.toPx()
    val end = plotLeft - 3.dp.toPx()
    val label = labels.orEmpty().asSequence()
        .map { it to textMeasurer.measureCanvasText(it, wordStyle) }
        .firstOrNull { (_, layout) -> start + layout.size.width <= end }
    if (label != null) {
        drawCanvasText(textMeasurer, label.first, start, centeredBaseline(label.second), wordStyle)
        return
    }
    val iconSize = 16.dp.toPx()
    drawFoehnIcon(Offset(start, (size.height - iconSize) / 2f), iconSize, colors.onBackground)
    val titleLayout = textMeasurer.measureCanvasText(title, wordStyle)
    val titleLeft = start + iconSize + 3.dp.toPx()
    if (titleLeft + titleLayout.size.width <= end) {
        drawCanvasText(textMeasurer, title, titleLeft, centeredBaseline(titleLayout), wordStyle)
    }
}

/** The first of [words] that fits in the middle of its part of the strip, if one does. */
private fun DrawScope.drawFoehnWord(
    words: List<String>,
    signal: FoehnSignal,
    rect: Rect,
    textMeasurer: TextMeasurer,
    wordStyle: TextStyle,
    colors: FoehnColors,
) {
    val margin = 8.dp.toPx()
    val (word, layout) = words.asSequence()
        .map { it to textMeasurer.measureCanvasText(it, wordStyle) }
        .firstOrNull { (_, layout) -> layout.size.width + margin <= rect.width } ?: return
    val baseline = centeredBaseline(layout)
    val left = rect.center.x - layout.size.width / 2f
    if (signal == FoehnSignal.STRONG) {
        drawCanvasText(textMeasurer, word, left, baseline, wordStyle.copy(color = colors.onStrong))
        return
    }
    // A plate behind the word keeps it readable over the dots and stripes.
    drawRoundRect(
        color = colors.background.copy(alpha = 0.88f),
        topLeft = Offset(left - 3.dp.toPx(), rect.top + 3.dp.toPx()),
        size = Size(layout.size.width + 6.dp.toPx(), rect.height - 6.dp.toPx()),
        cornerRadius = CornerRadius(3.dp.toPx()),
    )
    drawCanvasText(textMeasurer, word, left, baseline, wordStyle)
}

private fun DrawScope.centeredBaseline(layout: androidx.compose.ui.text.TextLayoutResult): Float =
    (size.height - layout.size.height) / 2f + layout.firstBaseline

/** One part of the strip: dots, stripes, solid or thin grey stripes, with a frame in the colour of the level. */
fun DrawScope.drawFoehnFill(signal: FoehnSignal, rect: Rect, colors: FoehnColors) {
    val fill = signal.stripFill ?: return
    val radius = CornerRadius(4.dp.toPx())
    val color = colors.of(signal)
    drawRoundRect(
        color = if (fill == FoehnStripFill.SOLID) color else colors.background,
        topLeft = rect.topLeft,
        size = rect.size,
        cornerRadius = radius,
    )
    clipRect(rect.left, rect.top, rect.right, rect.bottom) {
        when (fill) {
            FoehnStripFill.DOTS -> drawDots(rect, color, step = 5.dp.toPx(), radius = 1.25.dp.toPx())
            FoehnStripFill.HATCH -> drawStripes(rect, color, step = 6.dp.toPx(), width = 3.dp.toPx(), rising = true)
            FoehnStripFill.NO_DATA ->
                drawStripes(rect, color, step = 7.dp.toPx(), width = 1.2.dp.toPx(), rising = false)
            FoehnStripFill.SOLID -> Unit
        }
    }
    drawRoundRect(
        color = color,
        topLeft = rect.topLeft,
        size = rect.size,
        cornerRadius = radius,
        style = Stroke(width = 1.4.dp.toPx()),
    )
}

/**
 * The columns whose thermals get the hatch: those with thermals ([hasThermals]) in a run of likely or strong
 * foehn, each with the level of its run. The strip stays the main signal; the hatch only marks the thermals.
 */
fun foehnThermalHatchColumns(
    columns: List<List<Int>>,
    signals: Map<Int, FoehnSignal>,
    hasThermals: (Int) -> Boolean,
): List<Pair<Int, FoehnSignal>> = foehnStripRuns(columns, signals)
    .filter { it.signal.hatchesThermals }
    .flatMap { run -> (run.first until run.first + run.count).map { it to run.signal } }
    .filter { (column, _) -> hasThermals(column) }

/**
 * A light hatch over the thermals of likely and strong foehn: in each column of [columns], from the top of its
 * thermals ([thermalTops], null without thermals; cut at the cloud base like the cells) down to [plot]'s bottom.
 * The foehn can tear the thermals apart.
 */
fun DrawScope.drawFoehnThermalHatch(
    columns: List<List<Int>>,
    signals: Map<Int, FoehnSignal>,
    thermalTops: List<Float?>,
    plot: Rect,
    colors: FoehnColors,
) {
    if (columns.isEmpty() || thermalTops.size != columns.size) return
    val columnWidth = plot.width / columns.size
    foehnThermalHatchColumns(columns, signals) { thermalTops[it] != null }.forEach { (column, signal) ->
        val top = thermalTops[column] ?: return@forEach
        val rect = Rect(
            left = plot.left + column * columnWidth,
            top = top,
            right = plot.left + (column + 1) * columnWidth,
            bottom = plot.bottom,
        )
        clipRect(rect.left, rect.top, rect.right, rect.bottom) {
            drawStripes(
                // Anchored at the plot, so that the stripes of neighbouring columns meet.
                rect = Rect(plot.left, rect.top, plot.right, rect.bottom),
                color = colors.of(signal).copy(alpha = thermalHatchAlpha(signal)),
                step = 6.dp.toPx(),
                width = 1.dp.toPx(),
                // Falling, unlike the rising stripes of the range of the thermal top.
                rising = false,
            )
        }
    }
}

// The hatch over the thermals stays light: the strip is the main signal.
private fun thermalHatchAlpha(signal: FoehnSignal): Float = if (signal == FoehnSignal.STRONG) 0.25f else 0.18f

private fun DrawScope.drawDots(rect: Rect, color: Color, step: Float, radius: Float) {
    var y = rect.top + step / 2f
    while (y < rect.bottom) {
        var x = rect.left + step / 2f
        while (x < rect.right) {
            drawCircle(color = color, radius = radius, center = Offset(x, y))
            x += step
        }
        y += step
    }
}

/** Stripes at 45 degrees, rising to the right or falling; [step] is their distance across. */
private fun DrawScope.drawStripes(rect: Rect, color: Color, step: Float, width: Float, rising: Boolean) {
    val diagonalStep = step * sqrt(2f)
    var x = rect.left - rect.height
    while (x < rect.right + rect.height) {
        val start = if (rising) Offset(x, rect.bottom) else Offset(x, rect.top)
        val end = if (rising) Offset(x + rect.height, rect.top) else Offset(x + rect.height, rect.bottom)
        drawLine(color = color, start = start, end = end, strokeWidth = width)
        x += diagonalStep
    }
}

/** A ridge with the wind coming over the crest and falling down the lee side, in a square of [sizePx]. */
fun DrawScope.drawFoehnIcon(topLeft: Offset, sizePx: Float, color: Color) {
    val stroke = Stroke(width = 1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    translate(topLeft.x, topLeft.y) {
        scale(sizePx / ICON_BOX, sizePx / ICON_BOX, pivot = Offset.Zero) {
            FOEHN_ICON_PATHS.forEach { drawPath(it, color = color, style = stroke) }
        }
    }
}

private const val ICON_BOX = 24f

// Built on first use: a path needs the graphics of the platform.
private val FOEHN_ICON_PATHS: List<Path> by lazy {
    listOf(
        "M2.5 20.5L9.5 9l3.2 4.6 2.3-2.6 6.5 9.5z",
        "M3 6.2h7.2c3.2 0 5.6 1.6 7.4 4.6",
        "M18.3 6.9l-.6 4.1-3.9-1.3",
    ).map { PathParser().parsePathString(it).toPath() }
}

@Preview(name = "Foehn strip", showBackground = true, widthDp = 400)
@Composable
private fun ForecastFoehnStripPreview() {
    CloudbasePredictorTheme {
        Column {
            listOf(ForecastFoehnPreviewData.risingDayHours, ForecastFoehnPreviewData.missingDayHours).forEach {
                ForecastFoehnStrip(
                    signals = it,
                    columnsForWidth = { _ -> it.keys.sorted().map(::listOf) },
                    strings = englishForecastFoehnStrings,
                    plotStart = 60.dp,
                    onClick = {},
                    modifier = Modifier.padding(vertical = 4.dp),
                    labels = ForecastFoehnPreviewData.foehn.stripLabels(englishForecastFoehnStrings)
                        .takeIf { _ -> it == ForecastFoehnPreviewData.risingDayHours }.orEmpty(),
                    labelLevel = ForecastFoehnPreviewData.foehn.selectedDayMark,
                    labelHours = ForecastFoehnPreviewData.foehn.selectedDayLevelHours,
                )
            }
        }
    }
}

@Preview(name = "Foehn strip, evening foehn", showBackground = true, widthDp = 360)
@Composable
private fun ForecastFoehnStripEveningPreview() {
    val foehn = ForecastFoehnPreviewData.eveningFoehnPresentation.foehn
    val hours = requireNotNull(foehn.selectedDayHours)
    CloudbasePredictorTheme {
        ForecastFoehnStrip(
            signals = hours,
            columnsForWidth = { _ -> hours.keys.sorted().map(::listOf) },
            strings = englishForecastFoehnStrings,
            plotStart = 44.dp,
            onClick = {},
            labels = foehn.stripLabels(englishForecastFoehnStrings),
            labelLevel = foehn.selectedDayMark,
            labelHours = foehn.selectedDayLevelHours,
        )
    }
}

@Preview(name = "Foehn strip dark", showBackground = true, backgroundColor = 0xFF0A2236, widthDp = 400)
@Composable
private fun ForecastFoehnStripDarkPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        ForecastFoehnStrip(
            signals = ForecastFoehnPreviewData.risingDayHours,
            columnsForWidth = { _ -> ForecastFoehnPreviewData.risingDayHours.keys.sorted().map(::listOf) },
            strings = englishForecastFoehnStrings,
            plotStart = 60.dp,
            onClick = {},
        )
    }
}
