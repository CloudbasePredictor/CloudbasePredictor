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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.altitudeAxisUnitLabel
import com.cloudbasepredictor.data.units.formatAltitudeAxisValue
import com.cloudbasepredictor.data.units.formatAltitudeKm
import com.cloudbasepredictor.data.units.formatWindSpeed
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_CHART_CANVAS
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_RENDERER_DESCRIPTION
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_TIME_AXIS
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_VIEW
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.WindForecastChartUiModel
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
) {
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
            onVisibleTopAltitudeChange = onVisibleTopAltitudeChange,
            overlayBackHandler = overlayBackHandler,
            description = description,
            modifier = Modifier.fillMaxSize(),
        )
        if (uiState.windChart.cells.isEmpty()) {
            ForecastInformationView(message = strings.windNoData)
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(WIND_TIME_AXIS_HEIGHT)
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
    onVisibleTopAltitudeChange: (Float) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    overlayBackHandler: ForecastOverlayBackHandler,
) {
    val density = LocalDensity.current
    val axisLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val surfaceColor = MaterialTheme.colorScheme.surface
    val gridBackgroundColor = lerp(
        start = MaterialTheme.colorScheme.surface,
        stop = MaterialTheme.colorScheme.onSurface,
        fraction = 0.035f,
    )
    val outlineColor = MaterialTheme.colorScheme.outlineVariant

    val textMeasurer = rememberTextMeasurer()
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
            fontSize = 9.sp,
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
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
    val timeLabelStyle = remember(axisLabelColor) {
        TextStyle(
            color = axisLabelColor,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
    val cclLabelStyle = remember {
        TextStyle(
            color = Color(0xFFFF8C00),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
    val freezingLabelStyle = remember {
        TextStyle(
            color = Color(0xFF00BCD4),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
    var crosshairPos by remember { mutableStateOf<Offset?>(null) }
    val latestVisibleTopAltitudeKm = rememberUpdatedState(visibleTopAltitudeKm)

    // Back dismisses the tap overlay (crosshair tooltip) first, before navigating away.
    overlayBackHandler(crosshairPos != null) {
        crosshairPos = null
    }

    Canvas(
        modifier = modifier
            .testTag(WIND_CHART_CANVAS)
            .semantics {
                contentDescription = description
                stateDescription = if (crosshairPos != null) "cursor" else "idle"
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        crosshairPos = down.position
                        do {
                            val event = awaitPointerEvent()
                            val primary = event.changes.firstOrNull() ?: break
                            if (primary.pressed && event.changes.size == 1) {
                                crosshairPos = primary.position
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
        drawRect(
            color = surfaceColor,
            size = size,
        )

        val axisWidth = with(density) { WIND_AXIS_WIDTH.toPx() }
        val bottomAxisHeight = with(density) { WIND_BOTTOM_AXIS_HEIGHT.toPx() }
        val arrowSizePx = with(density) { 48.dp.toPx() }

        val plotLeft = axisWidth
        val plotTop = 0f
        val plotRight = size.width
        val plotBottom = size.height - bottomAxisHeight
        val plotWidth = plotRight - plotLeft
        val plotHeight = plotBottom - plotTop

        val minAltitudeKm = elevationKm
        val effectiveTopAltitudeKm = max(
            elevationKm + visibleTopAltitudeKm,
            minAltitudeKm + WIND_MIN_VISIBLE_ALTITUDE_RANGE_KM,
        )

        if (plotWidth <= 0f || plotHeight <= 0f || chart.hours.isEmpty()) {
            return@Canvas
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
        val hourCluster = max(1, ceil(arrowSizePx * 1.1f / columnWidth).toInt())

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
                )
            }
        }

        // Axis labels
        fun tickLabelBaseline(altKm: Float): Float = altitudeToY(
            altKm, minAltitudeKm, effectiveTopAltitudeKm, plotTop, plotBottom,
        ) + with(density) { 12.sp.toPx() } * 0.35f

        val unitLabelBaseline = plotTop + with(density) { 11.sp.toPx() } + 4.dp.toPx()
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
        }.forEach { altKm ->
            drawCanvasText(
                textMeasurer = textMeasurer,
                text = formatAltitudeAxisValue(altKm, displayUnits),
                x = 8.dp.toPx(),
                baselineY = tickLabelBaseline(altKm),
                style = axisLabelStyle,
            )
        }

        // Wind speed color legend and time axis at bottom.
        val legendSteps = listOf(0f, 5f, 10f, 15f, 20f, 30f, 40f, 50f, 60f)
        val legendY = plotBottom + 4.dp.toPx()
        val swatchH = 6.dp.toPx()
        val legendItemWidth = (plotWidth) / legendSteps.size
        val legendBaseline = legendY + swatchH + with(density) { 9.sp.toPx() } + 1.dp.toPx()
        legendSteps.forEachIndexed { index, speedKmh ->
            val lx = plotLeft + index * legendItemWidth
            val swatchW = legendItemWidth * 0.6f
            drawRoundRect(
                color = windSpeedColor(speedKmh).copy(alpha = 0.92f),
                topLeft = Offset(lx + (legendItemWidth - swatchW) / 2f, legendY),
                size = Size(swatchW, swatchH),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            )
            drawCanvasText(
                textMeasurer = textMeasurer,
                text = formatWindSpeed(speedKmh, displayUnits, withUnit = false),
                x = lx + legendItemWidth / 2f,
                baselineY = legendBaseline,
                style = legendLabelStyle,
                anchor = CanvasTextAnchor.CENTER,
            )
        }
        drawCanvasText(
            textMeasurer = textMeasurer,
            text = displayUnits.windSpeed.label,
            x = plotLeft - 20.dp.toPx(),
            baselineY = legendBaseline,
            style = legendLabelStyle,
            anchor = CanvasTextAnchor.CENTER,
        )

        val timeBaseline = size.height - 4.dp.toPx()
        chart.hours.forEachIndexed { index, hour ->
            if ((hour - chart.hours.first()) % 3 != 0) return@forEachIndexed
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

        drawLevelMarkerLabels(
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
        )

        // Compact right-edge markers point to representative heights where the profile contains
        // direct model data. Every value between these markers uses interpolation.
        visibleModelLevels.forEach { altitudeKm ->
            val y = altitudeToY(
                altitudeKm,
                minAltitudeKm,
                effectiveTopAltitudeKm,
                plotTop,
                plotBottom,
            ).coerceIn(plotTop + 1.dp.toPx(), plotBottom - 1.dp.toPx())
            drawModelLevelMarker(
                rightEdgeX = plotRight - 1.dp.toPx(),
                centerY = y,
                fillColor = surfaceColor,
                outlineColor = onSurfaceColor,
            )
        }

        // ── Crosshair overlay ──────────────────────────────────
        crosshairPos?.let { pos ->
            val cx = pos.x.coerceIn(plotLeft, plotRight)
            val cy = pos.y.coerceIn(plotTop, plotBottom)

            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
            drawLine(
                color = onSurfaceColor.copy(alpha = 0.5f),
                start = Offset(cx, plotTop),
                end = Offset(cx, plotBottom),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dash,
            )
            drawLine(
                color = onSurfaceColor.copy(alpha = 0.5f),
                start = Offset(plotLeft, cy),
                end = Offset(plotRight, cy),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dash,
            )

            val reticleR = with(density) { 18.dp.toPx() }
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
            val sample = profileByHour[hour]?.let { profile ->
                interpolateWind(profile, altKm)
            }

            val tooltipLines = mutableListOf<String>()
            tooltipLines += "${formatPaddedInt(hour, minimumDigits = 2)}h  ${formatAltitudeKm(altKm, displayUnits)}"
            if (sample != null) {
                tooltipLines += "${formatWindSpeed(sample.speedKmh, displayUnits)}  ${sample.directionDeg.toInt()}°"
            }

            val tooltipLayouts = tooltipLines.map { textMeasurer.measureCanvasText(it, tooltipStyle) }
            val lineH = with(density) { 12.sp.toPx() } * 1.3f
            val maxTextW = tooltipLayouts.maxOf { it.size.width.toFloat() }
            val padH = with(density) { 8.dp.toPx() }
            val padV = with(density) { 6.dp.toPx() }
            val ttW = maxTextW + padH * 2
            val ttH = lineH * tooltipLines.size + padV * 2
            val ttX = if (cx + reticleR + ttW + 8.dp.toPx() < plotRight)
                cx + reticleR + 8.dp.toPx()
            else
                cx - reticleR - ttW - 8.dp.toPx()
            val ttY = (cy - ttH / 2f).coerceIn(plotTop, plotBottom - ttH)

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
                    baselineY = ttY + padV + (idx + 1) * lineH - lineH * 0.15f,
                    style = tooltipStyle,
                )
            }
        }
    }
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
) {
    val left = 30.dp.toPx()
    val cclLayout = textMeasurer.measureCanvasText("CCL", cclStyle)
    val freezingLayout = textMeasurer.measureCanvasText("0°C", freezingStyle)
    // Both labels share one font size, so one height fits both.
    val labelHeight = max(cclLayout.size.height, freezingLayout.size.height).toFloat()
    val tops = levelLabelTops(
        lineYs = listOfNotNull(cclY, freezingLevelY),
        labelHeight = labelHeight,
        gap = 1.dp.toPx(),
        minTop = plotTop,
        maxBottom = plotBottom,
    )
    if (cclY != null) {
        drawText(textLayoutResult = cclLayout, topLeft = Offset(left, tops.first()))
    }
    if (freezingLevelY != null) {
        val radius = SNOWFLAKE_RADIUS.toPx()
        val top = tops.last()
        drawSnowflake(
            center = Offset(left + radius, top + labelHeight / 2f),
            radius = radius,
            color = freezingStyle.color,
        )
        drawText(textLayoutResult = freezingLayout, topLeft = Offset(left + radius * 2.5f, top))
    }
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
    val halfHeight = 4.dp.toPx()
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
) {
    // Arrow points in the direction the wind is going TO (opposite of "from")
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
    val labelTopLeft = Offset(
        x = labelCenter.x - labelWidth / 2f,
        y = labelCenter.y - labelHeight / 2f,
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
    drawText(
        textLayoutResult = labelLayout,
        topLeft = Offset(
            x = labelCenter.x - labelLayout.size.width / 2f,
            y = labelCenter.y - labelLayout.size.height / 2f,
        ),
    )

    drawPath(
        path = arrowPath,
        color = surfaceColor.copy(alpha = 0.9f),
        style = Stroke(
            width = 3.75.dp.toPx(),
            cap = StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        ),
    )
    drawPath(
        path = arrowPath,
        color = foregroundColor,
        style = Stroke(
            width = 1.35.dp.toPx(),
            cap = StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        ),
    )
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
private val WIND_BOTTOM_AXIS_HEIGHT = 48.dp
private val WIND_TIME_AXIS_HEIGHT = 16.dp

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
