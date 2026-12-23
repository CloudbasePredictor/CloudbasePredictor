package com.cloudbasepredictor.web.presentation

import androidx.compose.runtime.compositionLocalOf
import com.cloudbasepredictor.ui.panes.windowLayout

internal const val TWO_COLUMN_MIN_WIDTH_DP = 760f

/** How the app is divided in the current window, see [windowLayout]. */
internal val LocalWindowLayout = compositionLocalOf { windowLayout(width = 0f, height = 0f) }

internal fun destinationColumnCount(availableWidthDp: Float): Int {
    return if (availableWidthDp >= TWO_COLUMN_MIN_WIDTH_DP) 2 else 1
}

internal fun <T> destinationRows(
    items: List<T>,
    columnCount: Int,
): List<List<T>> = items.chunked(columnCount.coerceAtLeast(1))
