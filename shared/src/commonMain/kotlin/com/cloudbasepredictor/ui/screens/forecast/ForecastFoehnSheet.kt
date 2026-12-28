@file:Suppress("FunctionNaming", "LongMethod", "MagicNumber", "TooManyFunctions")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.formatWholeDistance
import com.cloudbasepredictor.domain.foehn.FoehnProbability
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.domain.foehn.RidgeSide
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.screens.forecast.views.CanvasTextAnchor
import com.cloudbasepredictor.ui.screens.forecast.views.FoehnColors
import com.cloudbasepredictor.ui.screens.forecast.views.drawCanvasText
import com.cloudbasepredictor.ui.screens.forecast.views.drawFoehnFill
import com.cloudbasepredictor.ui.screens.forecast.views.drawFoehnIcon
import com.cloudbasepredictor.ui.screens.forecast.views.foehnColors
import com.cloudbasepredictor.ui.screens.forecast.views.measureCanvasText
import com.cloudbasepredictor.ui.screens.forecast.views.foehnRunsText
import com.cloudbasepredictor.ui.screens.forecast.views.foehnStripRuns
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** The foehn sheet over the forecast; nothing on a day without foehn data. */
@Composable
internal fun ForecastFoehnDialog(
    uiState: ForecastReadyUiState,
    strings: ForecastFoehnStrings,
    platform: ForecastScreenPlatform,
    onDismiss: () -> Unit,
) {
    val foehn = uiState.foehn ?: return
    platform.Sheet(onDismiss = onDismiss) {
        ForecastFoehnSheet(
            foehn = foehn,
            dayTitle = uiState.dayChips.getOrNull(uiState.selectedDayIndex)?.title,
            displayUnits = uiState.displayUnits,
            strings = strings,
        )
    }
}

/** The source of the estimate, a model and a service: names, not translated. */
private const val FOEHN_SOURCE = "ICON · open-meteo.com"

/**
 * The details behind the strip: the level of the selected day with its hours, the pressure difference of the next
 * days against the limits of the place, and what the estimate rests on.
 */
@Composable
internal fun ForecastFoehnSheet(
    foehn: ForecastFoehnUiModel,
    dayTitle: String?,
    displayUnits: DisplayUnits,
    strings: ForecastFoehnStrings,
    modifier: Modifier = Modifier,
) {
    val colors = foehnColors()
    val mark = foehn.selectedDayMark
    val hourColumns = foehn.selectedDayHours?.keys?.sorted()?.map(::listOf).orEmpty()
    // Without any value the reason stands in place of the hours, which all lack data.
    val runsText = if (foehn.isUnavailable) {
        strings.downloadFailed
    } else {
        foehn.selectedDayHours?.let { foehnRunsText(foehnStripRuns(hourColumns, it), hourColumns, strings) }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .testTag(ForecastTestTags.FOEHN_SHEET),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (mark == FoehnSignal.STRONG) colors.strong else colors.background),
            ) {
                Canvas(modifier = Modifier.size(40.dp)) {
                    if (mark != null && mark != FoehnSignal.STRONG) {
                        drawFoehnFill(mark, Rect(Offset.Zero, size), colors)
                    }
                    val iconSize = 24.dp.toPx()
                    drawFoehnIcon(
                        topLeft = Offset((size.width - iconSize) / 2f, (size.height - iconSize) / 2f),
                        sizePx = iconSize,
                        color = if (mark == FoehnSignal.STRONG) colors.onStrong else colors.onBackground,
                    )
                }
            }
            Column(modifier = Modifier.padding(start = 12.dp)) {
                Text(
                    text = strings.sheetTitle(foehn.side, mark),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                val day = listOfNotNull(dayTitle, runsText?.takeIf { it.isNotEmpty() }).joinToString(" · ")
                if (day.isNotEmpty()) {
                    Text(
                        text = day,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        foehn.selectedDayProbability?.let { FoehnProbabilityBars(it, mark, displayUnits, strings, colors) }
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = strings.pressureDifference,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${foehn.southPointName} − ${foehn.northPointName}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
            )
        }
        ForecastFoehnPressureChart(foehn = foehn, strings = strings, colors = colors)
        FoehnChartLegend(
            levels = chartLevels(foehn),
            hasMissingHours = foehn.days.any { day -> (0 until HOURS_PER_DAY).any { day.differencesHpa[it] == null } },
            strings = strings,
            colors = colors,
        )
        FoehnFact(strings.sideLabel, if (foehn.side == RidgeSide.NORTH) strings.sideNorth else strings.sideSouth)
        FoehnFact(strings.distanceLabel, formatWholeDistance(foehn.distanceKm, displayUnits))
        FoehnFact(strings.sourceLabel, FOEHN_SOURCE)
        if (foehn.isStale) FoehnNote(strings.staleNote)
        if (foehn.oftenMissesValley) FoehnNote(strings.valleyNote)
        FoehnNote(strings.notSafeNote)
    }
}

@Composable
private fun FoehnFact(label: String, value: String) {
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(text = value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
    }
}

/**
 * The numbers of the day as two bars of ten: on how many of 10 such days foehn came to the valley stations of the
 * zone, and dangerous foehn to the landing; at the top level the second bar says about half. The small print says
 * where they were counted.
 */
@Composable
private fun FoehnProbabilityBars(
    probability: FoehnProbability,
    mark: FoehnSignal?,
    displayUnits: DisplayUnits,
    strings: ForecastFoehnStrings,
    colors: FoehnColors,
) {
    Column(
        modifier = Modifier.testTag(ForecastTestTags.FOEHN_PROBABILITY),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FoehnTenthsBar(
            text = strings.valleyText(probability.foehnTenths),
            tenths = probability.foehnTenths,
            color = colors.of(mark?.takeIf { it.isLevel } ?: FoehnSignal.POSSIBLE),
            outline = colors.outline,
        )
        FoehnTenthsBar(
            text = strings.dangerText(probability.dangerTenths, probability.dangerAboutHalf, displayUnits),
            tenths = if (probability.dangerAboutHalf) HALF_OF_TEN else probability.dangerTenths,
            color = colors.strong,
            outline = colors.outline,
        )
        Text(
            text = strings.smallPrint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A line of text over ten segments, [tenths] of them filled. */
@Composable
private fun FoehnTenthsBar(text: String, tenths: Int, color: Color, outline: Color) {
    Column(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium)
        Canvas(modifier = Modifier.fillMaxWidth().height(10.dp)) {
            val gap = 3.dp.toPx()
            val width = (size.width - gap * (TEN - 1)) / TEN
            val corner = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())
            repeat(TEN) { index ->
                val topLeft = Offset(index * (width + gap), 0f)
                val segment = Size(width, size.height)
                if (index < tenths) {
                    drawRoundRect(color = color, topLeft = topLeft, size = segment, cornerRadius = corner)
                } else {
                    drawRoundRect(
                        color = outline,
                        topLeft = topLeft + Offset(0.5f, 0.5f),
                        size = Size(width - 1f, size.height - 1f),
                        cornerRadius = corner,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
        }
    }
}

private const val TEN = 10
private const val HALF_OF_TEN = 5

/** The levels with a band on any day of the chart, weakest first. */
internal fun chartLevels(foehn: ForecastFoehnUiModel): List<FoehnSignal> =
    foehn.days.flatMap { day -> levelBands(day).map { it.third } }.distinct().sortedBy { it.ordinal }

/**
 * The legend under the chart: the colour of each band, and the grey stripes of "no data". The names stand here and
 * not in the chart, where they would lie on the curve or on a day without the band.
 */
@Composable
private fun FoehnChartLegend(
    levels: List<FoehnSignal>,
    hasMissingHours: Boolean,
    strings: ForecastFoehnStrings,
    colors: FoehnColors,
) {
    if (levels.isEmpty() && !hasMissingHours) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        levels.forEach { level ->
            FoehnLegendItem(strings.level(level)) {
                drawRect(color = colors.of(level).copy(alpha = BAND_ALPHA * 2))
                drawRect(color = colors.of(level), style = Stroke(width = 1.dp.toPx()))
            }
        }
        if (hasMissingHours) {
            FoehnLegendItem(strings.noData) { drawFoehnFill(FoehnSignal.NO_DATA, Rect(Offset.Zero, size), colors) }
        }
    }
}

@Composable
private fun FoehnLegendItem(text: String, swatch: DrawScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(modifier = Modifier.size(width = 22.dp, height = 12.dp), onDraw = swatch)
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun FoehnNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * The difference south minus north over the days with levels. The bands of the levels lie on the side of the place:
 * above zero north of the ridge, below it south of the ridge. Hours without a value are hatched with "no data".
 */
@Composable
private fun ForecastFoehnPressureChart(
    foehn: ForecastFoehnUiModel,
    strings: ForecastFoehnStrings,
    colors: FoehnColors,
) {
    val textMeasurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    val style = remember(scheme, colors) {
        PressureChartStyle(
            colors = colors,
            grid = scheme.outlineVariant,
            zero = scheme.outline,
            line = scheme.onSurface,
            label = TextStyle(color = scheme.onSurfaceVariant, fontSize = 11.sp),
            day = TextStyle(color = scheme.onSurface, fontSize = 11.sp),
            word = TextStyle(color = scheme.onSurface, fontSize = 10.sp),
            noData = TextStyle(color = scheme.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Bold),
        )
    }
    val description = remember(foehn, strings) { pressureChartDescription(foehn, strings) }
    val sign = if (foehn.side == RidgeSide.NORTH) 1.0 else -1.0
    val range = remember(foehn) {
        val strongest = foehn.days.mapNotNull { it.strongHpa ?: it.likelyHpa ?: it.possibleHpa }.maxOrNull()
        foehnChartRange(
            foehn.days.flatMap { it.differencesHpa.values.filterNotNull() },
            (strongest ?: DEFAULT_TOP_LIMIT_HPA) * sign,
        )
    }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(214.dp)
            .semantics { contentDescription = description },
    ) {
        // A row above and below the plot holds the names of the halves, clear of the curve and the hatch.
        val nameRow = textMeasurer.measureCanvasText(strings.southFoehn, style.word).size.height + 4.dp.toPx()
        val plot = PressurePlot(
            area = Rect(32.dp.toPx(), nameRow, size.width, size.height - 20.dp.toPx() - nameRow),
            range = range,
            slots = max(1, foehn.days.size * HOURS_PER_DAY),
        )
        drawLevelBands(foehn, sign, plot, strings, textMeasurer, style)
        drawPressureGrid(plot, textMeasurer, style)
        drawDayLabels(foehn, plot, textMeasurer, style)
        drawMissingHours(foehn, plot, strings, textMeasurer, style)
        drawPressureCurve(foehn, plot, style)
        drawHalfNames(plot, strings, textMeasurer, style)
    }
}

private class PressureChartStyle(
    val colors: FoehnColors,
    val grid: Color,
    val zero: Color,
    val line: Color,
    val label: TextStyle,
    val day: TextStyle,
    val word: TextStyle,
    val noData: TextStyle,
)

/** The plot [area] of the chart: [range] in hPa from bottom to top, [slots] hours from left to right. */
private class PressurePlot(val area: Rect, val range: Pair<Double, Double>, val slots: Int) {
    fun y(value: Double): Float =
        (area.bottom - (value - range.first) / (range.second - range.first) * area.height).toFloat()

    fun x(slot: Double): Float = (area.left + slot / slots * area.width).toFloat()
}

/**
 * Bands of the levels towards the place, day by day: the limits can change with the month and the day. The legend
 * under the chart names them.
 */
private fun DrawScope.drawLevelBands(
    foehn: ForecastFoehnUiModel,
    sign: Double,
    plot: PressurePlot,
    strings: ForecastFoehnStrings,
    textMeasurer: TextMeasurer,
    style: PressureChartStyle,
) {
    val (low, high) = plot.range
    foehn.days.forEachIndexed { index, day ->
        val left = plot.x(index * HOURS_PER_DAY.toDouble())
        val right = plot.x((index + 1) * HOURS_PER_DAY.toDouble())
        levelBands(day).forEach { (from, to, level) ->
            val a = plot.y((from * sign).coerceIn(low, high))
            val b = plot.y((to * sign).coerceIn(low, high))
            if (a == b) return@forEach
            drawRect(
                color = style.colors.of(level).copy(alpha = BAND_ALPHA),
                topLeft = Offset(left, min(a, b)),
                size = Size(right - left, abs(a - b)),
            )
        }
    }
}

/**
 * The bands from the lower limit of each level to the limit of the next level that has one, hPa towards the place.
 * A level without a limit has no band.
 */
internal fun levelBands(day: ForecastFoehnDay): List<Triple<Double, Double, FoehnSignal>> {
    val limits = listOf(
        day.possibleHpa to FoehnSignal.POSSIBLE,
        day.likelyHpa to FoehnSignal.LIKELY,
        day.strongHpa to FoehnSignal.STRONG,
    ).mapNotNull { (limit, level) -> limit?.let { it to level } }
    return limits.mapIndexed { index, (from, level) ->
        Triple(from, limits.getOrNull(index + 1)?.first ?: Double.MAX_VALUE, level)
    }
}

/** Grid lines every 4 hPa with their values; zero stronger. */
private fun DrawScope.drawPressureGrid(plot: PressurePlot, textMeasurer: TextMeasurer, style: PressureChartStyle) {
    var tick = ceil(plot.range.first / GRID_STEP_HPA) * GRID_STEP_HPA
    while (tick <= plot.range.second) {
        val ty = plot.y(tick)
        val isZero = tick == 0.0
        drawLine(
            color = if (isZero) style.zero else style.grid,
            start = Offset(plot.area.left, ty),
            end = Offset(plot.area.right, ty),
            strokeWidth = (if (isZero) 1.2 else 0.8).dp.toPx(),
        )
        drawCanvasText(
            textMeasurer = textMeasurer,
            text = if (tick > 0) "+${tick.toInt()}" else "${tick.toInt()}",
            x = plot.area.left - 6.dp.toPx(),
            baselineY = ty + 4.dp.toPx(),
            style = style.label,
            anchor = CanvasTextAnchor.END,
        )
        tick += GRID_STEP_HPA
    }
}

/**
 * The names of the halves at the right end, as on the public foehn charts: south foehn with an arrow up over the
 * plot, north foehn with an arrow down under it, each in its own row outside the plot.
 */
private fun DrawScope.drawHalfNames(
    plot: PressurePlot,
    strings: ForecastFoehnStrings,
    textMeasurer: TextMeasurer,
    style: PressureChartStyle,
) {
    val gap = 4.dp.toPx()
    listOf(true to strings.southFoehn, false to strings.northFoehn).forEach { (up, name) ->
        val layout = textMeasurer.measureCanvasText(name, style.word)
        val arrow = layout.size.height * 0.7f
        // Above the plot for the upper half, below it for the lower half, at the right end.
        val top = if (up) plot.area.top - layout.size.height - gap / 2f else plot.area.bottom + gap / 2f
        val textRight = plot.area.right - arrow - gap
        drawCanvasText(textMeasurer, name, textRight, top + layout.firstBaseline, style.word, CanvasTextAnchor.END)
        drawHalfArrow(Offset(plot.area.right - arrow / 2f, top + layout.size.height / 2f), arrow, up, style.line)
    }
}

/** A small arrow of [length] centred on [center], up or down. */
private fun DrawScope.drawHalfArrow(center: Offset, length: Float, up: Boolean, color: Color) {
    val sign = if (up) -1f else 1f
    val tip = Offset(center.x, center.y + sign * length / 2f)
    val tail = Offset(center.x, center.y - sign * length / 2f)
    val stroke = 1.4.dp.toPx()
    drawLine(color, tail, tip, strokeWidth = stroke, cap = StrokeCap.Round)
    val wing = length * 0.4f
    drawLine(color, tip, Offset(tip.x - wing, tip.y - sign * wing), strokeWidth = stroke, cap = StrokeCap.Round)
    drawLine(color, tip, Offset(tip.x + wing, tip.y - sign * wing), strokeWidth = stroke, cap = StrokeCap.Round)
}

/** A line before each day and its name below; today in bold. */
private fun DrawScope.drawDayLabels(
    foehn: ForecastFoehnUiModel,
    plot: PressurePlot,
    textMeasurer: TextMeasurer,
    style: PressureChartStyle,
) {
    foehn.days.forEachIndexed { index, day ->
        val dx = plot.x(index * HOURS_PER_DAY.toDouble())
        drawLine(style.grid, Offset(dx, plot.area.top), Offset(dx, plot.area.bottom), strokeWidth = 0.8.dp.toPx())
        drawCanvasText(
            textMeasurer = textMeasurer,
            text = day.label,
            x = plot.x((index + 0.5) * HOURS_PER_DAY),
            baselineY = size.height - 5.dp.toPx(),
            style = if (index == 0) style.day.copy(fontWeight = FontWeight.Bold) else style.day,
            anchor = CanvasTextAnchor.CENTER,
        )
    }
}

/**
 * Hours without a value, hatched; a run says "no data" where the word fits and "?" where it does not, as the marks
 * of the days do. The legend under the chart names the hatch.
 */
private fun DrawScope.drawMissingHours(
    foehn: ForecastFoehnUiModel,
    plot: PressurePlot,
    strings: ForecastFoehnStrings,
    textMeasurer: TextMeasurer,
    style: PressureChartStyle,
) {
    val colors = style.colors.copy(background = style.colors.background.copy(alpha = 0.6f))
    missingSlotRuns(foehn).forEach { (first, count) ->
        val rect = Rect(plot.x(first.toDouble()), plot.area.top, plot.x((first + count).toDouble()), plot.area.bottom)
        drawFoehnFill(FoehnSignal.NO_DATA, rect, colors)
        val word = noDataLabel(strings.noData, rect.width, count, textMeasurer, style)
        if (word != null) {
            drawCanvasText(
                textMeasurer = textMeasurer,
                text = word,
                x = rect.center.x,
                baselineY = plot.y(0.0) - 6.dp.toPx(),
                style = style.noData,
                anchor = CanvasTextAnchor.CENTER,
            )
        }
    }
}

private fun DrawScope.noDataLabel(
    word: String,
    width: Float,
    hours: Int,
    textMeasurer: TextMeasurer,
    style: PressureChartStyle,
): String? {
    val margin = 4.dp.toPx()
    return when {
        hours >= NO_DATA_LABEL_MIN_HOURS &&
            textMeasurer.measureCanvasText(word, style.noData).size.width + margin <= width -> word
        textMeasurer.measureCanvasText(NO_DATA_SHORT, style.noData).size.width + margin <= width -> NO_DATA_SHORT
        else -> null
    }
}

/** The curve of the difference, broken where values are missing. */
private fun DrawScope.drawPressureCurve(foehn: ForecastFoehnUiModel, plot: PressurePlot, style: PressureChartStyle) {
    val path = Path()
    var drawing = false
    foehn.days.forEachIndexed { index, day ->
        for (hour in 0 until HOURS_PER_DAY) {
            val value = day.differencesHpa[hour]
            if (value == null) {
                drawing = false
                continue
            }
            val px = plot.x(index * HOURS_PER_DAY + hour + 0.5)
            val py = plot.y(value.coerceIn(plot.range.first, plot.range.second))
            if (drawing) path.lineTo(px, py) else path.moveTo(px, py)
            drawing = true
        }
    }
    drawPath(
        path = path,
        color = style.line,
        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

/** The lowest and highest difference shown, hPa: the values and the strong limit, rounded out to the grid. */
internal fun foehnChartRange(values: List<Double>, strongTowardsPlace: Double): Pair<Double, Double> {
    val low = min(values.minOrNull() ?: 0.0, min(strongTowardsPlace, 0.0) - 2)
    val high = max(values.maxOrNull() ?: 0.0, max(strongTowardsPlace, 0.0) + 2)
    return floor(low / GRID_STEP_HPA) * GRID_STEP_HPA to ceil(high / GRID_STEP_HPA) * GRID_STEP_HPA
}

/** Runs of hours, counted from the first hour of the first day, that have no value. */
private fun missingSlotRuns(foehn: ForecastFoehnUiModel): List<Pair<Int, Int>> {
    val missing = foehn.days.flatMapIndexed { index, day ->
        (0 until HOURS_PER_DAY).filter { day.differencesHpa[it] == null }.map { index * HOURS_PER_DAY + it }
    }
    val runs = mutableListOf<Pair<Int, Int>>()
    missing.forEach { slot ->
        val last = runs.lastOrNull()
        if (last != null && last.first + last.second == slot) {
            runs[runs.lastIndex] = last.first to last.second + 1
        } else {
            runs += slot to 1
        }
    }
    return runs
}

private fun pressureChartDescription(foehn: ForecastFoehnUiModel, strings: ForecastFoehnStrings): String =
    if (foehn.isUnavailable) {
        "${strings.pressureDifference}: ${strings.noFoehnData}. ${strings.downloadFailed}"
    } else {
        pressureDaysDescription(foehn, strings)
    }

private fun pressureDaysDescription(foehn: ForecastFoehnUiModel, strings: ForecastFoehnStrings): String =
    foehn.days.joinToString(". ", prefix = "${strings.pressureDifference}: ") { day ->
        val values = day.differencesHpa.values.filterNotNull()
        if (values.isEmpty()) {
            "${day.label} ${strings.noData}"
        } else {
            "${day.label} ${formatHpa(values.min())} … ${formatHpa(values.max())}"
        }
    }

private fun formatHpa(value: Double): String {
    val tenths = kotlin.math.round(value * 10).toInt()
    val sign = if (tenths < 0) "−" else "+"
    val absolute = kotlin.math.abs(tenths)
    return "$sign${absolute / 10}.${absolute % 10}"
}

private const val HOURS_PER_DAY = 24
private const val BAND_ALPHA = 0.16f
private const val GRID_STEP_HPA = 4.0

/** The chart reaches at least this far towards the place when the days have no limit at all. */
private const val DEFAULT_TOP_LIMIT_HPA = 4.0
private const val NO_DATA_LABEL_MIN_HOURS = 6

/** Missing values where "no data" does not fit, as on the marks of the days; a sign, not translated. */
private const val NO_DATA_SHORT = "?"

/** The foehn part of the help of the thermic and the wind chart, only at places of the region. */
@Composable
internal fun ForecastFoehnHelp(
    foehn: ForecastFoehnUiModel,
    displayUnits: DisplayUnits,
    strings: ForecastFoehnStrings,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = strings.title, style = MaterialTheme.typography.titleSmall)
        Text(text = strings.helpStrip, style = MaterialTheme.typography.bodyMedium)
        Text(text = strings.helpThermals, style = MaterialTheme.typography.bodyMedium)
        Text(text = strings.helpDays, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = strings.ruleText(foehn.southPointName, foehn.northPointName, displayUnits),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (foehn.side == RidgeSide.NORTH) Text(text = strings.helpAloft, style = MaterialTheme.typography.bodyMedium)
        if (foehn.oftenMissesValley) Text(text = strings.valleyNote, style = MaterialTheme.typography.bodyMedium)
    }
}

@Preview(name = "Foehn sheet after a failed download", showBackground = true, widthDp = 360)
@Composable
private fun ForecastFoehnSheetUnavailablePreview() {
    CloudbasePredictorTheme {
        ForecastFoehnSheet(
            foehn = ForecastFoehnPreviewData.unavailable,
            dayTitle = ForecastFoehnPreviewData.dayChips.first().title,
            displayUnits = ForecastFoehnPreviewData.displayUnits,
            strings = englishForecastFoehnStrings,
        )
    }
}

@Preview(name = "Foehn sheet", showBackground = true, widthDp = 400)
@Composable
private fun ForecastFoehnSheetPreview() {
    CloudbasePredictorTheme {
        ForecastFoehnSheet(
            foehn = ForecastFoehnPreviewData.foehn,
            dayTitle = ForecastFoehnPreviewData.dayChips.first().title,
            displayUnits = ForecastFoehnPreviewData.displayUnits,
            strings = englishForecastFoehnStrings,
        )
    }
}

@Preview(name = "Foehn sheet dark", showBackground = true, backgroundColor = 0xFF0A2236, widthDp = 400)
@Composable
private fun ForecastFoehnSheetDarkPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        ForecastFoehnSheet(
            foehn = ForecastFoehnPreviewData.foehn,
            dayTitle = ForecastFoehnPreviewData.dayChips.first().title,
            displayUnits = ForecastFoehnPreviewData.displayUnits,
            strings = englishForecastFoehnStrings,
        )
    }
}

@Preview(name = "Foehn sheet, north foehn in South Tyrol", showBackground = true, widthDp = 400)
@Composable
private fun ForecastFoehnSheetSouthTyrolPreview() {
    CloudbasePredictorTheme {
        ForecastFoehnSheet(
            foehn = ForecastFoehnPreviewData.southTyrolFoehn,
            dayTitle = ForecastFoehnPreviewData.dayChips[ForecastFoehnPreviewData.NORTH_FOEHN_DAY].title,
            displayUnits = ForecastFoehnPreviewData.displayUnits,
            strings = englishForecastFoehnStrings,
        )
    }
}

@Preview(name = "Foehn sheet, far north without numbers", showBackground = true, widthDp = 400)
@Composable
private fun ForecastFoehnSheetFarNorthPreview() {
    CloudbasePredictorTheme {
        ForecastFoehnSheet(
            foehn = ForecastFoehnPreviewData.farNorthFoehn,
            dayTitle = ForecastFoehnPreviewData.dayChips.first().title,
            displayUnits = ForecastFoehnPreviewData.displayUnits,
            strings = englishForecastFoehnStrings,
        )
    }
}

@Preview(name = "Foehn help, South Tyrol", showBackground = true, widthDp = 400)
@Composable
private fun ForecastFoehnHelpSouthTyrolPreview() {
    CloudbasePredictorTheme {
        ForecastFoehnHelp(
            foehn = ForecastFoehnPreviewData.southTyrolFoehn,
            displayUnits = ForecastFoehnPreviewData.displayUnits,
            strings = englishForecastFoehnStrings,
        )
    }
}

@Preview(name = "Foehn help", showBackground = true, widthDp = 400)
@Composable
private fun ForecastFoehnHelpPreview() {
    CloudbasePredictorTheme {
        ForecastFoehnHelp(
            foehn = ForecastFoehnPreviewData.foehn,
            displayUnits = ForecastFoehnPreviewData.aviationUnits,
            strings = englishForecastFoehnStrings,
        )
    }
}
