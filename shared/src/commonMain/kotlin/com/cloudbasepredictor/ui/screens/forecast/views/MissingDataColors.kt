package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.floor

/** The grey hatching of a value that the model does not give, so that it does not read as zero. */
internal class MissingDataColors(val background: Color, val line: Color)

internal fun ColorScheme.missingDataColors() = MissingDataColors(
    background = lerp(surface, onSurface, HATCH_BACKGROUND_TINT),
    line = lerp(surface, onSurface, HATCH_LINE_TINT),
)

/** Hatches one column; [patternLeft] is the same for all columns, so that the pattern runs across neighbours. */
internal fun DrawScope.drawMissingData(
    rect: Rect,
    patternLeft: Float,
    colors: MissingDataColors,
    step: Dp = HATCH_STEP,
) {
    val stepPx = step.toPx()
    drawRect(color = colors.background, topLeft = rect.topLeft, size = rect.size)
    // Lines rising to the right at 45°, clipped to this column.
    clipRect(rect.left, rect.top, rect.right, rect.bottom) {
        var x = floor((rect.left - rect.height - patternLeft) / stepPx) * stepPx + patternLeft
        while (x < rect.right) {
            drawLine(colors.line, Offset(x, rect.bottom), Offset(x + rect.height, rect.top), 1.dp.toPx())
            x += stepPx
        }
    }
}

private const val HATCH_BACKGROUND_TINT = 0.1f
private const val HATCH_LINE_TINT = 0.3f
private val HATCH_STEP = 8.dp
