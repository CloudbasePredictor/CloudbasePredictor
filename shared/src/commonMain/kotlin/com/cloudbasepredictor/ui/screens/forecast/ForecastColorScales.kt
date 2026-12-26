package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.roundToInt

const val THERMIC_STRENGTH_COLOR_SCALE_MAX_MPS = 5f
const val WIND_SPEED_COLOR_SCALE_MAX_KMH = 60f

private val thermicStrengthColorStops = listOf(
    0.0f to Color(0xFFF4FAFF),
    0.4f to Color(0xFFD7F0FF),
    0.8f to Color(0xFFA8D8FF),
    1.2f to Color(0xFF4BA3F2),
    1.6f to Color(0xFF00A896),
    2.0f to Color(0xFF43A047),
    3.0f to Color(0xFFD1C300),
    4.0f to Color(0xFFFB8C00),
    THERMIC_STRENGTH_COLOR_SCALE_MAX_MPS to Color(0xFFD32F2F),
)

private val windSpeedColorStops = listOf(
    0f to Color(0xFF1565C0),
    5f to Color(0xFF0288D1),
    10f to Color(0xFF00ACC1),
    15f to Color(0xFF00A86B),
    20f to Color(0xFF43A047),
    30f to Color(0xFF7CB342),
    40f to Color(0xFFFDD835),
    50f to Color(0xFFFB8C00),
    WIND_SPEED_COLOR_SCALE_MAX_KMH to Color(0xFFD32F2F),
)

fun thermicStrengthColor(strengthMps: Float): Color = thermicStrengthColors.colorAt(strengthMps)

fun windSpeedColor(speedKmh: Float): Color = windSpeedColors.colorAt(speedKmh)

/**
 * A colour scale worked out once in [steps] steps: a chart asks for thousands of colours a frame (the wind
 * background, a cursor move), and each mix of two colours costs colour space conversions.
 */
private class ColorScaleTable(private val colorStops: List<Pair<Float, Color>>, private val steps: Int) {
    private val min = colorStops.first().first
    private val max = colorStops.last().first
    private val colors by lazy {
        Array(steps + 1) { index -> interpolateColorStops(min + (max - min) * index / steps, colorStops) }
    }

    fun colorAt(value: Float): Color {
        val fraction = ((value - min) / (max - min)).coerceIn(0f, 1f)
        return colors[(fraction * steps).roundToInt()]
    }
}

// Steps of 0.01 m/s and of 0.1 km/h: finer than any difference the eye can see.
private val thermicStrengthColors = ColorScaleTable(thermicStrengthColorStops, steps = 500)
private val windSpeedColors = ColorScaleTable(windSpeedColorStops, steps = 600)

private fun interpolateColorStops(
    value: Float,
    colorStops: List<Pair<Float, Color>>,
): Color {
    val lowerStop = colorStops.lastOrNull { it.first <= value } ?: colorStops.first()
    val upperStop = colorStops.firstOrNull { it.first >= value } ?: colorStops.last()

    if (lowerStop.first == upperStop.first) return lowerStop.second

    val fraction = (value - lowerStop.first) / (upperStop.first - lowerStop.first)
    return lerp(lowerStop.second, upperStop.second, fraction)
}
