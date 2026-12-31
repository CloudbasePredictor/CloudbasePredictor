@file:Suppress(
    "CyclomaticComplexMethod",
    "FunctionNaming",
    "LongMethod",
    "MagicNumber",
    "ReturnCount",
    "TooManyFunctions",
)

package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.altitudeAxisUnitLabel
import com.cloudbasepredictor.data.units.formatAltitudeAxisValue
import com.cloudbasepredictor.data.units.formatAltitudeKm
import com.cloudbasepredictor.data.units.formatWindSpeed
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.ui.screens.forecast.stripLabels
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_CHART_CANVAS
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_RENDERER_DESCRIPTION
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_TIME_AXIS
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_VIEW
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.WindForecastChartUiModel
import com.cloudbasepredictor.ui.screens.forecast.WindHourCluster
import com.cloudbasepredictor.ui.screens.forecast.WindSurfaceSample
import com.cloudbasepredictor.ui.screens.forecast.WIND_SURFACE_CALM_NUMBER
import com.cloudbasepredictor.ui.screens.forecast.ForecastFoehnStrings
import com.cloudbasepredictor.ui.screens.forecast.WindSurfaceRowSlot
import com.cloudbasepredictor.ui.screens.forecast.englishForecastFoehnStrings
import com.cloudbasepredictor.ui.screens.forecast.isInWindSurfaceRow
import com.cloudbasepredictor.ui.screens.forecast.placeWindSurfaceRowTexts
import com.cloudbasepredictor.ui.screens.forecast.windHourClusterSize
import com.cloudbasepredictor.ui.screens.forecast.windSurfaceRowCell
import com.cloudbasepredictor.ui.screens.forecast.windSurfaceTooltipValue
import com.cloudbasepredictor.ui.screens.forecast.windGustStripColor
import com.cloudbasepredictor.ui.screens.forecast.windGustTooltipValue
import com.cloudbasepredictor.ui.screens.forecast.hasWindGustStrip
import com.cloudbasepredictor.ui.screens.forecast.windGustLabelSize
import com.cloudbasepredictor.ui.screens.forecast.buildWindHourClusters
import com.cloudbasepredictor.ui.screens.forecast.buildWindProfiles
import com.cloudbasepredictor.ui.screens.forecast.interpolateWind
import com.cloudbasepredictor.ui.screens.forecast.windHourIndexAtX
import com.cloudbasepredictor.ui.screens.forecast.windSpeedColor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@Composable
fun WindForecastView(
    uiState: ForecastReadyUiState,
    strings: ForecastChartStrings,
    modifier: Modifier = Modifier,
    description: String = WIND_RENDERER_DESCRIPTION,
    onVisibleTopAltitudeChange: (Float) -> Unit = {},
    overlayBackHandler: ForecastOverlayBackHandler = ignoreForecastOverlayBack,
    foehnStrings: ForecastFoehnStrings = englishForecastFoehnStrings,
    onOpenFoehn: () -> Unit = {},
) {
    val foehnHours = uiState.foehn?.selectedDayHours
    val timeAxisHeight = with(LocalDensity.current) { windTimeAxisHeight().toDp() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .testTag(WIND_VIEW),
    ) {
        WindChartCanvas(
            chart = uiState.windChart,
            visibleTopAltitudeKm = uiState.chartViewport.visibleTopAltitudeKm,
            elevationKm = uiState.elevationKm,
            displayUnits = uiState.displayUnits,
            calmText = strings.windCalm,
            gustsText = strings.windGusts,
            onVisibleTopAltitudeChange = onVisibleTopAltitudeChange,
            overlayBackHandler = overlayBackHandler,
            description = description,
            hasFoehnStrip = foehnHours != null,
            modifier = Modifier.fillMaxSize(),
        )
        // Between the legend and the time axis, only on a day that has one.
        foehnHours?.let { hours ->
            ForecastFoehnStrip(
                signals = hours,
                columnsForWidth = { _ -> uiState.windChart.hours.map(::listOf) },
                strings = foehnStrings,
                plotStart = WIND_AXIS_WIDTH,
                onClick = onOpenFoehn,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    // Half the extra touch height reaches over the speed legend, the other half over the time axis.
                    .padding(bottom = timeAxisHeight - FOEHN_STRIP_TOUCH_EXTRA / 2),
                labels = uiState.foehn?.stripLabels(foehnStrings).orEmpty(),
                labelLevel = uiState.foehn?.selectedDayMark,
                labelHours = uiState.foehn?.selectedDayLevelHours,
            )
        }
        if (uiState.windChart.isDataMissing) {
            ForecastInformationView(message = strings.windNoData, isOnHatching = true)
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(timeAxisHeight)
                .testTag(WIND_TIME_AXIS),
        )
    }
}

@Composable
private fun WindChartCanvas(
    chart: WindForecastChartUiModel,
    visibleTopAltitudeKm: Float,
    elevationKm: Float,
    displayUnits: DisplayUnits,
    calmText: String,
    gustsText: String,
    onVisibleTopAltitudeChange: (Float) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    overlayBackHandler: ForecastOverlayBackHandler,
    hasFoehnStrip: Boolean = false,
) {
    val density = LocalDensity.current
    val axisLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val missingDataColors = MaterialTheme.colorScheme.missingDataColors()
    val surfaceColor = MaterialTheme.colorScheme.surface
    val gridBackgroundColor = lerp(
        start = MaterialTheme.colorScheme.surface,
        stop = MaterialTheme.colorScheme.onSurface,
        fraction = 0.035f,
    )
    val outlineColor = MaterialTheme.colorScheme.outlineVariant

    val textMeasurer = rememberTextMeasurer(cacheSize = CHART_TEXT_CACHE_SIZE)
    val axisLabelStyle = remember(axisLabelColor) {
        TextStyle(
            color = axisLabelColor,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
    val unitLabelStyle = remember(axisLabelColor) {
        TextStyle(
            color = axisLabelColor,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
    val speedLabelStyle = remember(onSurfaceColor) {
        TextStyle(
            color = onSurfaceColor,
            fontSize = CHART_TEXT_MIN_SIZE,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
    val surfaceValueStyle = remember(onSurfaceColor) {
        TextStyle(
            color = onSurfaceColor,
            fontSize = CHART_TEXT_MIN_SIZE,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
    val tooltipStyle = remember(onSurfaceColor) {
        TextStyle(
            color = onSurfaceColor,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
    val legendLabelStyle = remember(axisLabelColor) {
        TextStyle(
            color = axisLabelColor,
            fontSize = CHART_TEXT_MIN_SIZE,
            fontFamily = FontFamily.Monospace,
        )
    }
    val timeLabelStyle = remember(axisLabelColor) {
        TextStyle(
            color = axisLabelColor,
            fontSize = WIND_TIME_LABEL_FONT_SIZE,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
    val cclLabelColor = chartTextColor(ChartTextColors.WindCcl)
    val cclLabelStyle = remember(cclLabelColor) {
        TextStyle(
            color = cclLabelColor,
            fontSize = CHART_TEXT_MIN_SIZE,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
    val freezingLabelColor = chartTextColor(ChartTextColors.FreezingLevel)
    val freezingLabelStyle = remember(freezingLabelColor) {
        TextStyle(
            color = freezingLabelColor,
            fontSize = CHART_TEXT_MIN_SIZE,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
    val surfaceByHour = remember(chart.surfaceWind) { chart.surfaceWind.associateBy { it.hour } }
    // Row texts repeat from frame to frame (cursor moves); keep their layouts for this measurer, style and
    // density (which carries the font scale).
    val surfaceTextLayouts = remember(textMeasurer, surfaceValueStyle, density) { HashMap<String, TextLayoutResult>() }
    val surfaceTextLayout: (String) -> TextLayoutResult = { text ->
        surfaceTextLayouts.getOrPut(text) { textMeasurer.measureCanvasText(text, surfaceValueStyle) }
    }
    // The gust label grows with the font like the other labels, and shrinks where it would leave the axis column.
    val gustLabelLayout = remember(textMeasurer, gustsText, axisLabelColor, density) {
        fun layoutAt(size: TextUnit) = textMeasurer.measureCanvasText(
            gustsText,
            TextStyle(color = axisLabelColor, fontSize = size, fontFamily = FontFamily.Monospace),
        )
        val maxWidth = with(density) { (WIND_AXIS_WIDTH - WIND_GUST_LABEL_START - WIND_GUST_LABEL_END_MARGIN).toPx() }
        layoutAt(windGustLabelSize(maxWidth) { layoutAt(it).size.width.toFloat() })
    }
    var cursor by remember { mutableStateOf<ChartCursor?>(null) }
    val latestVisibleTopAltitudeKm = rememberUpdatedState(visibleTopAltitudeKm)

    // Back dismisses the tap overlay (crosshair tooltip) first, before navigating away.
    overlayBackHandler(cursor != null) {
        cursor = null
    }

    ChartCanvas(
        modifier = modifier
            .testTag(WIND_CHART_CANVAS)
            .semantics {
                contentDescription = description
                stateDescription = if (cursor != null) "cursor" else "idle"
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitFirstDown(requireUnconsumed = false)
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
    ) onDraw@{
        drawRect(
            color = surfaceColor,
            size = size,
        )

        val axisWidth = with(density) { WIND_AXIS_WIDTH.toPx() }
        val legendLabelFirstBaseline = textMeasurer.measureCanvasText("0", legendLabelStyle).firstBaseline
        val bottomAxisHeight = with(density) { windBottomAxisLayout(legendLabelFirstBaseline).height }
        val arrowSizePx = with(density) { 48.dp.toPx() }
        // The row keeps its dp height at the default font size and grows with a larger font scale.
        val surfaceRowHeight = if (chart.surfaceWind.isEmpty()) {
            0f
        } else {
            val valueHeight = surfaceTextLayout(WIND_SURFACE_CALM_NUMBER).size.height
            max(WIND_SURFACE_ROW_HEIGHT.toPx(), valueHeight + 1.dp.toPx())
        }
        // The gust strip goes with the 10 m row when at least one hour has a gust. The slot is as tall as its
        // label, which starts at the top of the strip.
        val showGustStrip = surfaceRowHeight > 0f && hasWindGustStrip(chart.surfaceWind)
        val gustSlotHeight = if (!showGustStrip) {
            0f
        } else {
            max(WIND_GUST_SLOT_HEIGHT.toPx(), WIND_GUST_STRIP_GAP.toPx() + gustLabelLayout.size.height)
        }

        val plotLeft = axisWidth
        val plotTop = 0f
        val plotRight = size.width
        val foehnStripHeight = if (hasFoehnStrip) FOEHN_STRIP_HEIGHT.toPx() else 0f
        val plotBottom = size.height - bottomAxisHeight - surfaceRowHeight - gustSlotHeight - foehnStripHeight
        val surfaceRowBottom = plotBottom + surfaceRowHeight
        val gustSlotBottom = surfaceRowBottom + gustSlotHeight
        val plotWidth = plotRight - plotLeft
        val plotHeight = plotBottom - plotTop

        val minAltitudeKm = elevationKm
        val effectiveTopAltitudeKm = max(
            elevationKm + visibleTopAltitudeKm,
            minAltitudeKm + WIND_MIN_VISIBLE_ALTITUDE_RANGE_KM,
        )

        if (plotWidth <= 0f || plotHeight <= 0f || chart.hours.isEmpty()) {
            return@onDraw
        }

        // Background
        drawRect(
            color = gridBackgroundColor,
            topLeft = Offset(0f, plotTop),
            size = Size(axisWidth, plotHeight),
        )
        drawRect(
            color = gridBackgroundColor,
            topLeft = Offset(plotLeft, plotTop),
            size = Size(plotWidth, plotHeight),
        )

        val columnWidth = plotWidth / chart.hours.size
        val profileByHour = buildWindProfiles(chart.cells)
        val availableAltitudes = profileByHour.values.flatten().map { it.altitudeKm }
        val lowAvailableAltitudeKm = availableAltitudes.minOrNull() ?: minAltitudeKm
        val highAvailableAltitudeKm = availableAltitudes.maxOrNull() ?: effectiveTopAltitudeKm
        val visibleModelLevels = chart.modelLevelAltitudesKm.filter {
            it in minAltitudeKm..effectiveTopAltitudeKm
        }

        // Horizontal clustering: skip arrow columns if cells are too narrow.
        val hourCluster = windHourClusterSize(columnWidth, arrowSizePx)

        chart.hours.forEachIndexed { hourIndex, hour ->
            if (hour in chart.missingHours) {
                val x = plotLeft + hourIndex * columnWidth
                drawMissingData(Rect(x, plotTop, x + columnWidth, plotBottom), plotLeft, missingDataColors)
            }
        }

        // ── Interpolated wind-speed background ────────────────────
        // Sample every few display pixels with the same vector interpolation used by arrows and
        // the cursor. This keeps the color under a cursor consistent with its exact hour/altitude.
        val backgroundStripHeightPx = max(1f, ceil(2.dp.toPx()))
        chart.hours.forEachIndexed { hourIndex, hour ->
            val profile = profileByHour[hour] ?: return@forEachIndexed
            val x = plotLeft + hourIndex * columnWidth
            var stripTop = plotTop
            while (stripTop < plotBottom) {
                val stripBottom = min(stripTop + backgroundStripHeightPx, plotBottom)
                val sampleAltitudeKm = yToAltitude(
                    y = (stripTop + stripBottom) / 2f,
                    minAltitudeKm = minAltitudeKm,
                    maxAltitudeKm = effectiveTopAltitudeKm,
                    plotTop = plotTop,
                    plotBottom = plotBottom,
                )
                val sample = interpolateWind(profile, sampleAltitudeKm)
                if (sample != null) {
                    drawRect(
                        color = windSpeedBgColor(sample.speedKmh),
                        topLeft = Offset(x, stripTop),
                        size = Size(columnWidth, stripBottom - stripTop),
                    )
                }
                stripTop = stripBottom
            }
        }

        // Grid lines
        chart.hours.forEachIndexed { index, hour ->
            val x = plotLeft + index * columnWidth
            val alpha = if ((hour - chart.hours.first()) % 3 == 0) 0.5f else 0.22f
            drawLine(
                color = outlineColor.copy(alpha = alpha),
                start = Offset(x, plotTop),
                end = Offset(x, plotBottom),
                strokeWidth = 1.dp.toPx(),
            )
        }

        val altitudeTicks = buildAltitudeAxisTicks(
            minAltitudeKm = minAltitudeKm,
            maxAltitudeKm = effectiveTopAltitudeKm,
            stepKm = if (effectiveTopAltitudeKm <= 3.5f) 0.5f else 1f,
        )
        altitudeTicks.forEach { altKm ->
            val y = altitudeToY(altKm, minAltitudeKm, effectiveTopAltitudeKm, plotTop, plotBottom)
            drawLine(
                color = outlineColor.copy(alpha = 0.35f),
                start = Offset(0f, y),
                end = Offset(plotRight, y),
                strokeWidth = 1.dp.toPx(),
            )
        }

        // Outline
        drawRect(
            color = outlineColor.copy(alpha = 0.4f),
            topLeft = Offset(plotLeft, plotTop),
            size = Size(plotWidth, plotHeight),
            style = Stroke(width = 1.dp.toPx()),
        )

        // ── CCL line (orange, 2.5dp, rounded) ──────────────────────
        if (chart.cclKm.isNotEmpty()) {
            val cclPath = Path()
            var started = false
            chart.cclKm.forEach { marker ->
                val hourIndex = chart.hours.indexOf(marker.hour)
                if (hourIndex < 0) return@forEach
                val x = plotLeft + hourIndex * columnWidth + columnWidth / 2f
                val y = altitudeToY(
                    marker.altitudeKm, minAltitudeKm, effectiveTopAltitudeKm, plotTop, plotBottom,
                )
                if (y !in plotTop..plotBottom) return@forEach
                if (!started) {
                    cclPath.moveTo(x, y)
                    started = true
                } else {
                    cclPath.lineTo(x, y)
                }
            }
            if (started) {
                drawPath(
                    path = cclPath,
                    color = Color(0xFFFF8C00),
                    style = Stroke(
                        width = 2.5f.dp.toPx(),
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        join = androidx.compose.ui.graphics.StrokeJoin.Round,
                    ),
                )
            }
        }

        // ── 0 °C level line (cyan, 2dp, rounded) ───────────────────
        if (chart.freezingLevelKm.isNotEmpty()) {
            val flPath = Path()
            var started = false
            chart.freezingLevelKm.forEach { marker ->
                val hourIndex = chart.hours.indexOf(marker.hour)
                if (hourIndex < 0) return@forEach
                val x = plotLeft + hourIndex * columnWidth + columnWidth / 2f
                val y = altitudeToY(
                    marker.altitudeKm, minAltitudeKm, effectiveTopAltitudeKm, plotTop, plotBottom,
                )
                if (y !in plotTop..plotBottom) return@forEach
                if (!started) {
                    flPath.moveTo(x, y)
                    started = true
                } else {
                    flPath.lineTo(x, y)
                }
            }
            if (started) {
                drawPath(
                    path = flPath,
                    color = Color(0xFF00BCD4),
                    style = Stroke(
                        width = 2f.dp.toPx(),
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        join = androidx.compose.ui.graphics.StrokeJoin.Round,
                    ),
                )
            }
        }

        // Wind glyphs: keep each speed label attached to the tail of its arrow. A narrow
        // surface-colored halo preserves the arrow against every wind-speed background without
        // covering the interpolated color field with a large opaque cell.
        val hourClusters = buildWindHourClusters(chart.hours.size, hourCluster)
        val visualSlotWidth = columnWidth * hourCluster
        val arrowShaftLength = min(28.dp.toPx(), visualSlotWidth * 0.52f)
        val glyphRowSpacingPx = 56.dp.toPx()
        val glyphEdgeInsetPx = 30.dp.toPx()
        val lowAltKm = max(minAltitudeKm, lowAvailableAltitudeKm)
        val highAltKm = min(effectiveTopAltitudeKm, highAvailableAltitudeKm)
        val lowArrowY = min(
            altitudeToY(
                lowAltKm,
                minAltitudeKm,
                effectiveTopAltitudeKm,
                plotTop,
                plotBottom,
            ),
            plotBottom - glyphEdgeInsetPx,
        )
        val highArrowY = max(
            altitudeToY(
                highAltKm,
                minAltitudeKm,
                effectiveTopAltitudeKm,
                plotTop,
                plotBottom,
            ),
            plotTop + glyphEdgeInsetPx,
        )
        val arrowRowY = buildList {
            var y = lowArrowY
            while (y >= highArrowY) {
                add(y)
                y -= glyphRowSpacingPx
            }
            if (isEmpty()) add((lowArrowY + highArrowY) / 2f)
        }

        hourClusters.forEach { cluster ->
            val hour = chart.hours[cluster.representativeIndex]
            val cellCenterX = plotLeft + cluster.centerColumn * columnWidth
            val profile = profileByHour[hour] ?: return@forEach

            arrowRowY.forEach arrowRow@{ cellCenterY ->
                val altKm = yToAltitude(
                    cellCenterY,
                    minAltitudeKm,
                    effectiveTopAltitudeKm,
                    plotTop,
                    plotBottom,
                )
                val sample = interpolateWind(profile, altKm) ?: return@arrowRow

                drawWindGlyph(
                    centerX = cellCenterX,
                    centerY = cellCenterY,
                    directionDeg = sample.directionDeg,
                    shaftLength = arrowShaftLength,
                    speedText = formatWindSpeed(
                        sample.speedKmh,
                        displayUnits,
                        withUnit = false,
                    ),
                    textMeasurer = textMeasurer,
                    textStyle = speedLabelStyle,
                    foregroundColor = onSurfaceColor,
                    surfaceColor = surfaceColor,
                    bounds = Rect(plotLeft, plotTop, plotRight, plotBottom),
                )
            }
        }

        // ── 10 m row ───────────────────────────────────────────
        // One row below the plot with the forecast 10 m wind of each glyph column above.
        var surfaceRowTitleSpan: ClosedFloatingPointRange<Float>? = null
        if (surfaceRowHeight > 0f) {
            drawWindSurfaceRow(
                hours = chart.hours,
                surfaceByHour = surfaceByHour,
                hourClusters = hourClusters,
                plotLeft = plotLeft,
                plotRight = plotRight,
                rowTop = plotBottom,
                rowHeight = surfaceRowHeight,
                columnWidth = columnWidth,
                displayUnits = displayUnits,
                calmText = calmText,
                textLayout = surfaceTextLayout,
                foregroundColor = onSurfaceColor,
                surfaceColor = surfaceColor,
                noValueColor = gridBackgroundColor,
                outlineColor = outlineColor,
            )
            val titleBaseline = centredBaseline(plotBottom + surfaceRowHeight / 2f, unitLabelStyle)
            surfaceRowTitleSpan = drawCanvasText(
                textMeasurer = textMeasurer,
                text = WIND_SURFACE_ROW_TITLE,
                x = 8.dp.toPx(),
                baselineY = titleBaseline,
                style = unitLabelStyle,
            ).verticalSpanAt(titleBaseline)
            if (showGustStrip) {
                val stripTop = surfaceRowBottom + WIND_GUST_STRIP_GAP.toPx()
                val stripHeight = WIND_GUST_STRIP_HEIGHT.toPx()
                drawWindGustStrip(
                    hours = chart.hours,
                    surfaceByHour = surfaceByHour,
                    plotLeft = plotLeft,
                    top = stripTop,
                    height = stripHeight,
                    columnWidth = columnWidth,
                    missingDataColors = missingDataColors,
                )
                drawCanvasLayout(
                    layout = gustLabelLayout,
                    x = WIND_GUST_LABEL_START.toPx(),
                    // From the top of the strip down, clear of the "10 m" title above it.
                    baselineY = stripTop + gustLabelLayout.firstBaseline,
                )
            }
        }

        // The CCL and 0 °C names first: an altitude label they would cover is left out.
        val levelLabelBoxes = drawLevelMarkerLabels(
            textMeasurer = textMeasurer,
            cclY = chart.cclKm.firstOrNull()?.let { marker ->
                altitudeToY(marker.altitudeKm, minAltitudeKm, effectiveTopAltitudeKm, plotTop, plotBottom)
            }?.takeIf { it in plotTop..plotBottom },
            freezingLevelY = chart.freezingLevelKm.firstOrNull()?.let { marker ->
                altitudeToY(marker.altitudeKm, minAltitudeKm, effectiveTopAltitudeKm, plotTop, plotBottom)
            }?.takeIf { it in plotTop..plotBottom },
            cclStyle = cclLabelStyle,
            freezingStyle = freezingLabelStyle,
            plotTop = plotTop,
            plotBottom = plotBottom,
            axisRight = plotLeft - 2.dp.toPx(),
        )

        // Axis labels
        fun tickLabelBaseline(altKm: Float): Float = altitudeToY(
            altKm, minAltitudeKm, effectiveTopAltitudeKm, plotTop, plotBottom,
        ).let { centredBaseline(it, axisLabelStyle) }

        val unitLabelBaseline = plotTop + unitLabelStyle.fontSize.toPx() + 4.dp.toPx()
        val unitLabelSpan = drawCanvasText(
            textMeasurer = textMeasurer,
            text = altitudeAxisUnitLabel(displayUnits),
            x = 8.dp.toPx(),
            baselineY = unitLabelBaseline,
            style = unitLabelStyle,
        ).verticalSpanAt(unitLabelBaseline)

        // Tick labels share one style and one line, so one sample gives every label's height.
        val tickLabelSample = textMeasurer.measureCanvasText("0", axisLabelStyle)
        ticksClearOfSpan(
            ticks = altitudeTicks,
            reservedSpan = unitLabelSpan,
            gap = 2.dp.toPx(),
        ) { altKm ->
            tickLabelSample.verticalSpanAt(tickLabelBaseline(altKm))
        }.let { ticks ->
            // A label near the plot bottom (the terrain height) rises above the "10 m" title, or goes
            // where it would then meet the label above it.
            val sampleSpan = tickLabelSample.verticalSpanAt(0f)
            ticks.zip(
                liftedTickBaselines(
                    baselines = ticks.map(::tickLabelBaseline),
                    ascent = -sampleSpan.start,
                    descent = sampleSpan.endInclusive,
                    reservedTop = surfaceRowTitleSpan?.start,
                    gap = 2.dp.toPx(),
                ),
            )
        }.forEach { (altKm, baseline) ->
            if (baseline == null) return@forEach
            val layout = textMeasurer.measureCanvasText(formatAltitudeAxisValue(altKm, displayUnits), axisLabelStyle)
            val left = 8.dp.toPx()
            val box = Rect(Offset(left, baseline - layout.firstBaseline), layout.size.toSize())
            if (levelLabelBoxes.any { it.overlaps(box) }) return@forEach
            drawCanvasLayout(layout, left, baseline)
        }

        // Wind speed color legend and time axis at bottom.
        val legendSteps = listOf(0f, 5f, 10f, 15f, 20f, 30f, 40f, 50f, 60f)
        val legendY = gustSlotBottom + WIND_LEGEND_TOP_GAP.toPx()
        val swatchH = WIND_LEGEND_SWATCH_HEIGHT.toPx()
        val legendItemWidth = (plotWidth) / legendSteps.size
        val legendLabels = legendSteps.map { speedKmh ->
            textMeasurer.measureCanvasText(formatWindSpeed(speedKmh, displayUnits, withUnit = false), legendLabelStyle)
        }
        val legendDigitWidth = textMeasurer.measureCanvasText("0", legendLabelStyle).size.width.toFloat()
        val legendLabelStep = windLegendLabelStep(
            itemWidth = legendItemWidth,
            widestLabel = legendLabels.maxOf { it.size.width }.toFloat(),
            digitWidth = legendDigitWidth,
        )
        val labelLefts = legendLabels.mapIndexed { index, label ->
            val left = plotLeft + (index + 0.5f) * legendItemWidth - label.size.width / 2f
            left.coerceIn(plotLeft, (plotRight - label.size.width).coerceAtLeast(plotLeft))
        }
        val legendGap = legendDigitWidth * CHART_LABEL_GAP_DIGITS
        // A wide last label moves inwards. Numbers with decimals closer than a digit would read as one there.
        val isLastMoved = legendLabels.last().size.width > legendItemWidth
        val lastLabelLeft = labelLefts.last() - if (isLastMoved) legendDigitWidth else legendGap
        var nextLabelLeft = plotLeft
        val legendBaseline = legendY + swatchH + WIND_LEGEND_LABEL_GAP.toPx() + legendLabelFirstBaseline
        legendSteps.forEachIndexed { index, speedKmh ->
            val lx = plotLeft + index * legendItemWidth
            val swatchW = legendItemWidth * 0.6f
            drawRoundRect(
                color = windSpeedColor(speedKmh).copy(alpha = 0.92f),
                topLeft = Offset(lx + (legendItemWidth - swatchW) / 2f, legendY),
                size = Size(swatchW, swatchH),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            )
            val labelLeft = labelLefts[index]
            val labelRight = labelLeft + legendLabels[index].size.width
            val fits = labelLeft >= nextLabelLeft && labelRight <= lastLabelLeft
            if (index == legendSteps.lastIndex || index % legendLabelStep == 0 && fits) {
                drawCanvasLayout(legendLabels[index], labelLeft, legendBaseline)
                nextLabelLeft = labelRight + legendGap
            }
        }
        drawCanvasText(
            textMeasurer = textMeasurer,
            text = displayUnits.windSpeed.label,
            x = plotLeft - 4.dp.toPx(),
            baselineY = legendBaseline,
            style = legendLabelStyle,
            anchor = CanvasTextAnchor.END,
        )

        val timeBaseline = size.height - WIND_TIME_LABEL_BOTTOM.toPx()
        val labelStepHours = timeLabelStepMinutes(
            baseMinutes = 3 * MINUTES_IN_HOUR,
            widthPerMinute = columnWidth / MINUTES_IN_HOUR,
            labelWidth = textMeasurer.measureCanvasText("00", timeLabelStyle).size.width.toFloat(),
            gap = TIME_LABEL_GAP.toPx(),
        ) / MINUTES_IN_HOUR
        chart.hours.forEachIndexed { index, hour ->
            if ((hour - chart.hours.first()) % labelStepHours != 0) return@forEachIndexed
            val x = plotLeft + index * columnWidth + columnWidth / 2f
            drawCanvasText(
                textMeasurer = textMeasurer,
                text = formatPaddedInt(hour, minimumDigits = 2),
                x = x,
                baselineY = timeBaseline,
                style = timeLabelStyle,
                anchor = CanvasTextAnchor.CENTER,
            )
        }

        // Compact right-edge markers point to representative heights where the profile contains
        // direct model data. Every value between these markers uses interpolation. Above the 10 m row
        // the lowest marker stays whole inside the plot; a plot too low for one has none.
        val lowestMarkerY = plotBottom - 1.dp.toPx() -
            if (surfaceRowHeight > 0f) MODEL_LEVEL_MARKER_HALF_HEIGHT.toPx() else 0f
        val highestMarkerY = plotTop + 1.dp.toPx()
        visibleModelLevels.filter { highestMarkerY <= lowestMarkerY }.forEach { altitudeKm ->
            val y = altitudeToY(
                altitudeKm,
                minAltitudeKm,
                effectiveTopAltitudeKm,
                plotTop,
                plotBottom,
            ).coerceIn(highestMarkerY, lowestMarkerY)
            drawModelLevelMarker(
                rightEdgeX = plotRight - 1.dp.toPx(),
                centerY = y,
                fillColor = surfaceColor,
                outlineColor = onSurfaceColor,
            )
        }

        // ── Crosshair overlay ──────────────────────────────────
        cursor?.on(size, plotLeft, bottomHeight = size.height - plotBottom)?.let { pos ->
            // In the row and its gust strip the cursor reads the exact 10 m values of the hour; below them, as
            // before, the plot bottom.
            val inSurfaceRow = isInWindSurfaceRow(pos.y, plotBottom, gustSlotBottom)
            val cx = pos.x.coerceIn(plotLeft, plotRight)
            val cy = if (inSurfaceRow) plotBottom + surfaceRowHeight / 2f else pos.y.coerceIn(plotTop, plotBottom)

            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
            drawLine(
                color = onSurfaceColor.copy(alpha = 0.5f),
                start = Offset(cx, plotTop),
                end = Offset(cx, if (inSurfaceRow) surfaceRowBottom else plotBottom),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dash,
            )
            if (!inSurfaceRow) {
                drawLine(
                    color = onSurfaceColor.copy(alpha = 0.5f),
                    start = Offset(plotLeft, cy),
                    end = Offset(plotRight, cy),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dash,
                )
            }

            val reticleR = if (inSurfaceRow) surfaceRowHeight * 0.8f else with(density) { 18.dp.toPx() }
            drawCircle(
                color = onSurfaceColor.copy(alpha = 0.7f),
                radius = reticleR,
                center = Offset(cx, cy),
                style = Stroke(width = 2.dp.toPx()),
            )
            val tick = with(density) { 4.dp.toPx() }
            for (angleDeg in listOf(0f, 90f, 180f, 270f)) {
                val rad = angleDeg * PI.toFloat() / 180f
                drawLine(
                    color = onSurfaceColor.copy(alpha = 0.7f),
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

            val altKm = yToAltitude(cy, minAltitudeKm, effectiveTopAltitudeKm, plotTop, plotBottom)
            val hourIdx = windHourIndexAtX(
                x = cx,
                plotLeft = plotLeft,
                columnWidth = columnWidth,
                hourCount = chart.hours.size,
            ) ?: return@let
            val hour = chart.hours[hourIdx]
            val hourText = "${formatPaddedInt(hour, minimumDigits = 2)}h"

            val tooltipLines = mutableListOf<String>()
            if (inSurfaceRow) {
                tooltipLines += "$hourText  $WIND_SURFACE_ROW_TITLE"
                tooltipLines += windSurfaceTooltipValue(surfaceByHour[hour], displayUnits, calmText)
                if (showGustStrip) {
                    tooltipLines += windGustTooltipValue(surfaceByHour[hour], displayUnits, gustsText)
                }
            } else {
                val sample = profileByHour[hour]?.let { profile -> interpolateWind(profile, altKm) }
                tooltipLines += "$hourText  ${formatAltitudeKm(altKm, displayUnits)}"
                if (sample != null) {
                    tooltipLines += "${formatWindSpeed(sample.speedKmh, displayUnits)}  ${sample.directionDeg.toInt()}°"
                }
            }

            val tooltipLayouts = tooltipLines.map { textMeasurer.measureCanvasText(it, tooltipStyle) }
            val lineH = tooltipLayouts.maxOf { it.size.height }.toFloat()
            val maxTextW = tooltipLayouts.maxOf { it.size.width.toFloat() }
            val padH = with(density) { 8.dp.toPx() }
            val padV = with(density) { 6.dp.toPx() }
            val ttW = maxTextW + padH * 2
            val ttH = lineH * tooltipLines.size + padV * 2
            val (ttX, ttY) = windTooltipTopLeft(
                reticle = Offset(cx, cy),
                reticleRadius = reticleR,
                tooltip = Size(ttW, ttH),
                plot = Rect(plotLeft, plotTop, plotRight, plotBottom),
                gap = 8.dp.toPx(),
                inSurfaceRow = inSurfaceRow,
            )

            drawRoundRect(
                color = gridBackgroundColor.copy(alpha = 0.92f),
                topLeft = Offset(ttX, ttY),
                size = Size(ttW, ttH),
                cornerRadius = CornerRadius(4.dp.toPx()),
            )
            drawRoundRect(
                color = onSurfaceColor.copy(alpha = 0.3f),
                topLeft = Offset(ttX, ttY),
                size = Size(ttW, ttH),
                cornerRadius = CornerRadius(4.dp.toPx()),
                style = Stroke(width = 1.dp.toPx()),
            )
            tooltipLines.forEachIndexed { idx, line ->
                drawCanvasText(
                    textMeasurer = textMeasurer,
                    text = line,
                    x = ttX + padH,
                    baselineY = ttY + padV + idx * lineH + tooltipLayouts[idx].firstBaseline,
                    style = tooltipStyle,
                )
            }
        }
    }
}

/**
 * Where the read-out of a tap goes: beside the [reticle], right or else left, inside the [plot] so it never
 * covers the altitude labels left of it. Where neither side has room it stands above or below the reticle.
 * In the 10 m row it stands just above the row.
 */
internal fun windTooltipTopLeft(
    reticle: Offset,
    reticleRadius: Float,
    tooltip: Size,
    plot: Rect,
    gap: Float,
    inSurfaceRow: Boolean,
): Offset {
    val right = reticle.x + reticleRadius + gap
    val left = reticle.x - reticleRadius - gap - tooltip.width
    val maxX = (plot.right - tooltip.width).coerceAtLeast(plot.left)
    val maxY = (plot.bottom - tooltip.height).coerceAtLeast(plot.top)
    val isBeside = right + tooltip.width <= plot.right || left >= plot.left
    val x = when {
        right + tooltip.width <= plot.right -> right
        left >= plot.left -> left
        else -> (reticle.x - tooltip.width / 2f).coerceIn(plot.left, maxX)
    }
    val y = when {
        inSurfaceRow -> (plot.bottom - tooltip.height - gap / 2f).coerceAtLeast(plot.top)
        isBeside -> (reticle.y - tooltip.height / 2f).coerceIn(plot.top, maxY)
        reticle.y - reticleRadius - gap - tooltip.height >= plot.top -> reticle.y - reticleRadius - gap - tooltip.height
        else -> (reticle.y + reticleRadius + gap).coerceAtMost(maxY)
    }
    return Offset(x, y)
}

/** Names the CCL and 0 °C lines in the altitude axis column; the labels never cover each other. */
private fun DrawScope.drawLevelMarkerLabels(
    textMeasurer: TextMeasurer,
    cclY: Float?,
    freezingLevelY: Float?,
    cclStyle: TextStyle,
    freezingStyle: TextStyle,
    plotTop: Float,
    plotBottom: Float,
    axisRight: Float,
): List<Rect> {
    val cclLayout = textMeasurer.measureCanvasText("CCL", cclStyle)
    val freezingLayout = textMeasurer.measureCanvasText("0°C", freezingStyle)
    val radius = SNOWFLAKE_RADIUS.toPx()
    val freezingTextStart = radius * 2.5f
    // 30 dp in, or further left where a larger font would reach past the axis column.
    val widest = max(cclLayout.size.width.toFloat(), freezingTextStart + freezingLayout.size.width)
    val left = min(30.dp.toPx(), axisRight - widest)
    // Both labels share one font size, so one height fits both.
    val labelHeight = max(cclLayout.size.height, freezingLayout.size.height).toFloat()
    val tops = levelLabelTops(
        lineYs = listOfNotNull(cclY, freezingLevelY),
        labelHeight = labelHeight,
        gap = 1.dp.toPx(),
        minTop = plotTop,
        maxBottom = plotBottom,
    )
    val boxes = mutableListOf<Rect>()
    if (cclY != null) {
        drawCanvasLayout(cclLayout, left, tops.first() + cclLayout.firstBaseline)
        boxes += Rect(Offset(left, tops.first()), cclLayout.size.toSize())
    }
    if (freezingLevelY != null) {
        val top = tops.last()
        drawSnowflake(
            center = Offset(left + radius, top + labelHeight / 2f),
            radius = radius,
            color = freezingStyle.color,
        )
        drawCanvasLayout(freezingLayout, left + freezingTextStart, top + freezingLayout.firstBaseline)
        boxes += Rect(left, top, left + freezingTextStart + freezingLayout.size.width, top + labelHeight)
    }
    return boxes
}

/**
 * Tops of one or two labels that name horizontal lines at [lineYs]. A label sits just above its line.
 * When two labels would cover each other, the one of the lower line moves below that line.
 */
internal fun levelLabelTops(
    lineYs: List<Float>,
    labelHeight: Float,
    gap: Float,
    minTop: Float,
    maxBottom: Float,
): List<Float> {
    require(lineYs.size <= 2)
    val maxTop = (maxBottom - labelHeight).coerceAtLeast(minTop)
    val tops = lineYs.map { y -> (y - gap - labelHeight).coerceIn(minTop, maxTop) }
    if (tops.size < 2 || abs(tops[0] - tops[1]) >= labelHeight) return tops

    val upperIndex = if (lineYs[0] <= lineYs[1]) 0 else 1
    val lowerTop = max(lineYs[1 - upperIndex] + gap, tops[upperIndex] + labelHeight).coerceAtMost(maxTop)
    val upperTop = min(tops[upperIndex], lowerTop - labelHeight)
    return if (upperIndex == 0) listOf(upperTop, lowerTop) else listOf(lowerTop, upperTop)
}

/**
 * Baselines of the altitude labels at [baselines], lowest label first. A label whose descent would reach
 * [reservedTop] (the "10 m" title) rises to end [gap] above it; it is left out (null) where it would then
 * come within [gap] of the label above it.
 */
internal fun liftedTickBaselines(
    baselines: List<Float>,
    ascent: Float,
    descent: Float,
    reservedTop: Float?,
    gap: Float,
): List<Float?> = baselines.mapIndexed { index, baseline ->
    if (reservedTop == null || baseline + descent + gap <= reservedTop) return@mapIndexed baseline
    val lifted = reservedTop - gap - descent
    val above = baselines.getOrNull(index + 1)
    lifted.takeUnless { above != null && lifted - ascent < above + descent + gap }
}

/** Drawn instead of a "❄" character, which the web font does not have. */
private fun DrawScope.drawSnowflake(center: Offset, radius: Float, color: Color) {
    val strokeWidth = radius * 0.24f
    repeat(SNOWFLAKE_ARM_COUNT) { index ->
        val angle = 2f * PI.toFloat() * index / SNOWFLAKE_ARM_COUNT + PI.toFloat() / 2f
        val fork = center + Offset(cos(angle), sin(angle)) * (radius * 0.55f)
        drawLine(color, center, center + Offset(cos(angle), sin(angle)) * radius, strokeWidth)
        listOf(angle - PI.toFloat() / 4f, angle + PI.toFloat() / 4f).forEach { branch ->
            drawLine(color, fork, fork + Offset(cos(branch), sin(branch)) * (radius * 0.4f), strokeWidth)
        }
    }
}

private fun DrawScope.drawModelLevelMarker(
    rightEdgeX: Float,
    centerY: Float,
    fillColor: Color,
    outlineColor: Color,
) {
    val width = 8.dp.toPx()
    val halfHeight = MODEL_LEVEL_MARKER_HALF_HEIGHT.toPx()
    val marker = Path().apply {
        moveTo(rightEdgeX - width, centerY)
        lineTo(rightEdgeX, centerY - halfHeight)
        lineTo(rightEdgeX, centerY + halfHeight)
        close()
    }
    drawPath(path = marker, color = fillColor)
    drawPath(
        path = marker,
        color = outlineColor.copy(alpha = 0.9f),
        style = Stroke(width = 1.25.dp.toPx()),
    )
}

private fun DrawScope.drawWindGlyph(
    centerX: Float,
    centerY: Float,
    directionDeg: Float,
    shaftLength: Float,
    speedText: String,
    textMeasurer: TextMeasurer,
    textStyle: TextStyle,
    foregroundColor: Color,
    surfaceColor: Color,
    bounds: Rect,
) {
    val arrow = windArrowPath(Offset(centerX, centerY), directionDeg, shaftLength)
    val directionX = arrow.directionX
    val directionY = arrow.directionY
    val tail = arrow.tail
    val arrowPath = arrow.path

    val labelLayout = textMeasurer.measureCanvasText(speedText, textStyle)
    val labelHorizontalPadding = 3.dp.toPx()
    val labelVerticalPadding = 1.dp.toPx()
    val labelWidth = labelLayout.size.width + labelHorizontalPadding * 2f
    val labelHeight = max(
        12.dp.toPx(),
        labelLayout.size.height + labelVerticalPadding * 2f,
    )
    val labelRadiusAlongArrow =
        abs(directionX) * labelWidth / 2f + abs(directionY) * labelHeight / 2f
    val labelGap = 1.5.dp.toPx()
    val labelCenter = Offset(
        x = tail.x - directionX * (labelRadiusAlongArrow + labelGap),
        y = tail.y - directionY * (labelRadiusAlongArrow + labelGap),
    )
    // A label at the edge of the plot stays whole inside it.
    val labelTopLeft = Offset(
        x = (labelCenter.x - labelWidth / 2f).coerceIn(bounds.left, max(bounds.left, bounds.right - labelWidth)),
        y = (labelCenter.y - labelHeight / 2f).coerceIn(bounds.top, max(bounds.top, bounds.bottom - labelHeight)),
    )
    val labelCornerRadius = CornerRadius(labelHeight / 2f, labelHeight / 2f)

    drawRoundRect(
        color = surfaceColor.copy(alpha = 0.84f),
        topLeft = labelTopLeft,
        size = Size(labelWidth, labelHeight),
        cornerRadius = labelCornerRadius,
    )
    drawRoundRect(
        color = foregroundColor.copy(alpha = 0.48f),
        topLeft = labelTopLeft,
        size = Size(labelWidth, labelHeight),
        cornerRadius = labelCornerRadius,
        style = Stroke(width = 0.75.dp.toPx()),
    )
    drawCanvasLayout(
        layout = labelLayout,
        x = labelTopLeft.x + labelWidth / 2f,
        baselineY = labelTopLeft.y + (labelHeight - labelLayout.size.height) / 2f + labelLayout.firstBaseline,
        anchor = CanvasTextAnchor.CENTER,
    )

    drawWindArrowStroke(arrowPath, foregroundColor, surfaceColor)
}

/** A wind arrow centered on its shaft; it points where the wind goes TO, opposite of the meteorological direction. */
private class WindArrow(val path: Path, val tail: Offset, val directionX: Float, val directionY: Float)

private fun DrawScope.windArrowPath(center: Offset, directionDeg: Float, shaftLength: Float): WindArrow {
    val centerX = center.x
    val centerY = center.y
    val goingToDeg = (directionDeg + 180f) % 360f
    val angleRad = (goingToDeg - 90f) * PI.toFloat() / 180f
    val directionX = cos(angleRad)
    val directionY = sin(angleRad)
    val halfLength = shaftLength / 2f

    val tip = Offset(
        x = centerX + directionX * halfLength,
        y = centerY + directionY * halfLength,
    )
    val tail = Offset(
        x = centerX - directionX * halfLength,
        y = centerY - directionY * halfLength,
    )
    val arrowHeadLength = min(6.dp.toPx(), shaftLength * 0.28f)
    val arrowAngle = PI.toFloat() / 6f
    val headOne = Offset(
        x = tip.x - cos(angleRad - arrowAngle) * arrowHeadLength,
        y = tip.y - sin(angleRad - arrowAngle) * arrowHeadLength,
    )
    val headTwo = Offset(
        x = tip.x - cos(angleRad + arrowAngle) * arrowHeadLength,
        y = tip.y - sin(angleRad + arrowAngle) * arrowHeadLength,
    )
    val arrowPath = Path().apply {
        moveTo(tail.x, tail.y)
        lineTo(tip.x, tip.y)
        moveTo(headOne.x, headOne.y)
        lineTo(tip.x, tip.y)
        lineTo(headTwo.x, headTwo.y)
    }
    return WindArrow(arrowPath, tail, directionX, directionY)
}

private fun DrawScope.drawWindArrowStroke(path: Path, foregroundColor: Color, surfaceColor: Color) {
    drawPath(
        path = path,
        color = surfaceColor.copy(alpha = 0.9f),
        style = Stroke(
            width = 3.75.dp.toPx(),
            cap = StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        ),
    )
    drawPath(
        path = path,
        color = foregroundColor,
        style = Stroke(
            width = 1.35.dp.toPx(),
            cap = StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        ),
    )
}

/** A settled abbreviation, the same in every language. */
private const val WIND_SURFACE_ROW_TITLE = "10 m"

/**
 * The row of the forecast 10 m wind under the plot. Each hour column is tinted by its 10 m speed on the
 * scale of the chart; for each glyph column above, an arrow at the same x and the speed beside it, a dash
 * without a value, and calm as a word, or "0" where the word does not fit; see [placeWindSurfaceRowTexts].
 */
private fun DrawScope.drawWindSurfaceRow(
    hours: List<Int>,
    surfaceByHour: Map<Int, WindSurfaceSample>,
    hourClusters: List<WindHourCluster>,
    plotLeft: Float,
    plotRight: Float,
    rowTop: Float,
    rowHeight: Float,
    columnWidth: Float,
    displayUnits: DisplayUnits,
    calmText: String,
    textLayout: (String) -> TextLayoutResult,
    foregroundColor: Color,
    surfaceColor: Color,
    noValueColor: Color,
    outlineColor: Color,
) {
    // A 1 dp gap in the surface color parts the row from the plot without a drawn line.
    val gap = 1.dp.toPx()
    hours.forEachIndexed { index, hour ->
        val speed = surfaceByHour[hour]?.speedKmh
        val x = plotLeft + index * columnWidth
        drawRect(
            color = speed?.let(::windSpeedBgColor) ?: noValueColor,
            topLeft = Offset(x, rowTop + gap),
            size = Size(columnWidth, rowHeight - gap),
        )
        val alpha = if ((hour - hours.first()) % 3 == 0) 0.5f else 0.22f
        drawLine(outlineColor.copy(alpha = alpha), Offset(x, rowTop), Offset(x, rowTop + rowHeight), 1.dp.toPx())
    }

    val rowCenterY = rowTop + rowHeight / 2f
    val shaftLength = WIND_SURFACE_ARROW_LENGTH.toPx()
    val cells = hourClusters.map { cluster ->
        cluster to windSurfaceRowCell(surfaceByHour[hours[cluster.representativeIndex]], displayUnits, calmText)
    }
    val slots = cells.map { (cluster, cell) ->
        WindSurfaceRowSlot(
            centerX = plotLeft + cluster.centerColumn * columnWidth,
            texts = cell.texts,
            hasArrow = cell.arrowDirectionDeg != null,
        )
    }
    val texts = placeWindSurfaceRowTexts(
        slots = slots,
        textWidth = { text -> textLayout(text).size.width.toFloat() },
        arrowLength = shaftLength,
        gap = 2.dp.toPx(),
        plotLeft = plotLeft,
        plotRight = plotRight,
    )
    cells.forEachIndexed { index, (_, cell) ->
        val direction = cell.arrowDirectionDeg
        if (direction != null) {
            val arrow = windArrowPath(Offset(slots[index].centerX, rowCenterY), direction, shaftLength)
            drawWindArrowStroke(arrow.path, foregroundColor, surfaceColor)
        }
        val text = texts[index].text ?: return@forEachIndexed
        val layout = textLayout(text)
        drawCanvasLayout(layout, texts[index].left, rowCenterY - layout.size.height / 2f + layout.firstBaseline)
    }
}

/**
 * The strip of the forecast 10 m gusts under the 10 m row: each hour column in the color of its gust on the
 * scale of the chart, hatched in grey where the hour has no gust value.
 */
private fun DrawScope.drawWindGustStrip(
    hours: List<Int>,
    surfaceByHour: Map<Int, WindSurfaceSample>,
    plotLeft: Float,
    top: Float,
    height: Float,
    columnWidth: Float,
    missingDataColors: MissingDataColors,
) {
    hours.forEachIndexed { index, hour ->
        val left = plotLeft + index * columnWidth
        val color = windGustStripColor(surfaceByHour[hour]?.gustKmh)
        if (color != null) {
            drawRect(color = color, topLeft = Offset(left, top), size = Size(columnWidth, height))
        } else {
            val column = Rect(left, top, left + columnWidth, top + height)
            drawMissingData(column, plotLeft, missingDataColors, WIND_GUST_HATCH_STEP)
        }
    }
}

/** Background color for interpolated wind samples. */
private fun windSpeedBgColor(speedKmh: Float): Color {
    return windSpeedColor(speedKmh).copy(alpha = 0.68f)
}

private fun altitudeToY(
    altitudeKm: Float,
    minAltitudeKm: Float,
    maxAltitudeKm: Float,
    plotTop: Float,
    plotBottom: Float,
): Float {
    val normalizedAltitude = (altitudeKm - minAltitudeKm) / (maxAltitudeKm - minAltitudeKm)
    return plotBottom - normalizedAltitude * (plotBottom - plotTop)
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

private const val WIND_MIN_VISIBLE_ALTITUDE_RANGE_KM = 0.75f
private val WIND_AXIS_WIDTH = 60.dp
private val SNOWFLAKE_RADIUS = 4.5.sp
private const val SNOWFLAKE_ARM_COUNT = 6
private val WIND_SURFACE_ROW_HEIGHT = 14.dp
private val WIND_SURFACE_ARROW_LENGTH = 10.dp

/** The gust strip: a 1 dp gap under the 10 m row and the 6 dp strip, so the chart grows by 7 dp. */
private val WIND_GUST_STRIP_GAP = 1.dp
private val WIND_GUST_STRIP_HEIGHT = 6.dp
private val WIND_GUST_SLOT_HEIGHT = WIND_GUST_STRIP_GAP + WIND_GUST_STRIP_HEIGHT

private val WIND_GUST_HATCH_STEP = 4.dp

/** Where the gust label starts in the axis column, the same as the "10 m" title above it. */
private val WIND_GUST_LABEL_START = 8.dp

/** Space the gust label leaves before the plot. */
private val WIND_GUST_LABEL_END_MARGIN = 4.dp
private val MODEL_LEVEL_MARKER_HALF_HEIGHT = 4.dp

@Preview(name = "Wind Default", showBackground = true, widthDp = 420, heightDp = 720)
@Composable
private fun WindForecastViewPreview() {
    CloudbasePredictorTheme {
        WindForecastView(
            strings = ForecastPreviewData.chartStrings,
            uiState = ForecastPreviewData.stateForMode(ForecastMode.WIND),
        )
    }
}

@Preview(name = "Wind Zoomed Out", showBackground = true, widthDp = 420, heightDp = 720)
@Composable
private fun WindForecastViewZoomedOutPreview() {
    CloudbasePredictorTheme {
        WindForecastView(
            strings = ForecastPreviewData.chartStrings,
            uiState = ForecastPreviewData.stateForMode(
                mode = ForecastMode.WIND,
                topAltitudeKm = 6.5f,
            ),
        )
    }
}

@Preview(
    name = "Wind Dark",
    showBackground = true,
    widthDp = 420,
    heightDp = 720,
)
@Composable
private fun WindForecastViewDarkPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        WindForecastView(
            strings = ForecastPreviewData.chartStrings,
            uiState = ForecastPreviewData.stateForMode(ForecastMode.WIND),
        )
    }
}

@Preview(name = "Wind No Data", showBackground = true, widthDp = 420, heightDp = 720)
@Composable
private fun WindForecastViewNoDataPreview() {
    CloudbasePredictorTheme {
        WindForecastView(
            strings = ForecastPreviewData.chartStrings,
            uiState = ForecastPreviewData.windWithoutLevelsState,
        )
    }
}

@Preview(name = "Wind Narrow Phone", showBackground = true, widthDp = 320, heightDp = 640)
@Composable
private fun WindForecastViewNarrowPreview() {
    CloudbasePredictorTheme {
        WindForecastView(
            strings = ForecastPreviewData.chartStrings,
            uiState = ForecastPreviewData.stateForMode(ForecastMode.WIND),
        )
    }
}

/** A forecast saved before gusts were requested: no gust strip, the chart keeps its old height. */
@Preview(name = "Wind Saved Without Gusts (No Strip)", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun WindForecastViewWithoutGustsPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        WindForecastView(
            strings = ForecastPreviewData.chartStrings,
            uiState = ForecastPreviewData.windWithoutGustsState,
        )
    }
}

@Preview(name = "Wind Gusts Partly Missing", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun WindForecastViewPartlyGustyPreview() {
    CloudbasePredictorTheme {
        WindForecastView(
            strings = ForecastPreviewData.chartStrings,
            uiState = ForecastPreviewData.windPartlyGustyState,
        )
    }
}

@Preview(name = "Wind Gusts Partly Missing Dark", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun WindForecastViewPartlyGustyDarkPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        WindForecastView(
            strings = ForecastPreviewData.chartStrings,
            uiState = ForecastPreviewData.windPartlyGustyState,
        )
    }
}

@Preview(name = "Wind with missing foehn data", showBackground = true, widthDp = 420, heightDp = 720)
@Composable
private fun WindForecastViewFoehnPreview() {
    CloudbasePredictorTheme {
        WindForecastView(
            strings = ForecastPreviewData.chartStrings,
            uiState = ForecastFoehnPreviewData.readyState(ForecastMode.WIND, selectedDayIndex = 4),
        )
    }
}
