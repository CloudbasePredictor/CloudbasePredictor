@file:Suppress("FunctionNaming", "MagicNumber")

package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.screens.forecast.ThermicSlotDiagnostics
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlin.math.min

/**
 * Where the plot of the thermic chart lies on the canvas and how heights and hours map onto it. Every layer of the
 * chart (the cumulus here, others later) draws from the same geometry.
 */
internal data class ThermicChartGeometry(
    val plotLeft: Float,
    val plotTop: Float,
    val plotRight: Float,
    val plotBottom: Float,
    val columnWidth: Float,
    val minAltitudeKm: Float,
    val maxAltitudeKm: Float,
) {
    fun columnLeft(index: Int): Float = plotLeft + index * columnWidth

    fun altitudeToY(altitudeKm: Float): Float {
        val normalizedAltitude = (altitudeKm - minAltitudeKm) / (maxAltitudeKm - minAltitudeKm)
        return plotBottom - normalizedAltitude * (plotBottom - plotTop)
    }
}

/** A drawn cumulus, from the cloud base to the moist top, or the dashed mark "cumulus possible". */
internal enum class ThermicCloudKind { CUMULUS, POSSIBLE }

/** One hour of a cloud on the canvas: [topY] is the highest point of its rounded top, above [baseY]. */
internal data class ThermicCloudColumn(
    val left: Float,
    val right: Float,
    val baseY: Float,
    val topY: Float,
)

/** Neighbouring hours of one kind whose clouds overlap in height, drawn as one outline. */
internal data class ThermicCloudShape(
    val kind: ThermicCloudKind,
    val columns: List<ThermicCloudColumn>,
)

/** Sizes of the cloud drawing in pixels. */
internal data class ThermicCloudMetrics(
    /** A drawn cumulus is never thinner than this, so a thin layer stays visible. */
    val minCumulusHeightPx: Float,
    /** Height of the mark "cumulus possible"; fixed and small, because its cloud top is not known. */
    val possibleHeightPx: Float,
    /** Depth of the rounded bumps of the cloud top. */
    val bumpDepthPx: Float,
    /** About this wide each bump; a wide hour gets several. */
    val bumpWidthPx: Float,
    /** The rounded ends of a cloud reach at most this far beyond its outer hours. */
    val edgeOverhangPx: Float,
)

internal fun DrawScope.thermicCloudMetrics(): ThermicCloudMetrics = ThermicCloudMetrics(
    minCumulusHeightPx = THERMIC_CUMULUS_MIN_HEIGHT.toPx(),
    possibleHeightPx = THERMIC_CUMULUS_POSSIBLE_HEIGHT.toPx(),
    bumpDepthPx = THERMIC_CLOUD_BUMP_DEPTH.toPx(),
    bumpWidthPx = THERMIC_CLOUD_BUMP_WIDTH.toPx(),
    edgeOverhangPx = THERMIC_CLOUD_EDGE_OVERHANG.toPx(),
)

/**
 * The clouds of the chart, one entry of [diagnostics] per displayed column. A column with a cloud base gets a
 * cumulus; one with only the mark gets the outline "cumulus possible". Heights outside the plot are left for the
 * clipping of the drawing.
 */
internal fun buildThermicCloudShapes(
    diagnostics: List<ThermicSlotDiagnostics?>,
    geometry: ThermicChartGeometry,
    metrics: ThermicCloudMetrics,
): List<ThermicCloudShape> {
    val shapes = mutableListOf<ThermicCloudShape>()
    var runKind: ThermicCloudKind? = null
    val run = mutableListOf<ThermicCloudColumn>()

    fun closeRun() {
        val kind = runKind
        if (kind != null && run.isNotEmpty()) shapes += ThermicCloudShape(kind, run.toList())
        run.clear()
        runKind = null
    }

    diagnostics.forEachIndexed { index, diag ->
        val cloud = diag?.let { cloudColumn(it, index, geometry, metrics) }
        if (cloud == null) {
            closeRun()
            return@forEachIndexed
        }
        val (kind, column) = cloud
        val previous = run.lastOrNull()
        if (kind != runKind || (previous != null && !previous.overlapsInHeight(column))) closeRun()
        runKind = kind
        run += column
    }
    closeRun()
    return shapes
}

private fun cloudColumn(
    diag: ThermicSlotDiagnostics,
    index: Int,
    geometry: ThermicChartGeometry,
    metrics: ThermicCloudMetrics,
): Pair<ThermicCloudKind, ThermicCloudColumn>? {
    val left = geometry.columnLeft(index)
    val right = left + geometry.columnWidth
    val cloudBaseKm = diag.cloudBaseKm
    val possibleKm = diag.cumulusPossibleKm
    return when {
        cloudBaseKm != null -> {
            val baseY = geometry.altitudeToY(cloudBaseKm).coerceAtMost(geometry.plotBottom)
            val cloudTopKm = diag.moistEquilibriumTopKm?.coerceAtLeast(cloudBaseKm) ?: cloudBaseKm
            val topY = min(geometry.altitudeToY(cloudTopKm), baseY - metrics.minCumulusHeightPx)
            ThermicCloudKind.CUMULUS to ThermicCloudColumn(left, right, baseY, topY)
        }
        possibleKm != null -> {
            val baseY = geometry.altitudeToY(possibleKm).coerceAtMost(geometry.plotBottom)
            ThermicCloudKind.POSSIBLE to ThermicCloudColumn(left, right, baseY, baseY - metrics.possibleHeightPx)
        }
        else -> null
    }
}

/** Two hours share an outline only when their clouds overlap in height; otherwise the outline would cross itself. */
private fun ThermicCloudColumn.overlapsInHeight(other: ThermicCloudColumn): Boolean =
    topY < other.baseY && other.topY < baseY

/** Colors of the clouds; the fill is lit from above. */
internal data class ThermicCloudColors(
    val fillTop: Color,
    val fillBottom: Color,
    val outline: Color,
    val halo: Color,
)

/** [halo] is the color behind the clouds, the plot background on the chart. */
@Composable
internal fun thermicCloudColors(halo: Color = MaterialTheme.colorScheme.surface): ThermicCloudColors {
    val surface = MaterialTheme.colorScheme.surface
    return if (surface.luminance() < 0.5f) {
        ThermicCloudColors(
            fillTop = Color(0xFFDFE8F0),
            fillBottom = Color(0xFF7E8FA0),
            outline = Color(0xFFD5E0EA),
            halo = halo,
        )
    } else {
        ThermicCloudColors(
            fillTop = Color(0xFFFFFFFF),
            fillBottom = Color(0xFFA9B9C9),
            outline = Color(0xFF5D7489),
            halo = halo,
        )
    }
}

/** Draws the clouds of the chart inside the plot; a cloud above the visible top is cut there. */
internal fun DrawScope.drawThermicClouds(
    shapes: List<ThermicCloudShape>,
    geometry: ThermicChartGeometry,
    colors: ThermicCloudColors,
) {
    if (shapes.isEmpty()) return
    val metrics = thermicCloudMetrics()
    clipRect(
        left = geometry.plotLeft,
        top = geometry.plotTop,
        right = geometry.plotRight,
        bottom = geometry.plotBottom,
    ) {
        shapes.forEach { shape -> drawThermicCloudShape(shape, metrics, colors) }
    }
}

internal fun DrawScope.drawThermicCloudShape(
    shape: ThermicCloudShape,
    metrics: ThermicCloudMetrics,
    colors: ThermicCloudColors,
) {
    val path = thermicCloudPath(shape, metrics)
    when (shape.kind) {
        ThermicCloudKind.CUMULUS -> {
            drawPath(
                path = path,
                brush = Brush.verticalGradient(
                    colors = listOf(colors.fillTop, colors.fillBottom),
                    startY = shape.columns.minOf { it.topY },
                    endY = shape.columns.maxOf { it.baseY },
                ),
            )
            drawPath(
                path = path,
                color = colors.outline,
                style = Stroke(width = 1.3.dp.toPx(), join = StrokeJoin.Round),
            )
        }
        ThermicCloudKind.POSSIBLE -> {
            val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
            // A light edge under the dashes keeps the outline readable over the colored cells.
            drawPath(
                path = path,
                color = colors.halo.copy(alpha = 0.75f),
                style = Stroke(width = 3.4.dp.toPx(), join = StrokeJoin.Round, pathEffect = dash),
            )
            drawPath(
                path = path,
                color = colors.outline,
                style = Stroke(width = 1.4.dp.toPx(), join = StrokeJoin.Round, pathEffect = dash),
            )
        }
    }
}

/** A small cloud of [kind] for the legend of the help. */
@Composable
internal fun ThermicCloudLegendIcon(kind: ThermicCloudKind, modifier: Modifier = Modifier) {
    val colors = thermicCloudColors()
    Canvas(modifier = modifier.width(36.dp).height(18.dp)) {
        val metrics = thermicCloudMetrics().copy(bumpWidthPx = size.width / 3f, edgeOverhangPx = 0f)
        val baseY = size.height - 1.dp.toPx()
        val shape = ThermicCloudShape(
            kind = kind,
            columns = listOf(
                ThermicCloudColumn(left = 1.dp.toPx(), right = size.width / 2f, baseY = baseY, topY = 4.dp.toPx()),
                ThermicCloudColumn(
                    left = size.width / 2f,
                    right = size.width - 1.dp.toPx(),
                    baseY = baseY,
                    topY = 1.dp.toPx(),
                ),
            ),
        )
        drawThermicCloudShape(shape, metrics.copy(bumpDepthPx = 5.dp.toPx()), colors)
    }
}

private val THERMIC_CUMULUS_MIN_HEIGHT: Dp = 8.dp
private val THERMIC_CUMULUS_POSSIBLE_HEIGHT: Dp = 22.dp
private val THERMIC_CLOUD_BUMP_DEPTH: Dp = 10.dp
private val THERMIC_CLOUD_BUMP_WIDTH: Dp = 22.dp
private val THERMIC_CLOUD_EDGE_OVERHANG: Dp = 6.dp

@Preview(name = "Thermic cloud legend", showBackground = true)
@Composable
private fun ThermicCloudLegendIconPreview() {
    CloudbasePredictorTheme {
        Surface {
            Column(modifier = Modifier.padding(8.dp)) {
                ThermicCloudLegendIcon(kind = ThermicCloudKind.CUMULUS)
                ThermicCloudLegendIcon(kind = ThermicCloudKind.POSSIBLE)
            }
        }
    }
}
