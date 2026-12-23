package com.cloudbasepredictor.web.presentation

import androidx.compose.runtime.compositionLocalOf

internal const val TWO_COLUMN_MIN_WIDTH_DP = 760f
internal const val NAVIGATION_RAIL_MIN_WIDTH_DP = 900f

// Phones in landscape reach about 1000 x 450 dp; tablets and desktop windows are taller.
internal const val PHONE_LANDSCAPE_MAX_HEIGHT_DP = 480f
internal const val PHONE_LANDSCAPE_MAX_WIDTH_DP = 1000f

/** A phone on its side: too little height for bars above and below the content. */
internal fun isPhoneLandscape(availableWidthDp: Float, availableHeightDp: Float): Boolean =
    availableHeightDp < PHONE_LANDSCAPE_MAX_HEIGHT_DP &&
        availableWidthDp <= PHONE_LANDSCAPE_MAX_WIDTH_DP &&
        availableWidthDp > availableHeightDp

/** Whether the app runs in the layout for [isPhoneLandscape]. */
internal val LocalPhoneLandscape = compositionLocalOf { false }

internal fun usesNavigationRail(availableWidthDp: Float, isPhoneLandscape: Boolean): Boolean {
    return isPhoneLandscape || availableWidthDp >= NAVIGATION_RAIL_MIN_WIDTH_DP
}

internal fun destinationColumnCount(availableWidthDp: Float): Int {
    return if (availableWidthDp >= TWO_COLUMN_MIN_WIDTH_DP) 2 else 1
}

internal fun <T> destinationRows(
    items: List<T>,
    columnCount: Int,
): List<List<T>> = items.chunked(columnCount.coerceAtLeast(1))
