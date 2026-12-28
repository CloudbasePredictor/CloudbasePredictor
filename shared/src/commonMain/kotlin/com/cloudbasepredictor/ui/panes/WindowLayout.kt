package com.cloudbasepredictor.ui.panes

import com.cloudbasepredictor.ui.screens.forecast.ForecastControls

/**
 * How a window is divided. [hasNavigationRail]: the favorites, the map, the forecast and the settings
 * stand in a rail; without it the forecast and the map fill the window in turn. [isShort]: a phone on
 * its side has too little height for bars above and below the chart. [isLowAndNarrow]: neither has a phone in a split
 * screen, which is also too narrow for a rail. [arrangement] is null where the forecast and the map do not fit
 * together.
 */
data class WindowLayout(
    val hasNavigationRail: Boolean,
    val isShort: Boolean,
    val arrangement: PaneArrangement?,
    val isLowAndNarrow: Boolean = false,
)

/**
 * The forecast and the map in one window. The forecast is the main content: it stands first, beside or
 * above the map. All sizes are in dp and leave out the border between the two.
 */
enum class PaneArrangement(
    val isSideBySide: Boolean,
    private val minForecast: Float,
    private val minMap: Float,
    /** The part of the room that the forecast gets until the user moves the border. */
    val defaultShare: Float,
) {
    /** A phone on its side; the forecast is as narrow as on the narrowest phone in portrait. */
    SHORT(isSideBySide = true, minForecast = 320f, minMap = 200f, defaultShare = 0.6f),

    BESIDE(isSideBySide = true, minForecast = 360f, minMap = 280f, defaultShare = 0.6f),

    /** The map takes its room from the height of the chart, so it gets less than beside it. */
    STACKED(isSideBySide = false, minForecast = 320f, minMap = 200f, defaultShare = 0.65f),
    ;

    internal fun fits(width: Float, height: Float): Boolean =
        (if (isSideBySide) width else height) >= minForecast + PANE_BORDER_DP + minMap

    /** What the forecast gets of [room] when the user wants [share] of it. */
    fun forecastSize(share: Float, room: Float): Float =
        (room * share).coerceAtMost(room - minMap).coerceAtLeast(minForecast.coerceAtMost(room))

    /** The share that [forecastSize] can give in [room]. */
    fun shares(room: Float): ClosedFloatingPointRange<Float> =
        if (room <= 0f) 0f..1f else forecastSize(0f, room) / room..forecastSize(1f, room) / room
}

/** The layout of a window of [width] x [height] dp. */
fun windowLayout(width: Float, height: Float): WindowLayout {
    val isShort = height < SHORT_WINDOW_MAX_HEIGHT_DP && width in SHORT_WINDOW_MIN_WIDTH_DP..SHORT_WINDOW_MAX_WIDTH_DP
    // An upright phone can be as low in a browser with its bars, but it is much narrower then.
    val isLowAndNarrow = height < SHORT_WINDOW_MAX_HEIGHT_DP && width < SHORT_WINDOW_MIN_WIDTH_DP &&
        height < width * LOW_WINDOW_MAX_ASPECT
    val hasNavigationRail = isShort || width >= NAVIGATION_RAIL_MIN_WIDTH_DP
    val paneWidth = width - NAVIGATION_RAIL_WIDTH_DP
    val candidates = when {
        !hasNavigationRail -> emptyList()
        isShort -> listOf(PaneArrangement.SHORT)
        // Side by side the chart keeps the whole height, but in an upright window both get too narrow.
        width >= height -> listOf(PaneArrangement.BESIDE, PaneArrangement.STACKED)
        else -> listOf(PaneArrangement.STACKED, PaneArrangement.BESIDE)
    }
    val arrangement = candidates.firstOrNull { it.fits(paneWidth, height) }
    return WindowLayout(hasNavigationRail, isShort, arrangement, isLowAndNarrow)
}

/** Which panes are on the screen; one always is. */
data class VisiblePanes(val forecast: Boolean, val map: Boolean) {
    init {
        require(forecast || map) { "Both panes are closed" }
    }

    val areBoth: Boolean get() = forecast && map
}

/**
 * The pane that the rail highlights, the only one. With both on the screen the forecast is the page and the
 * map a panel beside it; a forecast that still waits for a place is only a prompt beside the map, which is
 * then the page.
 */
fun VisiblePanes.page(hasPlace: Boolean): MainNavigationItem =
    if (forecast && (hasPlace || !map)) MainNavigationItem.FORECAST else MainNavigationItem.MAP

/** Only the panel beside the page has a close button; the page and a pane alone have none. */
fun VisiblePanes.canClose(pane: MainNavigationItem, hasPlace: Boolean): Boolean = areBoth && page(hasPlace) != pane

/** The map leaves an open forecast where there is no room for both. */
fun WindowLayout.visiblePanes(isForecastOpen: Boolean, isMapOpen: Boolean, hasPlace: Boolean = true): VisiblePanes {
    // On a phone on its side there is no room to say that the forecast still waits for a place.
    val showsForecast = isForecastOpen && (hasPlace || !isShort || arrangement == null)
    return VisiblePanes(forecast = showsForecast, map = !showsForecast || arrangement != null && isMapOpen)
}

fun WindowLayout.forecastControls(visible: VisiblePanes): ForecastControls = when {
    isLowAndNarrow -> ForecastControls.ONE_ROW
    !isShort -> ForecastControls.AROUND_CHART
    visible.areBoth -> ForecastControls.ONE_ROW
    else -> ForecastControls.BESIDE_CHART
}

/** Space between the two panes, with the handle in it. */
const val PANE_BORDER_DP = 24f

const val NAVIGATION_RAIL_WIDTH_DP = 80f

/** From this width on, the header of the forecast has room for the place name beside the rail. */
internal const val NAVIGATION_RAIL_MIN_WIDTH_DP = 600f

// Phones in landscape reach about 1000 x 450 dp; tablets and desktop windows are taller.
internal const val SHORT_WINDOW_MAX_HEIGHT_DP = 480f
internal const val SHORT_WINDOW_MAX_WIDTH_DP = 1000f

// The rail and the controls take 296 dp, so the chart keeps more than 260 dp.
internal const val SHORT_WINDOW_MIN_WIDTH_DP = 560f

/** Half of a phone's screen is about as high as wide; a whole one in a browser is 1.4 times as high or more. */
private const val LOW_WINDOW_MAX_ASPECT = 1.25f
