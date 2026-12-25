@file:Suppress("MagicNumber")

package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The top edge of [shape], left to right, sampled every few pixels. It rises from the base at both ends to a rounded
 * shoulder, reaching a little beyond the outer hours, passes the top of every hour at its middle and eases from one
 * hour to the next, so a taller hour rises from its neighbours as one cumulus instead of a tower. Rounded bumps with
 * notches between them give it a cumulus top.
 */
internal fun thermicCloudTopOutline(shape: ThermicCloudShape, metrics: ThermicCloudMetrics): List<Offset> {
    val columns = shape.columns
    val first = columns.first()
    val last = columns.last()
    val leftEdge = first.left - min(metrics.edgeOverhangPx, (first.right - first.left) * EDGE_OVERHANG_SHARE)
    val rightEdge = last.right + min(metrics.edgeOverhangPx, (last.right - last.left) * EDGE_OVERHANG_SHARE)
    val sampleCount = max(2, ceil((rightEdge - leftEdge) / OUTLINE_STEP_PX).toInt())
    return (0..sampleCount).map { sample ->
        val x = leftEdge + (rightEdge - leftEdge) * sample / sampleCount
        Offset(x, outlineY(x, columns, metrics, leftEdge, rightEdge))
    }
}

private fun outlineY(
    x: Float,
    columns: List<ThermicCloudColumn>,
    metrics: ThermicCloudMetrics,
    leftEdge: Float,
    rightEdge: Float,
): Float {
    val column = columns.firstOrNull { x < it.right } ?: columns.last()
    val firstCenter = columns.first().center
    val lastCenter = columns.last().center
    // Toward the outer ends the bumps fade out, so the shoulder stays round.
    val endFade: Float
    val envelopeY = when {
        x <= firstCenter -> {
            endFade = ((x - leftEdge) / (firstCenter - leftEdge)).coerceIn(0f, 1f)
            columns.first().shoulderY(endFade, firstCenter - leftEdge)
        }
        x >= lastCenter -> {
            endFade = ((rightEdge - x) / (rightEdge - lastCenter)).coerceIn(0f, 1f)
            columns.last().shoulderY(endFade, rightEdge - lastCenter)
        }
        else -> {
            endFade = 1f
            val index = columns.indexOfLast { it.center <= x }
            val from = columns[index]
            val to = columns[index + 1]
            val progress = (x - from.center) / (to.center - from.center)
            from.topY + (to.topY - from.topY) * (1f - cos(PI.toFloat() * progress)) / 2f
        }
    }
    val bumpDepth = min(metrics.bumpDepthPx, (column.baseY - column.topY) * BUMP_DEPTH_SHARE)
    // An odd count puts a bump, not a notch, at the middle of the hour, where the outline reaches its top.
    val bumpCount = 2 * max(0, ((column.right - column.left) / metrics.bumpWidthPx - 1f).div(2f).roundToInt()) + 1
    val bumpWidth = (column.right - column.left) / bumpCount
    val bumpPosition = (x - column.left) / bumpWidth
    val bumpPhase = bumpPosition - floor(bumpPosition)
    // Round bumps with sharp notches between them, as cumulus look.
    val notch = bumpDepth * (1f - sqrt(sin(PI.toFloat() * bumpPhase).coerceAtLeast(0f)))
    return min(envelopeY + notch * endFade, column.baseY - 1f)
}

private val ThermicCloudColumn.center: Float get() = (left + right) / 2f

/**
 * The rounded end of a cloud, from its outer edge at [progress] 0 to the middle of the hour at 1, over [width]
 * pixels. The top is a round cap at most about as tall as it is wide; a taller cloud rises to it in a steep side that
 * leans a little inward, so a narrow deep hour reads as a cumulus tower, neither a pill nor a spike.
 */
private fun ThermicCloudColumn.shoulderY(progress: Float, width: Float): Float {
    val height = baseY - topY
    val capHeight = min(height, width * CAP_ASPECT)
    val sideHeight = height - capHeight
    val inset = if (sideHeight > 0f) SIDE_INSET_SHARE else 0f
    return if (progress < inset) {
        baseY - sideHeight * progress / inset
    } else {
        val rest = 1f - (progress - inset) / (1f - inset)
        topY + capHeight * (1f - sqrt(1f - rest * rest))
    }
}

/** The outline of [shape]: a flat bottom at the base of each hour, steps where the base changes, and its top edge. */
internal fun thermicCloudPath(shape: ThermicCloudShape, metrics: ThermicCloudMetrics): Path {
    val columns = shape.columns
    val top = thermicCloudTopOutline(shape, metrics)
    return Path().apply {
        moveTo(top.first().x, columns.first().baseY)
        top.forEach { point -> lineTo(point.x, point.y) }
        lineTo(top.last().x, columns.last().baseY)
        for (index in columns.lastIndex downTo 1) {
            lineTo(columns[index].left, columns[index].baseY)
            lineTo(columns[index].left, columns[index - 1].baseY)
        }
        close()
    }
}

private const val EDGE_OVERHANG_SHARE = 0.3f
private const val BUMP_DEPTH_SHARE = 0.45f
private const val OUTLINE_STEP_PX = 2f
private const val CAP_ASPECT = 0.9f
private const val SIDE_INSET_SHARE = 0.2f
