package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max

/**
 * The room under the wind chart: the speed legend at the top, then the foehn strip on a day that has one, then
 * the time axis at the bottom, in px. Both rows keep their dp height at the default font size and grow with a
 * larger font scale, so the hour labels stay below the legend labels.
 */
internal class WindBottomAxisLayout(
    /** From the top of the room to the end of the legend: a gap, the color swatches and the speed labels. */
    val legendHeight: Float,
    /** The time axis at the bottom of the room. */
    val timeAxisHeight: Float,
) {
    val height: Float get() = legendHeight + timeAxisHeight
}

/** The layout for legend labels whose first baseline lies [legendLabelFirstBaseline] below their top. */
internal fun Density.windBottomAxisLayout(legendLabelFirstBaseline: Float): WindBottomAxisLayout {
    val legendLabels = WIND_LEGEND_TOP_GAP.toPx() + WIND_LEGEND_SWATCH_HEIGHT.toPx() +
        WIND_LEGEND_LABEL_GAP.toPx() + legendLabelFirstBaseline + WIND_BOTTOM_ROW_GAP.toPx()
    return WindBottomAxisLayout(
        legendHeight = max(WIND_LEGEND_HEIGHT.toPx(), legendLabels),
        timeAxisHeight = windTimeAxisHeight(),
    )
}

/** The time axis: the digits of its labels stand [WIND_TIME_LABEL_BOTTOM] above the bottom. */
internal fun Density.windTimeAxisHeight(): Float = max(
    WIND_TIME_AXIS_HEIGHT.toPx(),
    WIND_TIME_LABEL_FONT_SIZE.toPx() * CAP_HEIGHT_FRACTION + WIND_TIME_LABEL_BOTTOM.toPx() + WIND_BOTTOM_ROW_GAP.toPx(),
)

internal val WIND_TIME_LABEL_FONT_SIZE = 11.sp

/** From the bottom of the chart to the baseline of the hour labels. */
internal val WIND_TIME_LABEL_BOTTOM = 4.dp
internal val WIND_LEGEND_TOP_GAP = 4.dp
internal val WIND_LEGEND_SWATCH_HEIGHT = 6.dp
internal val WIND_LEGEND_LABEL_GAP = 1.dp

/** The legend and the time axis at the default font size; together the 48 dp the chart has always left. */
private val WIND_LEGEND_HEIGHT = 32.dp
private val WIND_TIME_AXIS_HEIGHT = 16.dp

/** The least room between the speed labels and the hour labels when the font grows. */
private val WIND_BOTTOM_ROW_GAP = 3.dp
