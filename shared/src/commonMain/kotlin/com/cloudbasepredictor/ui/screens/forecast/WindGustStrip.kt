package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.ui.graphics.Color
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.formatWindSpeed

/** Opacity of a gust in the strip under the 10 m row, the same as the swatches of the color legend. */
internal const val WIND_GUST_STRIP_ALPHA = 0.92f

/**
 * The color of the gust strip for [gustKmh] on the wind speed scale of the chart; null for an hour without a
 * gust value, which the strip hatches in grey so that it does not read as a weak (blue) gust.
 */
internal fun windGustStripColor(gustKmh: Float?): Color? =
    gustKmh?.let { windSpeedColor(it).copy(alpha = WIND_GUST_STRIP_ALPHA) }

/**
 * Whether the chart draws the gust strip: only when the 10 m row has at least one gust. A forecast without any
 * gust (saved before gusts were requested, or from a model without them) keeps the chart at its old height.
 */
internal fun hasWindGustStrip(surfaceWind: List<WindSurfaceSample>): Boolean =
    surfaceWind.any { it.gustKmh != null }

/** The tooltip line of the gust of [sample]: [gustsWord] and the gust in [units], or a dash without a value. */
internal fun windGustTooltipValue(sample: WindSurfaceSample?, units: DisplayUnits, gustsWord: String): String {
    val gust = sample?.gustKmh
    return "$gustsWord ${if (gust == null) WIND_SURFACE_NO_VALUE else formatWindSpeed(gust, units)}"
}
