@file:Suppress(
    "ComplexCondition",
    "CyclomaticComplexMethod",
    "FunctionNaming",
    "LongMethod",
    "MagicNumber",
    "MaxLineLength",
    "ReturnCount",
    "TooManyFunctions",
)

package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.altitudeAxisUnitLabel
import com.cloudbasepredictor.data.units.formatAltitudeAxisValue
import com.cloudbasepredictor.data.units.formatAltitudeKm
import com.cloudbasepredictor.data.units.formatAltitudeMeters
import com.cloudbasepredictor.data.units.formatVerticalSpeedRange
import com.cloudbasepredictor.domain.forecast.ThermalForecastConfidence
import com.cloudbasepredictor.domain.forecast.ThermalLimitingReason
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.ui.screens.forecast.stripLabels
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastFoehnStrings
import com.cloudbasepredictor.ui.screens.forecast.englishForecastFoehnStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.THERMIC_CURSOR_PANEL
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.THERMIC_RENDERER_DESCRIPTION
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.THERMIC_VIEW
import com.cloudbasepredictor.ui.screens.forecast.ThermicForecastChartUiModel
import com.cloudbasepredictor.ui.screens.forecast.aggregatedForDisplay
import com.cloudbasepredictor.ui.screens.forecast.thermicStrengthColor
import com.cloudbasepredictor.ui.screens.forecast.visibleSegment
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import androidx.compose.ui.tooling.preview.Preview

@Composable
fun ThermicForecastView(
    uiState: ForecastReadyUiState,
    strings: ForecastChartStrings,
    noThermalsMessage: String,
    modifier: Modifier = Modifier,
    description: String = THERMIC_RENDERER_DESCRIPTION,
    onVisibleTopAltitudeChange: (Float) -> Unit = {},
    overlayBackHandler: ForecastOverlayBackHandler = ignoreForecastOverlayBack,
    foehnStrings: ForecastFoehnStrings = englishForecastFoehnStrings,
    onOpenFoehn: () -> Unit = {},
    /** What a tap on the mark of missing terrain does, for screen readers. */
    openHelp: String? = null,
    onOpenHelp: () -> Unit = {},
) {
    val foehnHours = uiState.foehn?.selectedDayHours
    ForecastChartCard(
        modifier = modifier.testTag(THERMIC_VIEW),
    ) { chartModifier ->
        Box(
            modifier = chartModifier.background(MaterialTheme.colorScheme.surface),
        ) {
            ThermicForecastGrid(
                chart = uiState.thermicChart,
                strings = strings,
                visibleTopAltitudeKm = uiState.chartViewport.visibleTopAltitudeKm,
                elevationKm = uiState.elevationKm,
                displayUnits = uiState.displayUnits,
                onVisibleTopAltitudeChange = onVisibleTopAltitudeChange,
                overlayBackHandler = overlayBackHandler,
                description = description,
                foehnHours = foehnHours,
                terrainMark = strings.withoutTerrain.takeIf { uiState.lacksTerrainInThermals },
                modifier = Modifier.fillMaxSize(),
            ) {
                foehnHours?.let { hours ->
                    ForecastFoehnStrip(
                        signals = hours,
                        columnsForWidth = { plotWidth -> thermicFoehnColumns(uiState.thermicChart, plotWidth) },
                        strings = foehnStrings,
                        plotStart = THERMIC_AXIS_WIDTH,
                        onClick = onOpenFoehn,
                        // All the extra touch height lies over the time axis: the plot keeps its taps and drags.
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(bottom = THERMIC_BOTTOM_AXIS_HEIGHT - FOEHN_STRIP_TOUCH_EXTRA),
                        touchBelow = FOEHN_STRIP_TOUCH_EXTRA,
                        labels = uiState.foehn?.stripLabels(foehnStrings).orEmpty(),
                        labelLevel = uiState.foehn?.selectedDayMark,
                        labelHours = uiState.foehn?.selectedDayLevelHours,
                    )
                }
            }
            if (uiState.lacksTerrainInThermals) {
                // Over the foehn strip, whose touch area reaches into the corner.
                TerrainMarkButton(
                    description = strings.calculatedWithoutTerrain,
                    openHelp = openHelp,
                    onClick = onOpenHelp,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
            if (uiState.thermicChart.isDataMissing) {
                ForecastInformationView(message = strings.dataMissing, isOnHatching = true)
            } else if (uiState.thermicChart.cells.isEmpty()) {
                ForecastInformationView(
                    message = noThermalsMessage,
                )
            }
        }
    }
}

@Composable
private fun ThermicForecastGrid(
    chart: ThermicForecastChartUiModel,
    strings: ForecastChartStrings,
    visibleTopAltitudeKm: Float,
    elevationKm: Float,
    displayUnits: DisplayUnits,
    onVisibleTopAltitudeChange: (Float) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    overlayBackHandler: ForecastOverlayBackHandler,
    foehnHours: Map<Int, FoehnSignal>? = null,
    /** Stands in the corner under the altitude axis; null for none. */
    terrainMark: String? = null,
    /** Lies over the chart and under the values of the cursor, which need its place in a low window. */
    foehnStrip: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val axisLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridBackgroundColor = lerp(
        start = MaterialTheme.colorScheme.surface,
        stop = MaterialTheme.colorScheme.onSurface,
        fraction = 0.035f,
    )
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val cloudColors = thermicCloudColors(halo = gridBackgroundColor)
    val missingDataColors = MaterialTheme.colorScheme.missingDataColors()
    val axisWidthPx = with(density) { THERMIC_AXIS_WIDTH.toPx() }
    // The foehn strip lies between the plot and the time axis, only on a day that has one.
    val foehnStripHeightPx = if (foehnHours == null) 0f else with(density) { FOEHN_STRIP_HEIGHT.toPx() }
    val foehnColors = foehnColors()
    val bottomAxisHeightPx = with(density) { THERMIC_BOTTOM_AXIS_HEIGHT.toPx() } + foehnStripHeightPx

    val textMeasurer = rememberTextMeasurer(cacheSize = CHART_TEXT_CACHE_SIZE)
    val axisLabelStyle = remember(axisLabelColor) {
        TextStyle(
            color = axisLabelColor,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
    val hourLabelStyle = remember(axisLabelColor) {
        TextStyle(
            color = axisLabelColor,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
    val unitLabelStyle = remember(axisLabelColor) {
        TextStyle(
            color = axisLabelColor,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
    val terrainMarkStyle = terrainMarkStyle()
    var chartSize by remember { mutableStateOf(IntSize.Zero) }
    var cursor by remember { mutableStateOf<ChartCursor?>(null) }
    var cursorPanelSize by remember { mutableStateOf(IntSize.Zero) }

    // Back dismisses the tap overlay (crosshair + info panel) first, before navigating away.
    overlayBackHandler(cursor != null) {
        cursor = null
    }
    val crosshairPos = cursor?.on(chartSize.toSize(), axisWidthPx, bottomAxisHeightPx) { share, oldWidth, width ->
        thermicCursorShare(share, chart.timeSlots.size, oldWidth, width)
    }
    val latestVisibleTopAltitudeKm = rememberUpdatedState(visibleTopAltitudeKm)
    val cursorInfo = remember(
        crosshairPos,
        chartSize,
        chart,
        strings,
        visibleTopAltitudeKm,
        elevationKm,
        displayUnits,
        axisWidthPx,
        bottomAxisHeightPx,
    ) {
        buildThermicCursorInfo(
            position = crosshairPos,
            chartSize = chartSize,
            chart = chart,
            strings = strings,
            visibleTopAltitudeKm = visibleTopAltitudeKm,
            elevationKm = elevationKm,
            displayUnits = displayUnits,
            axisWidthPx = axisWidthPx,
            bottomAxisHeightPx = bottomAxisHeightPx,
        )
    }

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        // The foehn strip on the chart has consumed its own.
                        val down = awaitFirstDown()
                        cursor = ChartCursor(down.position, size)
                        do {
                            val event = awaitPointerEvent()
                            val primary = event.changes.firstOrNull() ?: break
                            if (primary.pressed && event.changes.size == 1) {
                                cursor = ChartCursor(primary.position, size)
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
            }
            .pointerInput(Unit) {
                detectForecastZoomGestures(
                    currentTopAltitudeKm = { latestVisibleTopAltitudeKm.value },
                    onVisibleTopAltitudeChange = onVisibleTopAltitudeChange,
                )
            },
    ) {
        ChartCanvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { chartSize = it }
                .semantics { contentDescription = description },
        ) {
            if (chart.timeSlots.isEmpty()) {
                return@ChartCanvas
            }

            val axisWidth = axisWidthPx
            val outerHorizontalPadding = 0f
            val axisToPlotSpacing = 0f
            val bottomAxisHeight = bottomAxisHeightPx
            val plotCornerRadius = 0f
            val tileInset = with(density) { 1.dp.toPx() }

            val plotLeft = outerHorizontalPadding + axisWidth + axisToPlotSpacing
            val plotTop = outerHorizontalPadding
            val plotRight = size.width - outerHorizontalPadding
            val plotBottom = size.height - bottomAxisHeight
            val plotWidth = plotRight - plotLeft
            val plotHeight = plotBottom - plotTop

            val effectiveTopAltitudeKm = max(
                elevationKm + visibleTopAltitudeKm,
                elevationKm + MIN_VISIBLE_ALTITUDE_RANGE_KM,
            )
            val majorAltitudeTicks = buildAltitudeAxisTicks(
                minAltitudeKm = elevationKm,
                maxAltitudeKm = effectiveTopAltitudeKm,
                stepKm = thermicMajorAltitudeStepKm(effectiveTopAltitudeKm - elevationKm),
            )
            val minorAltitudeTicks = buildAltitudeAxisTicks(
                minAltitudeKm = elevationKm,
                maxAltitudeKm = effectiveTopAltitudeKm,
                stepKm = 0.25f,
            )

            if (plotWidth <= 0f || plotHeight <= 0f) {
                return@ChartCanvas
            }

            val displayChart = chart.aggregatedForDisplay(
                timeBucketSlotCount = resolveTimeBucketSlotCount(
                    plotWidth = plotWidth,
                    rawTimeSlotCount = chart.timeSlots.size,
                ),
                altitudeBucketStepKm = resolveAltitudeBucketStepKm(
                    plotHeight = plotHeight,
                    visibleTopAltitudeKm = effectiveTopAltitudeKm,
                    rawAltitudeStepKm = THERMIC_DATA_ALTITUDE_STEP_KM,
                ),
            )
            if (displayChart.timeSlots.isEmpty()) {
                return@ChartCanvas
            }

            drawRoundRect(
                color = gridBackgroundColor,
                topLeft = Offset(outerHorizontalPadding, plotTop),
                size = Size(axisWidth, plotHeight),
                cornerRadius = CornerRadius(plotCornerRadius, plotCornerRadius),
            )
            drawRoundRect(
                color = gridBackgroundColor,
                topLeft = Offset(plotLeft, plotTop),
                size = Size(plotWidth, plotHeight),
                cornerRadius = CornerRadius(plotCornerRadius, plotCornerRadius),
            )

            val columnWidth = plotWidth / displayChart.timeSlots.size
            val geometry = ThermicChartGeometry(
                plotLeft = plotLeft,
                plotTop = plotTop,
                plotRight = plotRight,
                plotBottom = plotBottom,
                columnWidth = columnWidth,
                minAltitudeKm = elevationKm,
                maxAltitudeKm = effectiveTopAltitudeKm,
            )
            val missingSlots = thermicMissingSlots(chart, plotWidth)
            missingSlots.forEachIndexed { index, columnSlots ->
                if (columnSlots.isNotEmpty()) {
                    val left = plotLeft + index * columnWidth
                    drawMissingData(Rect(left, plotTop, left + columnWidth, plotBottom), plotLeft, missingDataColors)
                }
            }
            val timeIndexLookup = displayChart.timeSlots.withIndex().associate { (index, minute) ->
                minute to index
            }

            minorAltitudeTicks.forEach { altitudeKm ->
                val y = altitudeToY(
                    altitudeKm = altitudeKm,
                    minAltitudeKm = elevationKm,
                    maxAltitudeKm = effectiveTopAltitudeKm,
                    plotTop = plotTop,
                    plotBottom = plotBottom,
                )
                drawLine(
                    color = outlineColor.copy(alpha = 0.15f),
                    start = Offset(plotLeft, y),
                    end = Offset(plotRight, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            displayChart.timeSlots.forEachIndexed { index, startMinute ->
                val x = plotLeft + (index * columnWidth)
                val boundaryAlpha = if (startMinute % THERMIC_MAJOR_TIME_STEP_MINUTES == 0) 0.42f else 0.18f

                drawLine(
                    color = outlineColor.copy(alpha = boundaryAlpha),
                    start = Offset(x, plotTop),
                    end = Offset(x, plotBottom),
                    strokeWidth = 1.dp.toPx(),
                )

                drawLine(
                    color = outlineColor.copy(alpha = 0.12f),
                    start = Offset(x + (columnWidth / 2f), plotTop),
                    end = Offset(x + (columnWidth / 2f), plotBottom),
                    strokeWidth = 1.dp.toPx(),
                )

                drawLine(
                    color = outlineColor.copy(alpha = 0.4f),
                    start = Offset(x + (columnWidth / 2f), plotBottom + foehnStripHeightPx + 4.dp.toPx()),
                    end = Offset(x + (columnWidth / 2f), plotBottom + foehnStripHeightPx + 10.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            val diagnosticsBySlot = displayChart.slotDiagnostics
                .associateBy { it.startMinuteOfDayLocal }

            // Build cloud altitude lookup per time slot for clipping cells at cloud base.
            val cloudAltitudeBySlot = diagnosticsBySlot
                .mapNotNull { (minute, diag) -> diag.cloudBaseKm?.let { minute to it } }
                .toMap()
                .ifEmpty {
                    displayChart.cloudMarkers
                        .groupBy { it.startMinuteOfDayLocal }
                        .mapValues { (_, markers) -> markers.minOf { it.altitudeKm } }
                }

            val pressureLevelDash = PathEffect.dashPathEffect(floatArrayOf(2f, 6f))
            displayChart.pressureLevelAltitudesKm
                .distinctBy { (it * 1000f).toInt() }
                .filter { it in elevationKm..effectiveTopAltitudeKm }
                .forEach { altitudeKm ->
                    val y = altitudeToY(
                        altitudeKm = altitudeKm,
                        minAltitudeKm = elevationKm,
                        maxAltitudeKm = effectiveTopAltitudeKm,
                        plotTop = plotTop,
                        plotBottom = plotBottom,
                    )
                    drawLine(
                        color = outlineColor.copy(alpha = 0.28f),
                        start = Offset(plotLeft, y),
                        end = Offset(plotRight, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = pressureLevelDash,
                    )
                    drawLine(
                        color = outlineColor.copy(alpha = 0.5f),
                        start = Offset(plotLeft - 7.dp.toPx(), y),
                        end = Offset(plotLeft, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

            displayChart.timeSlots.forEachIndexed { index, minute ->
                val diag = diagnosticsBySlot[minute] ?: return@forEachIndexed
                val columnLeft = plotLeft + (index * columnWidth)
                val bandLeft = columnLeft + tileInset
                val bandRight = columnLeft + columnWidth - tileInset

                val rangeLowKm = diag.topLowKm.coerceIn(elevationKm, effectiveTopAltitudeKm)
                val rangeHighKm = diag.topHighKm.coerceIn(elevationKm, effectiveTopAltitudeKm)
                if (rangeHighKm > rangeLowKm + ALTITUDE_EPSILON) {
                    val rangeTopY = altitudeToY(rangeHighKm, elevationKm, effectiveTopAltitudeKm, plotTop, plotBottom)
                    val rangeBottomY = altitudeToY(rangeLowKm, elevationKm, effectiveTopAltitudeKm, plotTop, plotBottom)
                    drawThermalTopRange(left = bandLeft, top = rangeTopY, right = bandRight, bottom = rangeBottomY)
                }
            }

            // The top of the drawn thermals of each column, for the foehn hatch.
            val thermalTops = arrayOfNulls<Float>(displayChart.timeSlots.size)
            displayChart.cells.forEach { cell ->
                val timeIndex = timeIndexLookup[cell.startMinuteOfDayLocal] ?: return@forEach
                val cloudAlt = cloudAltitudeBySlot[cell.startMinuteOfDayLocal]
                val visibleSegment = cell.visibleSegment(
                    minAltitudeKm = elevationKm,
                    maxAltitudeKm = effectiveTopAltitudeKm,
                    cloudBaseKm = cloudAlt,
                ) ?: return@forEach

                val topY = altitudeToY(
                    altitudeKm = visibleSegment.endAltitudeKm,
                    minAltitudeKm = elevationKm,
                    maxAltitudeKm = effectiveTopAltitudeKm,
                    plotTop = plotTop,
                    plotBottom = plotBottom,
                )
                val bottomY = altitudeToY(
                    altitudeKm = visibleSegment.startAltitudeKm,
                    minAltitudeKm = elevationKm,
                    maxAltitudeKm = effectiveTopAltitudeKm,
                    plotTop = plotTop,
                    plotBottom = plotBottom,
                )
                val cellHeight = bottomY - topY

                if (cellHeight <= tileInset * 2f) {
                    return@forEach
                }
                thermalTops[timeIndex] = min(thermalTops[timeIndex] ?: topY, topY)

                drawRoundRect(
                    color = thermicStrengthColor(cell.strengthMps),
                    topLeft = Offset(
                        x = plotLeft + (timeIndex * columnWidth) + tileInset,
                        y = topY + tileInset,
                    ),
                    size = Size(
                        width = columnWidth - (tileInset * 2f),
                        height = cellHeight - (tileInset * 2f),
                    ),
                    cornerRadius = CornerRadius(tileInset * 2f, tileInset * 2f),
                )
            }

            majorAltitudeTicks.forEach { altitudeKm ->
                val y = altitudeToY(
                    altitudeKm = altitudeKm,
                    minAltitudeKm = elevationKm,
                    maxAltitudeKm = effectiveTopAltitudeKm,
                    plotTop = plotTop,
                    plotBottom = plotBottom,
                )

                drawLine(
                    color = outlineColor.copy(alpha = 0.34f),
                    start = Offset(outerHorizontalPadding, y),
                    end = Offset(plotRight, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            drawLine(
                color = outlineColor.copy(alpha = 0.35f),
                start = Offset(plotRight, plotTop),
                end = Offset(plotRight, plotBottom),
                strokeWidth = 1.dp.toPx(),
            )

            drawRoundRect(
                color = outlineColor.copy(alpha = 0.4f),
                topLeft = Offset(plotLeft, plotTop),
                size = Size(plotWidth, plotHeight),
                cornerRadius = CornerRadius(plotCornerRadius, plotCornerRadius),
                style = Stroke(width = 1.dp.toPx()),
            )

            // ── Cumulus over the cells and the grid, under the top line ──────
            drawThermicClouds(
                shapes = buildThermicCloudShapes(
                    diagnostics = displayChart.timeSlots.map(diagnosticsBySlot::get),
                    geometry = geometry,
                    metrics = thermicCloudMetrics(),
                ),
                geometry = geometry,
                colors = cloudColors,
            )

            foehnHours?.let { hours ->
                drawFoehnThermalHatch(
                    columns = thermicFoehnColumns(chart, plotWidth),
                    signals = hours,
                    thermalTops = thermalTops.toList(),
                    plot = Rect(plotLeft, plotTop, plotRight, plotBottom),
                    colors = foehnColors,
                )
            }

            // ── Nominal dry thermal top line ──────
            val topLineWidth = 2.4f.dp.toPx()

            val topsKm = displayChart.timeSlots.map { minute ->
                diagnosticsBySlot[minute]?.topNominalKm?.takeIf { it in elevationKm..effectiveTopAltitudeKm }
            }
            thermalTopRuns(topsKm, missingSlots).forEach { run ->
                val points = run.map { index ->
                    val y = altitudeToY(topsKm[index]!!, elevationKm, effectiveTopAltitudeKm, plotTop, plotBottom)
                    Offset(plotLeft + (index + 0.5f) * columnWidth, y)
                }
                // A single column has a short mark.
                val halfMark = Offset(columnWidth / 4f, 0f)
                val line = points.singleOrNull()?.let { listOf(it - halfMark, it + halfMark) } ?: points
                line.zipWithNext { start, end ->
                    drawLine(color = THERMAL_TOP_COLOR, start = start, end = end, strokeWidth = topLineWidth)
                }
            }

            // Above the foehn strip, the lowest label stays inside the plot.
            val lowestTickBaseline = if (foehnHours == null) Float.MAX_VALUE else plotBottom - 3.dp.toPx()

            fun tickLabelBaseline(altitudeKm: Float): Float = min(
                altitudeToY(
                    altitudeKm = altitudeKm,
                    minAltitudeKm = elevationKm,
                    maxAltitudeKm = effectiveTopAltitudeKm,
                    plotTop = plotTop,
                    plotBottom = plotBottom,
                ).let { centredBaseline(it, axisLabelStyle) },
                lowestTickBaseline,
            )

            val unitLabelBaseline = plotTop + unitLabelStyle.fontSize.toPx() + 4.dp.toPx()
            val unitLabelSpan = drawCanvasText(
                textMeasurer = textMeasurer,
                text = altitudeAxisUnitLabel(displayUnits),
                x = outerHorizontalPadding + 8.dp.toPx(),
                baselineY = unitLabelBaseline,
                style = unitLabelStyle,
            ).verticalSpanAt(unitLabelBaseline)

            // Tick labels share one style and one line, so one sample gives every label's height.
            var tickLabelsBottom = plotBottom + foehnStripHeightPx
            val tickLabelSample = textMeasurer.measureCanvasText("0", axisLabelStyle)
            fun tickLabelSpan(altitudeKm: Float) = tickLabelSample.verticalSpanAt(tickLabelBaseline(altitudeKm))
            itemsWithoutOverlap(
                ticksClearOfSpan(majorAltitudeTicks, unitLabelSpan, gap = 2.dp.toPx(), labelSpan = ::tickLabelSpan),
                span = ::tickLabelSpan,
            ).forEach { altitudeKm ->
                drawCanvasText(
                    textMeasurer = textMeasurer,
                    text = formatAltitudeAxisValue(altitudeKm, displayUnits),
                    x = outerHorizontalPadding + 8.dp.toPx(),
                    baselineY = tickLabelBaseline(altitudeKm),
                    style = axisLabelStyle,
                ).verticalSpanAt(tickLabelBaseline(altitudeKm)).let { tickLabelsBottom = max(tickLabelsBottom, it.endInclusive) }
            }

            val slots = displayChart.timeSlots
            val slotMinutes = if (slots.size > 1) slots[1] - slots[0] else MINUTES_IN_HOUR
            val labelStep = timeLabelStepMinutes(
                baseMinutes = if (slots.size <= ALL_TIME_LABELS_SLOT_COUNT) slotMinutes else THERMIC_MAJOR_TIME_STEP_MINUTES,
                widthPerMinute = columnWidth / slotMinutes,
                labelWidth = textMeasurer.measureCanvasText("00:00", hourLabelStyle).size.width.toFloat(),
                gap = TIME_LABEL_GAP.toPx(),
            )
            var firstTimeLabelLeft = plotRight
            slots.forEachIndexed { index, startMinute ->
                if (labelStep != slotMinutes && startMinute % labelStep != 0) return@forEachIndexed

                val labelCenter = plotLeft + (index * columnWidth) + (columnWidth / 2f)
                val label = drawCanvasText(
                    textMeasurer = textMeasurer,
                    text = formatTimeLabel(startMinute),
                    x = labelCenter,
                    baselineY = plotBottom + foehnStripHeightPx + hourLabelStyle.fontSize.toPx() + 14.dp.toPx(),
                    style = hourLabelStyle,
                    anchor = CanvasTextAnchor.CENTER,
                )
                firstTimeLabelLeft = min(firstTimeLabelLeft, labelCenter - label.size.width / 2f)
            }

            terrainMark?.let { mark ->
                val right = min(plotLeft, firstTimeLabelLeft - 1.dp.toPx())
                drawTerrainMark(textMeasurer, mark, terrainMarkStyle, Rect(0f, tickLabelsBottom, right, size.height))
            }

            // ── Crosshair overlay ──────────────────────────────────
            crosshairPos?.let { pos ->
                val cx = pos.x.coerceIn(plotLeft, plotRight)
                val cy = pos.y.coerceIn(plotTop, plotBottom)

                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                drawLine(
                    color = outlineColor.copy(alpha = 0.6f),
                    start = Offset(cx, plotTop),
                    end = Offset(cx, plotBottom),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dash,
                )
                drawLine(
                    color = outlineColor.copy(alpha = 0.6f),
                    start = Offset(plotLeft, cy),
                    end = Offset(plotRight, cy),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dash,
                )

                val reticleR = with(density) { 18.dp.toPx() }
                drawCircle(
                    color = outlineColor.copy(alpha = 0.8f),
                    radius = reticleR,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.dp.toPx()),
                )
                val tick = with(density) { 4.dp.toPx() }
                for (angleDeg in listOf(0f, 90f, 180f, 270f)) {
                    val rad = angleDeg * kotlin.math.PI.toFloat() / 180f
                    drawLine(
                        color = outlineColor.copy(alpha = 0.8f),
                        start = Offset(
                            cx + cos(rad) * (reticleR - tick),
                            cy + sin(rad) * (reticleR - tick),
                        ),
                        end = Offset(
                            cx + cos(rad) * (reticleR + tick),
                            cy + sin(rad) * (reticleR + tick),
                        ),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
            }
        }

        foehnStrip()

        cursorInfo?.let { info ->
            ThermicCursorInfoPanel(
                cursorInfo = info,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        thermicCursorPanelOffset(
                            cursorPosition = info.position,
                            chartSize = chartSize,
                            panelSize = cursorPanelSize,
                            avoidRadiusPx = with(density) { THERMIC_CURSOR_PANEL_AVOID_RADIUS.toPx() },
                            marginPx = with(density) { THERMIC_CURSOR_PANEL_MARGIN.toPx() },
                        )
                    }
                    .onSizeChanged { cursorPanelSize = it }
                    .widthIn(max = with(density) { chartSize.width.toDp() } - THERMIC_CURSOR_PANEL_MARGIN * 2),
            )
        }
    }
}

internal data class ThermicCursorInfo(
    val header: String,
    val details: List<String>,
    val position: Offset,
)

private data class ThermicCursorPanelCandidate(
    val x: Float,
    val y: Float,
)

internal fun buildThermicCursorInfo(
    position: Offset?,
    chartSize: IntSize,
    chart: ThermicForecastChartUiModel,
    strings: ForecastChartStrings,
    visibleTopAltitudeKm: Float,
    elevationKm: Float,
    displayUnits: DisplayUnits,
    axisWidthPx: Float,
    bottomAxisHeightPx: Float,
): ThermicCursorInfo? {
    if (position == null || chart.timeSlots.isEmpty() || chartSize.width <= 0 || chartSize.height <= 0) {
        return null
    }

    val plotLeft = axisWidthPx
    val plotTop = 0f
    val plotRight = chartSize.width.toFloat()
    val plotBottom = chartSize.height.toFloat() - bottomAxisHeightPx
    val plotWidth = plotRight - plotLeft
    val plotHeight = plotBottom - plotTop
    if (plotWidth <= 0f || plotHeight <= 0f) {
        return null
    }

    val effectiveTopAltitudeKm = max(
        elevationKm + visibleTopAltitudeKm,
        elevationKm + MIN_VISIBLE_ALTITUDE_RANGE_KM,
    )
    val displayChart = chart.aggregatedForDisplay(
        timeBucketSlotCount = resolveTimeBucketSlotCount(
            plotWidth = plotWidth,
            rawTimeSlotCount = chart.timeSlots.size,
        ),
        altitudeBucketStepKm = resolveAltitudeBucketStepKm(
            plotHeight = plotHeight,
            visibleTopAltitudeKm = effectiveTopAltitudeKm,
            rawAltitudeStepKm = THERMIC_DATA_ALTITUDE_STEP_KM,
        ),
    )
    if (displayChart.timeSlots.isEmpty()) {
        return null
    }

    val columnWidth = plotWidth / displayChart.timeSlots.size
    if (columnWidth <= 0f) {
        return null
    }

    val diagnosticsBySlot = displayChart.slotDiagnostics
        .associateBy { it.startMinuteOfDayLocal }
    val cloudAltitudeBySlot = diagnosticsBySlot
        .mapNotNull { (minute, diag) -> diag.cloudBaseKm?.let { minute to it } }
        .toMap()
        .ifEmpty {
            displayChart.cloudMarkers
                .groupBy { it.startMinuteOfDayLocal }
                .mapValues { (_, markers) -> markers.minOf { it.altitudeKm } }
        }

    val cx = position.x.coerceIn(plotLeft, plotRight)
    val cy = position.y.coerceIn(plotTop, plotBottom)
    val altKm = yToAltitude(cy, elevationKm, effectiveTopAltitudeKm, plotTop, plotBottom)
    val timeIdx = ((cx - plotLeft) / columnWidth).toInt()
        .coerceIn(0, displayChart.timeSlots.size - 1)
    val timeSlot = displayChart.timeSlots[timeIdx]
    val cell = displayChart.cells
        .filter { it.startMinuteOfDayLocal == timeSlot }
        .firstOrNull { candidate ->
            val visibleSegment = candidate.visibleSegment(
                minAltitudeKm = elevationKm,
                maxAltitudeKm = effectiveTopAltitudeKm,
                cloudBaseKm = cloudAltitudeBySlot[timeSlot],
            ) ?: return@firstOrNull false
            altKm in visibleSegment.startAltitudeKm..visibleSegment.endAltitudeKm
        }

    val diag = diagnosticsBySlot[timeSlot]
    val lines = mutableListOf<String>()
    lines += "${formatTimeLabel(timeSlot)}  ${strings.altitude} ${formatAltitudeKm(altKm, displayUnits)}"
    if (cell != null) {
        lines += "${strings.airLift} ${formatVerticalSpeedRange(cell.updraftLowMps, cell.updraftHighMps, displayUnits)}"
    }
    val missingSlots = thermicMissingSlots(chart, plotWidth)[timeIdx]
    if (diag == null && missingSlots.isNotEmpty()) lines += strings.limitMissingData
    if (diag != null) {
        lines += "${strings.top} ${formatAltitudeKm(diag.topNominalKm, displayUnits)}  " +
            "${strings.rawRange} ${formatAltitudeKm(diag.topLowKm, displayUnits)}-" +
            formatAltitudeKm(diag.topHighKm, displayUnits)
        if (diag.topLowerPressureHpa != null && diag.topUpperPressureHpa != null) {
            lines += "${strings.rawLevels} ${diag.topLowerPressureHpa.toInt()}-${diag.topUpperPressureHpa.toInt()} hPa"
        }
        lines += "${strings.confidence} ${strings.label(diag.confidence)}  " +
            "${strings.limit} ${strings.label(diag.limitingReason)}"
        if (diag.triggerExcessC > 0f || diag.dryTopExcessC > 0f) {
            lines += "${strings.heatTrigger} ${formatSignedValue(diag.triggerExcessC)} " +
                "${strings.heatDry} ${formatSignedValue(diag.dryTopExcessC)}"
        }
        diag.cloudBaseKm?.let { cloudBaseKm ->
            val moistTopKm = diag.moistEquilibriumTopKm
            lines += if (moistTopKm != null && moistTopKm > cloudBaseKm + 0.1f) {
                "${strings.cloudLayer} ${formatAltitudeKm(cloudBaseKm, displayUnits)}-" +
                    formatAltitudeKm(moistTopKm, displayUnits)
            } else {
                "${strings.cloudBase} ${formatAltitudeKm(cloudBaseKm, displayUnits)}"
            }
        }
        diag.cumulusPossibleKm?.let { cumulusPossibleKm ->
            lines += "${strings.cumulusPossibleFrom} ${formatAltitudeKm(cumulusPossibleKm, displayUnits)}"
        }
        val convectionDiagnostics = buildList {
            diag.modelCapeJKg?.let { add("CAPE ${it.toInt()}") }
            diag.normalizedCinJKg?.let { add("CIN ${it.toInt()}") }
            diag.liftedIndexC?.let { add("LI ${formatSignedValue(it)}") }
        }
        if (convectionDiagnostics.isNotEmpty()) {
            lines += "${strings.diagnostics} ${convectionDiagnostics.joinToString("  ")}"
        }
        diag.boundaryLayerHeightM?.let {
            lines += "PBL ${formatAltitudeMeters(it, displayUnits)}"
        }
        // The values are those of the other hours of the column.
        missingSlots.forEach { lines += "${formatTimeLabel(it)}  ${strings.limitMissingData}" }
    }

    return ThermicCursorInfo(
        header = lines.first(),
        details = lines.drop(1),
        position = Offset(cx, cy),
    )
}

private fun thermicCursorPanelOffset(
    cursorPosition: Offset,
    chartSize: IntSize,
    panelSize: IntSize,
    avoidRadiusPx: Float,
    marginPx: Float,
): IntOffset {
    if (chartSize.width <= 0 || chartSize.height <= 0 || panelSize.width <= 0 || panelSize.height <= 0) {
        return IntOffset.Zero
    }

    val panelWidth = panelSize.width.toFloat()
    val panelHeight = panelSize.height.toFloat()
    val horizontalInset = marginPx
    val verticalInset = marginPx
    val maxX = (chartSize.width.toFloat() - panelWidth - horizontalInset).coerceAtLeast(horizontalInset)
    val maxY = (chartSize.height.toFloat() - panelHeight - verticalInset).coerceAtLeast(verticalInset)

    fun placed(candidate: ThermicCursorPanelCandidate): ThermicCursorPanelCandidate {
        return ThermicCursorPanelCandidate(
            x = candidate.x.coerceIn(horizontalInset, maxX),
            y = candidate.y.coerceIn(verticalInset, maxY),
        )
    }

    fun ThermicCursorPanelCandidate.overlapsCursor(): Boolean {
        return x < cursorPosition.x + avoidRadiusPx &&
            x + panelWidth > cursorPosition.x - avoidRadiusPx &&
            y < cursorPosition.y + avoidRadiusPx &&
            y + panelHeight > cursorPosition.y - avoidRadiusPx
    }

    val above = ThermicCursorPanelCandidate(
        x = cursorPosition.x - panelWidth / 2f,
        y = cursorPosition.y - avoidRadiusPx - marginPx - panelHeight,
    )
    val below = ThermicCursorPanelCandidate(
        x = cursorPosition.x - panelWidth / 2f,
        y = cursorPosition.y + avoidRadiusPx + marginPx,
    )
    val right = ThermicCursorPanelCandidate(
        x = cursorPosition.x + avoidRadiusPx + marginPx,
        y = cursorPosition.y - panelHeight / 2f,
    )
    val left = ThermicCursorPanelCandidate(
        x = cursorPosition.x - avoidRadiusPx - marginPx - panelWidth,
        y = cursorPosition.y - panelHeight / 2f,
    )

    val verticalCandidates = if (cursorPosition.y > chartSize.height / 2f) {
        listOf(above, below, right, left)
    } else {
        listOf(below, above, right, left)
    }
    val resolved = verticalCandidates
        .map(::placed)
        .firstOrNull { !it.overlapsCursor() }
        ?: placed(if (cursorPosition.y > chartSize.height / 2f) above else below)

    return IntOffset(
        x = resolved.x.roundToInt(),
        y = resolved.y.roundToInt(),
    )
}

@Composable
private fun ThermicCursorInfoPanel(
    cursorInfo: ThermicCursorInfo,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .widthIn(max = THERMIC_CURSOR_PANEL_MAX_WIDTH)
            .semantics(mergeDescendants = true) {}
            .testTag(THERMIC_CURSOR_PANEL),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(6.dp),
        tonalElevation = 2.dp,
        shadowElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = cursorInfo.header,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            cursorInfo.details.forEach { detail ->
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                )
            }
        }
    }
}

private fun resolveTimeBucketSlotCount(
    plotWidth: Float,
    rawTimeSlotCount: Int,
): Int {
    val rawColumnWidth = plotWidth / rawTimeSlotCount.coerceAtLeast(1)
    return max(1, ceil(MIN_TIME_BUCKET_WIDTH_PX / rawColumnWidth).toInt())
}

/**
 * Where the cursor at [share] of a plot [oldPlotWidth] wide lies in one [plotWidth] wide. Their columns can hold
 * another number of slots, and the last one is as wide as the others with fewer of them, so the cursor goes to the
 * slot that names its old column, as far inside as before.
 */
internal fun thermicCursorShare(share: Float, slotCount: Int, oldPlotWidth: Float, plotWidth: Float): Float {
    if (slotCount <= 0 || plotWidth <= 0f) return share
    val oldBucket = resolveTimeBucketSlotCount(oldPlotWidth, slotCount)
    val bucket = resolveTimeBucketSlotCount(plotWidth, slotCount)
    if (bucket == oldBucket) return share
    val oldColumns = (slotCount + oldBucket - 1) / oldBucket
    val oldColumn = (share * oldColumns).toInt().coerceIn(0, oldColumns - 1)
    // Off the borders, where rounding would choose the neighbor.
    val inside = (share * oldColumns - oldColumn).coerceIn(COLUMN_BORDER_SHARE, 1 - COLUMN_BORDER_SHARE)
    val slot = oldColumn * oldBucket
    val column = slot / bucket
    val slotsInColumn = minOf(bucket, slotCount - column * bucket)
    val columns = (slotCount + bucket - 1) / bucket
    return (column + (slot % bucket + inside) / slotsInColumn) / columns
}

private fun resolveAltitudeBucketStepKm(
    plotHeight: Float,
    visibleTopAltitudeKm: Float,
    rawAltitudeStepKm: Float,
): Float {
    val rawRowHeight = plotHeight * (rawAltitudeStepKm / visibleTopAltitudeKm.coerceAtLeast(rawAltitudeStepKm))
    val bucketRowCount = max(1, ceil(MIN_ALTITUDE_BUCKET_HEIGHT_PX / rawRowHeight).toInt())
    return rawAltitudeStepKm * bucketRowCount
}

/** The local hours of each column of the plot, as wide as [plotWidth]: several where the columns are narrow. */
internal fun thermicFoehnColumns(chart: ThermicForecastChartUiModel, plotWidth: Float): List<List<Int>> =
    columnSlots(chart, plotWidth).map { slots -> slots.map { it / MINUTES_PER_HOUR } }

/** The slots without data of each column of the plot, as wide as [plotWidth]. */
internal fun thermicMissingSlots(chart: ThermicForecastChartUiModel, plotWidth: Float): List<List<Int>> =
    columnSlots(chart, plotWidth).map { slots -> slots.filter { it in chart.missingTimeSlots } }

private fun columnSlots(chart: ThermicForecastChartUiModel, plotWidth: Float): List<List<Int>> =
    chart.timeSlots.chunked(resolveTimeBucketSlotCount(plotWidth, rawTimeSlotCount = chart.timeSlots.size))

/**
 * The columns that the line of the thermal top joins, run by run. [topsKm] has null where no top is drawn. A column
 * of [missingSlots] with an hour without data is joined to none: the line would show a top for that hour.
 */
internal fun thermalTopRuns(topsKm: List<Float?>, missingSlots: List<List<Int>>): List<List<Int>> {
    val runs = mutableListOf<MutableList<Int>>()
    var isRunOpen = false
    topsKm.forEachIndexed { index, topKm ->
        val isWhole = topKm != null && missingSlots[index].isEmpty()
        if (isRunOpen && isWhole) runs.last() += index else if (topKm != null) runs += mutableListOf(index)
        isRunOpen = isWhole
    }
    return runs
}

private const val MINUTES_PER_HOUR = 60

private fun thermicMajorAltitudeStepKm(maxAltitudeKm: Float): Float {
    return if (maxAltitudeKm <= 3.5f) 0.5f else 1f
}

private fun altitudeToY(
    altitudeKm: Float,
    minAltitudeKm: Float,
    maxAltitudeKm: Float,
    plotTop: Float,
    plotBottom: Float,
): Float {
    val normalizedAltitude = (altitudeKm - minAltitudeKm) / (maxAltitudeKm - minAltitudeKm)
    return plotBottom - (normalizedAltitude * (plotBottom - plotTop))
}

private fun yToAltitude(
    y: Float,
    minAltitudeKm: Float,
    maxAltitudeKm: Float,
    plotTop: Float,
    plotBottom: Float,
): Float {
    val normalizedAltitude = (plotBottom - y) / (plotBottom - plotTop)
    return minAltitudeKm + normalizedAltitude * (maxAltitudeKm - minAltitudeKm)
}

/** The line of the expected thermal top and the hatch of its range. */
internal val THERMAL_TOP_COLOR = Color(0xFFE07020)

/** The range in which the thermal top of a column may lie; the help shows a sample of it. */
internal fun DrawScope.drawThermalTopRange(left: Float, top: Float, right: Float, bottom: Float) =
    drawHatchedVerticalBand(
        left = left,
        top = top,
        right = right,
        bottom = bottom,
        fillColor = THERMAL_TOP_COLOR.copy(alpha = 0.12f),
        hatchColor = THERMAL_TOP_COLOR.copy(alpha = 0.30f),
    )

private fun DrawScope.drawHatchedVerticalBand(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    fillColor: Color,
    hatchColor: Color,
) {
    val resolvedTop = minOf(top, bottom)
    val resolvedBottom = maxOf(top, bottom)
    val width = right - left
    val height = resolvedBottom - resolvedTop
    if (width <= 0f || height <= 0f) return

    drawRoundRect(
        color = fillColor,
        topLeft = Offset(left, resolvedTop),
        size = Size(width, height),
        cornerRadius = CornerRadius(2.dp.toPx()),
    )
    clipRect(left = left, top = resolvedTop, right = right, bottom = resolvedBottom) {
        var x = left - height
        val step = 8.dp.toPx()
        while (x < right + height) {
            drawLine(
                color = hatchColor,
                start = Offset(x, resolvedBottom),
                end = Offset(x + height, resolvedTop),
                strokeWidth = 1.dp.toPx(),
            )
            x += step
        }
    }
}

private fun ForecastChartStrings.label(confidence: ThermalForecastConfidence): String {
    return when (confidence) {
        ThermalForecastConfidence.HIGH -> confidenceHigh
        ThermalForecastConfidence.MEDIUM -> confidenceMedium
        ThermalForecastConfidence.LOW -> confidenceLow
    }
}

private fun ForecastChartStrings.label(reason: ThermalLimitingReason): String {
    return when (reason) {
        ThermalLimitingReason.SURFACE_HEATING -> limitHeating
        ThermalLimitingReason.INVERSION -> limitInversion
        ThermalLimitingReason.CLOUD_BASE -> limitCloudBase
        ThermalLimitingReason.PROFILE_TOP -> limitProfileTop
        ThermalLimitingReason.PRECIPITATION -> limitRain
        ThermalLimitingReason.WEAK_RADIATION -> limitWeakSun
        ThermalLimitingReason.WIND_SHEAR -> limitWindShear
        ThermalLimitingReason.MISSING_DATA -> limitMissingData
    }
}

private fun formatSignedValue(value: Float): String {
    return formatFixedDecimal(value, fractionDigits = 1, alwaysShowSign = true)
}

private fun formatTimeLabel(startMinuteOfDayLocal: Int): String {
    val hour = startMinuteOfDayLocal / 60
    val minute = startMinuteOfDayLocal % 60
    return "${formatPaddedInt(hour, minimumDigits = 2)}:${formatPaddedInt(minute, minimumDigits = 2)}"
}

private const val MIN_VISIBLE_ALTITUDE_RANGE_KM = 0.75f
private const val ALTITUDE_EPSILON = 0.001f
private const val THERMIC_DATA_ALTITUDE_STEP_KM = 0.05f
private const val THERMIC_MAJOR_TIME_STEP_MINUTES = 180
private const val ALL_TIME_LABELS_SLOT_COUNT = 8
private const val MIN_TIME_BUCKET_WIDTH_PX = 28f
private const val COLUMN_BORDER_SHARE = 0.01f
private const val MIN_ALTITUDE_BUCKET_HEIGHT_PX = 20f
internal val THERMIC_AXIS_WIDTH = 60.dp
private val THERMIC_BOTTOM_AXIS_HEIGHT = 38.dp
private val THERMIC_CURSOR_PANEL_AVOID_RADIUS = 28.dp
private val THERMIC_CURSOR_PANEL_MARGIN = 8.dp
private val THERMIC_CURSOR_PANEL_MAX_WIDTH = 360.dp

@Preview(name = "Thermic Default", showBackground = true, widthDp = 420, heightDp = 720)
@Composable
private fun ThermicForecastViewPreview() {
    CloudbasePredictorTheme {
        ThermicForecastView(
            strings = ForecastPreviewData.chartStrings,
            noThermalsMessage = ForecastPreviewData.noThermalsMessage,
            uiState = ForecastPreviewData.stateForMode(ForecastMode.THERMIC),
        )
    }
}

@Preview(name = "Thermic Zoomed Out", showBackground = true, widthDp = 420, heightDp = 720)
@Composable
private fun ThermicForecastViewZoomedOutPreview() {
    CloudbasePredictorTheme {
        ThermicForecastView(
            strings = ForecastPreviewData.chartStrings,
            noThermalsMessage = ForecastPreviewData.noThermalsMessage,
            uiState = ForecastPreviewData.stateForMode(
                mode = ForecastMode.THERMIC,
                topAltitudeKm = 6.5f,
            ),
        )
    }
}

@Preview(
    name = "Thermic Dark",
    showBackground = true,
    widthDp = 420,
    heightDp = 720,
)
@Composable
private fun ThermicForecastViewDarkPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        ThermicForecastView(
            strings = ForecastPreviewData.chartStrings,
            noThermalsMessage = ForecastPreviewData.noThermalsMessage,
            uiState = ForecastPreviewData.stateForMode(ForecastMode.THERMIC),
        )
    }
}

@Preview(name = "Thermic Cloud Cases", showBackground = true, widthDp = 420, heightDp = 720)
@Composable
private fun ThermicForecastViewCloudCasesPreview() {
    CloudbasePredictorTheme {
        ThermicForecastView(
            strings = ForecastPreviewData.chartStrings,
            noThermalsMessage = ForecastPreviewData.noThermalsMessage,
            uiState = ForecastPreviewData.thermicCloudEdgeCasesState,
        )
    }
}

@Preview(name = "Thermic Cloud Cases Dark", showBackground = true, widthDp = 420, heightDp = 720)
@Composable
private fun ThermicForecastViewCloudCasesDarkPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        ThermicForecastView(
            strings = ForecastPreviewData.chartStrings,
            noThermalsMessage = ForecastPreviewData.noThermalsMessage,
            uiState = ForecastPreviewData.thermicCloudEdgeCasesState,
        )
    }
}

@Preview(name = "Thermic with strong foehn", showBackground = true, widthDp = 420, heightDp = 720)
@Composable
private fun ThermicForecastViewFoehnPreview() {
    CloudbasePredictorTheme {
        ThermicForecastView(
            strings = ForecastPreviewData.chartStrings,
            noThermalsMessage = ForecastPreviewData.noThermalsMessage,
            uiState = ForecastFoehnPreviewData.readyState(ForecastMode.THERMIC),
        )
    }
}

@Preview(name = "Thermic with strong foehn dark", showBackground = true, widthDp = 420, heightDp = 720)
@Composable
private fun ThermicForecastViewFoehnDarkPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        ThermicForecastView(
            strings = ForecastPreviewData.chartStrings,
            noThermalsMessage = ForecastPreviewData.noThermalsMessage,
            uiState = ForecastFoehnPreviewData.readyState(ForecastMode.THERMIC),
        )
    }
}

@Preview(name = "Thermic missing data", showBackground = true, widthDp = 420, heightDp = 720)
@Composable
private fun ThermicForecastViewMissingDataPreview() {
    CloudbasePredictorTheme {
        ThermicForecastView(
            strings = ForecastPreviewData.chartStrings,
            noThermalsMessage = ForecastPreviewData.noThermalsMessage,
            uiState = ForecastPreviewData.missingDataState,
        )
    }
}
