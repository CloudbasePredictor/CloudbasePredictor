package com.cloudbasepredictor.web.presentation

import androidx.compose.runtime.compositionLocalOf

internal const val TWO_COLUMN_MIN_WIDTH_DP = 760f
/** From this width on, the header of the forecast has room for the place name beside the rail. */
internal const val NAVIGATION_RAIL_MIN_WIDTH_DP = 600f

// Phones in landscape reach about 1000 x 450 dp; tablets and desktop windows are taller.
internal const val PHONE_LANDSCAPE_MAX_HEIGHT_DP = 480f
internal const val PHONE_LANDSCAPE_MAX_WIDTH_DP = 1000f

// The rail and the controls take 296 dp, so the chart keeps more than 260 dp.
internal const val PHONE_LANDSCAPE_MIN_WIDTH_DP = 560f

/** A phone on its side: too little height for bars above and below the content. */
internal fun isPhoneLandscape(availableWidthDp: Float, availableHeightDp: Float): Boolean =
    availableHeightDp < PHONE_LANDSCAPE_MAX_HEIGHT_DP &&
        availableWidthDp in PHONE_LANDSCAPE_MIN_WIDTH_DP..PHONE_LANDSCAPE_MAX_WIDTH_DP

/** Whether the app runs in the layout for [isPhoneLandscape]. */
internal val LocalPhoneLandscape = compositionLocalOf { false }

/**
 * Whether the rail leads to the favorites, the map and the settings. A phone in portrait has no room
 * for it: there the forecast opens the map, and the map opens the favorites and the settings.
 */
internal val LocalNavigationRail = compositionLocalOf { false }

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
