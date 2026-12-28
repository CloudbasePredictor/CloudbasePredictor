package com.cloudbasepredictor.testutil

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.panes.NAVIGATION_RAIL_WIDTH_DP
import com.cloudbasepredictor.ui.panes.PANE_BORDER_DP
import com.cloudbasepredictor.ui.panes.PaneArrangement

/**
 * A window of a phone on its side, a foldable, a tablet or a desktop, and the layout that the app must
 * pick for it. The layout is written out rather than computed, so that moving a threshold of
 * `windowLayout` is a conscious edit here too.
 */
internal data class LargeWindow(
    val width: Float,
    val height: Float,
    val isShort: Boolean,
    val arrangement: PaneArrangement?,
) {
    val size get() = DpSize(width.dp, height.dp)
    val isLandscape get() = width >= height

    /** The forecast pane beside the rail; with [besideMap] at the default share of the room. */
    fun forecastPane(besideMap: Boolean): DpSize {
        val paneWidth = width - NAVIGATION_RAIL_WIDTH_DP
        val arrangement = arrangement
        if (!besideMap || arrangement == null) return DpSize(paneWidth.dp, height.dp)
        val room = (if (arrangement.isSideBySide) paneWidth else height) - PANE_BORDER_DP
        val forecast = arrangement.forecastSize(arrangement.defaultShare, room)
        return if (arrangement.isSideBySide) DpSize(forecast.dp, height.dp) else DpSize(paneWidth.dp, forecast.dp)
    }

    override fun toString() = "${width.toInt()}x${height.toInt()}"
}

/**
 * Phones on their side, the lowest window that is not short, a split window, a foldable both ways and a
 * tablet both ways.
 */
internal val LargeWindows = listOf(
    LargeWindow(640f, 360f, isShort = true, arrangement = PaneArrangement.SHORT),
    LargeWindow(731f, 411f, isShort = true, arrangement = PaneArrangement.SHORT),
    LargeWindow(1001f, 479f, isShort = false, arrangement = PaneArrangement.BESIDE),
    LargeWindow(700f, 500f, isShort = false, arrangement = null),
    LargeWindow(841f, 701f, isShort = false, arrangement = PaneArrangement.BESIDE),
    LargeWindow(701f, 841f, isShort = false, arrangement = PaneArrangement.STACKED),
    LargeWindow(800f, 1280f, isShort = false, arrangement = PaneArrangement.STACKED),
    LargeWindow(1280f, 800f, isShort = false, arrangement = PaneArrangement.BESIDE),
)

internal fun largeWindow(width: Int, height: Int): LargeWindow =
    LargeWindows.single { it.width.toInt() == width && it.height.toInt() == height }
