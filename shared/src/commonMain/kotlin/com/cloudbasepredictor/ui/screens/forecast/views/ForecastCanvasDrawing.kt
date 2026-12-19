@file:Suppress("MatchingDeclarationName")

package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToLong

internal enum class CanvasTextAnchor {
    START,
    CENTER,
    END,
}

internal fun TextMeasurer.measureCanvasText(
    text: String,
    style: TextStyle,
): TextLayoutResult = measure(
    text = text,
    style = style,
    maxLines = 1,
    softWrap = false,
)

/** Draws one line while retaining the baseline-based positioning used by the forecast charts. */
internal fun DrawScope.drawCanvasText(
    textMeasurer: TextMeasurer,
    text: String,
    x: Float,
    baselineY: Float,
    style: TextStyle,
    anchor: CanvasTextAnchor = CanvasTextAnchor.START,
): TextLayoutResult {
    val layout = textMeasurer.measureCanvasText(text, style)
    val left = when (anchor) {
        CanvasTextAnchor.START -> x
        CanvasTextAnchor.CENTER -> x - layout.size.width / 2f
        CanvasTextAnchor.END -> x - layout.size.width
    }
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(left, baselineY - layout.firstBaseline),
    )
    return layout
}

/**
 * Altitude axis ticks: both bounds plus every multiple of [stepKm] between them. A multiple closer
 * than a quarter step to a bound is left out, so it does not draw a second, nearly identical label
 * or grid line next to that bound.
 */
internal fun buildAltitudeAxisTicks(
    minAltitudeKm: Float,
    maxAltitudeKm: Float,
    stepKm: Float,
): List<Float> {
    require(stepKm > 0f)
    val minimumGapKm = stepKm * MIN_TICK_GAP_STEP_FRACTION
    val firstIndex = ceil((minAltitudeKm + minimumGapKm) / stepKm).toInt()
    val lastIndex = floor((maxAltitudeKm - minimumGapKm) / stepKm).toInt()
    return buildList {
        add(minAltitudeKm)
        for (index in firstIndex..lastIndex) add(index * stepKm)
        if (maxAltitudeKm > minAltitudeKm) add(maxAltitudeKm)
    }
}

/** Vertical extent of a single-line label drawn by [drawCanvasText] at [baselineY]. */
internal fun TextLayoutResult.verticalSpanAt(baselineY: Float): ClosedFloatingPointRange<Float> {
    val top = baselineY - firstBaseline
    return top..(top + size.height)
}

/**
 * Keeps the axis ticks whose label stays clear of [reservedSpan], such as the axis unit label,
 * with at least [gap] between them.
 */
internal fun <T> ticksClearOfSpan(
    ticks: List<T>,
    reservedSpan: ClosedFloatingPointRange<Float>,
    gap: Float = 0f,
    labelSpan: (T) -> ClosedFloatingPointRange<Float>,
): List<T> = ticks.filter { tick ->
    val span = labelSpan(tick)
    span.endInclusive + gap <= reservedSpan.start || span.start >= reservedSpan.endInclusive + gap
}

internal fun formatFixedDecimal(
    value: Float,
    fractionDigits: Int,
    alwaysShowSign: Boolean = false,
    minimumIntegerDigits: Int = 1,
): String {
    require(fractionDigits >= 0)
    require(minimumIntegerDigits >= 1)
    if (!value.isFinite()) return value.toString()

    var scale = 1L
    repeat(fractionDigits) { scale *= DECIMAL_RADIX }
    val scaled = (abs(value.toDouble()) * scale).roundToLong()
    val whole = scaled / scale
    val fraction = scaled % scale
    val sign = when {
        value.toBits() < 0 -> "-"
        alwaysShowSign -> "+"
        else -> ""
    }
    val wholeText = whole.toString().padStart(minimumIntegerDigits, '0')
    return if (fractionDigits == 0) {
        "$sign$wholeText"
    } else {
        "$sign$wholeText.${fraction.toString().padStart(fractionDigits, '0')}"
    }
}

internal fun formatPaddedInt(
    value: Int,
    minimumDigits: Int,
): String {
    require(minimumDigits >= 1)
    val sign = if (value < 0) "-" else ""
    val magnitude = if (value == Int.MIN_VALUE) {
        -(value.toLong())
    } else {
        kotlin.math.abs(value).toLong()
    }
    return sign + magnitude.toString().padStart(minimumDigits, '0')
}

private const val DECIMAL_RADIX = 10L
private const val MIN_TICK_GAP_STEP_FRACTION = 0.25f
