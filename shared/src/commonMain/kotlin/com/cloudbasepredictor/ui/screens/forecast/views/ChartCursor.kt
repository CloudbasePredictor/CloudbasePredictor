package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize

/** Where the user points at a chart, which was [chartSize] large then. */
internal data class ChartCursor(val position: Offset, val chartSize: IntSize) {
    /**
     * The same hour and altitude on the chart as large as [size] now, as after the phone was turned. The plot lies
     * right of [plotLeft] and above the lowest [bottomHeight]; a cursor below it keeps its distance from the bottom.
     */
    fun on(size: Size, plotLeft: Float, bottomHeight: Float): Offset {
        val oldWidth = chartSize.width - plotLeft
        val oldHeight = chartSize.height - bottomHeight
        if (oldWidth <= 0f || oldHeight <= 0f) return position
        return Offset(
            x = if (position.x <= plotLeft) {
                position.x
            } else {
                plotLeft + (position.x - plotLeft) * ((size.width - plotLeft) / oldWidth)
            },
            y = if (position.y <= oldHeight) {
                position.y * ((size.height - bottomHeight) / oldHeight)
            } else {
                position.y + size.height - chartSize.height
            },
        )
    }
}
