package com.cloudbasepredictor.ui

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import com.cloudbasepredictor.testutil.LayoutCheck
import com.cloudbasepredictor.testutil.textLayout
import com.cloudbasepredictor.ui.components.MapTestTags
import kotlin.math.abs

// The checks of the controls over the map, for the map screen and the map panes beside and under the forecast.

/** The first line of the [name] in the card shows whole, also where the rest of the card scrolls. */
internal fun LayoutCheck.checkCardNameShows(name: String) {
    val text = node(
        hasAnyAncestor(hasTestTag(MapTestTags.SELECTION_CARD)) and hasText(name),
        useUnmergedTree = true,
    )
    val density = text.layoutInfo.density.density
    val shown = text.visibleHeightDp()
    val firstLine = text.textLayout().getLineBottom(0) / density
    require(shown >= firstLine - 1) { "only $shown dp of the name show, its first line takes $firstLine dp" }
}

/** The control behind [tag] shows whole: no scrolling parent or edge cuts it. */
internal fun LayoutCheck.checkShowsWhole(tag: String) {
    val control = node(hasTestTag(tag))
    val shown = control.visibleHeightDp()
    val height = control.size.height / control.layoutInfo.density.density
    require(shown >= height - PIXEL_SLACK_DP) { "only $shown dp of $tag show, it is $height dp high" }
}

/**
 * What shows of the node's height: its bounds cut by those of every node above it, such as the viewport of
 * a scrolling column. [SemanticsNode.size] and the position in the root are those of the whole node.
 */
private fun SemanticsNode.visibleHeightDp(): Float {
    var bounds = boundsInRoot
    var parent = this.parent
    while (parent != null) {
        bounds = bounds.intersect(parent.boundsInRoot)
        parent = parent.parent
    }
    return bounds.height.coerceAtLeast(0f) / layoutInfo.density.density
}

/**
 * The rows at the top, named by [topTags] from the left with the one at the right edge last, and
 * the layer and location buttons below them. Those two are either whole on screen,
 * or both left out while a card needs their room: a button the card covers in part would
 * keep a sliver that still takes taps. Where their column would climb over the close button of a pane,
 * they stand side by side under it. The + and − between them stand in their column, or beside
 * it where the column with them does not fit, or are left out where neither fits.
 */
internal fun LayoutCheck.checkMapChrome(topTags: List<String>, hasCard: Boolean) {
    checkCreditsLine()
    val top = topTags.map { node(hasTestTag(it)) }
    if (hasCard) {
        // The card stays below the row at the top, also in the short pane beside the forecast, where it
        // would otherwise draw over the close button of the map. Only where less than its buttons and
        // the first line of its name is left below the row may it draw over the row, and then it ends
        // left of the close button.
        val card = node(hasTestTag(MapTestTags.SELECTION_CARD)).boundsDp()
        val rowBottom = top.maxOf { it.boundsDp().bottom }
        val strip = node(hasTestTag(MapTestTags.ATTRIBUTION_OVERLAY)).boundsDp()
        val roomBelowRow = strip.top - rowBottom - MAP_BUTTON_GAP_DP
        require(card.top >= rowBottom - PIXEL_SLACK_DP || roomBelowRow < mapCardFloorDp()) {
            "the card starts at ${card.top} dp, over the controls at the top, which end at $rowBottom dp"
        }
        nodes(hasTestTag(MapTestTags.CLOSE_BUTTON)).forEach {
            val close = it.boundsDp()
            require(card.top >= close.bottom || card.right <= close.left) {
                "the card at $card covers the close button at $close"
            }
        }
    }
    val bottom = listOf(MapTestTags.LAYER_BUTTON, MapTestTags.NEAR_ME_BUTTON)
        .map { tag -> nodes(hasTestTag(tag)).filter { it.layoutInfo.isPlaced } }
    require(bottom.all { it.isEmpty() } || bottom.all { it.size == 1 }) {
        "only some of the layer and location buttons are placed"
    }
    if (bottom.all { it.isEmpty() }) {
        require(hasCard) { "the layer and location buttons are missing without a card" }
        // They give way only to a card that leaves them no room between the top buttons and the
        // card slot, which starts its top padding above the card.
        val card = node(hasTestTag(MapTestTags.SELECTION_CARD)).boundsDp()
        val rowsBottom = top.maxOf { it.boundsDp().bottom }
        val room = card.top - MAP_CARD_SLOT_TOP_PADDING_DP - (rowsBottom + MAP_BUTTON_GAP_DP)
        require(room < MAP_BUTTON_GROUP_DP - 1) {
            "the layer and location buttons are missing although $room dp above the card would hold them"
        }
        checkControls(top)
        return
    }
    val zoom = listOf(MapTestTags.ZOOM_IN_BUTTON, MapTestTags.ZOOM_OUT_BUTTON)
        .map { tag -> nodes(hasTestTag(tag)).filter { it.layoutInfo.isPlaced } }
    require(zoom.all { it.isEmpty() } || zoom.all { it.size == 1 }) { "only one of + and − is placed" }
    val mapButtons = top + bottom.map { it.single() }
    checkControls(mapButtons + zoom.flatten())
    checkMapButtonPlaces(
        topEnd = top.last(),
        layerButton = mapButtons[top.size],
        locationButton = mapButtons.last(),
        hasCard = hasCard,
    )
    checkZoomButtons(
        rowsBottom = top.maxOf { it.boundsDp().bottom },
        layerButton = mapButtons[top.size],
        locationButton = mapButtons.last(),
        zoomButtons = zoom.flatten(),
        hasCard = hasCard,
    )
}

/**
 * + above −, the same distance apart as the other map buttons: in the column between the layers and the
 * location, or left of the layers and the location, − level with the location. Left out, they had room
 * neither in the column nor beside it.
 */
private fun LayoutCheck.checkZoomButtons(
    rowsBottom: Float,
    layerButton: SemanticsNode,
    locationButton: SemanticsNode,
    zoomButtons: List<SemanticsNode>,
    hasCard: Boolean,
) {
    val layer = layerButton.boundsDp()
    val location = locationButton.boundsDp()
    val card = if (hasCard) node(hasTestTag(MapTestTags.SELECTION_CARD)).boundsDp() else null
    val isBesideCard = card != null && location.left >= card.right - 1
    if (zoomButtons.isEmpty()) {
        val attribution = node(hasTestTag(MapTestTags.ATTRIBUTION_OVERLAY)).boundsDp()
        val lowest = if (card != null && !isBesideCard) card.top - MAP_CARD_SLOT_TOP_PADDING_DP else attribution.top
        // North, shown on a turned map, stands above the layers and takes its room from the column.
        val north = nodes(hasTestTag(MapTestTags.NORTH_BUTTON)).filter { it.layoutInfo.isPlaced }
        val northRoom = if (north.isEmpty()) 0f else MAP_BUTTON_SIZE_DP + MAP_BUTTON_GAP_DP
        val room = lowest - (rowsBottom + MAP_BUTTON_GAP_DP) - northRoom
        require(room < MAP_BUTTON_COLUMN_WITH_ZOOM_DP - 1) {
            "+ and − are missing although $room dp would hold the column with them"
        }
        require(room < MAP_ZOOM_BESIDE_DP - 1 || isBesideCard) {
            "+ and − are missing although $room dp would hold them beside the column"
        }
        return
    }
    val (zoomIn, zoomOut) = zoomButtons.map { it.boundsDp() }
    require(abs(zoomOut.top - zoomIn.bottom - MAP_BUTTON_GAP_DP) <= 1 && abs(zoomIn.left - zoomOut.left) <= 1) {
        "+ at $zoomIn and − at $zoomOut do not stand one above the other, $MAP_BUTTON_GAP_DP dp apart"
    }
    val isInColumn = abs(zoomIn.left - location.left) <= 1
    if (isInColumn) {
        require(abs(zoomIn.top - layer.bottom - MAP_BUTTON_GAP_DP) <= 1) { "+ at $zoomIn is not below the layers" }
        require(abs(location.top - zoomOut.bottom - MAP_BUTTON_GAP_DP) <= 1) {
            "− at $zoomOut is not above the location"
        }
    } else {
        val isBeside = abs(location.left - zoomOut.right - MAP_BUTTON_GAP_DP) <= 1 &&
            abs(zoomOut.bottom - location.bottom) <= 1
        require(isBeside) {
            "− at $zoomOut stands neither in the column nor beside the location at $location"
        }
    }
    require(zoomIn.top >= rowsBottom + MAP_BUTTON_GAP_DP - 1) {
        "+ at $zoomIn climbs over the button above at $rowsBottom dp"
    }
    if (card != null) {
        require(zoomOut.bottom <= card.top + 1 || zoomIn.left >= card.right - 1) {
            "the card at $card covers + and − at $zoomIn..$zoomOut"
        }
    }
}

/** The credits show at least their first line whole, above the navigation bar and below the card. */
internal fun LayoutCheck.checkCreditsLine() {
    val strip = node(hasTestTag(MapTestTags.ATTRIBUTION_OVERLAY)).boundsDp()
    val text = node(
        hasAnyAncestor(hasTestTag(MapTestTags.ATTRIBUTION_OVERLAY)) and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
        useUnmergedTree = true,
    )
    // The node is the visible part of the scrolling text, from the strip's top to the bar.
    val visible = text.boundsDp()
    val barTop = screen.bottom - case.systemBars.navigationBottom
    require(visible.bottom <= barTop + 1) {
        "the credits reach down to ${visible.bottom} dp, below the top of the bar at $barTop dp"
    }
    val lineBottom = visible.top + MAP_CREDITS_PADDING_DP +
        text.textLayout().getLineBottom(0) / text.layoutInfo.density.density
    require(lineBottom <= visible.bottom + 1) {
        "the first line of the credits ends at $lineBottom dp, below their visible part at ${visible.bottom} dp"
    }
    nodes(hasTestTag(MapTestTags.SELECTION_CARD)).forEach { card ->
        require(card.boundsDp().bottom <= strip.top + 1) {
            "the card at ${card.boundsDp()} covers the credits at $strip"
        }
    }
}

internal fun LayoutCheck.checkMapButtonPlaces(
    topEnd: SemanticsNode,
    layerButton: SemanticsNode,
    locationButton: SemanticsNode,
    hasCard: Boolean,
) {
    // The layers and the current location stand at the right edge, just above the attribution.
    val settings = topEnd.boundsDp()
    val layer = layerButton.boundsDp()
    val location = locationButton.boundsDp()
    val attribution = node(hasTestTag(MapTestTags.ATTRIBUTION_OVERLAY)).boundsDp()
    // The bars and the cutout at the side move the edge in.
    val edge = case.size.width.value - case.systemBars.safeEnd
    val isRow = abs(layer.top - location.top) <= 1
    if (isRow) {
        val columnTop = location.bottom - (MAP_BUTTON_GROUP_DP - MAP_BUTTON_GAP_DP)
        require(columnTop < settings.bottom + MAP_BUTTON_GAP_DP + 1) {
            "the map buttons stand in a row although their column would start at $columnTop dp"
        }
    }
    val layerEnd = if (isRow) location.left - MAP_BUTTON_GAP_DP else edge - MAP_EDGE_DP
    listOf(layer to layerEnd, location to edge - MAP_EDGE_DP).forEach { (button, end) ->
        require(abs(end - button.right) <= 1) { "a map button ends at ${button.right} dp, not at $end dp" }
        require(button.top >= settings.bottom + MAP_BUTTON_GAP_DP - 1) {
            "a map button at ${button.top} dp climbs over the button above at ${settings.bottom} dp"
        }
    }
    require(attribution.bottom >= case.size.height.value - 1 && location.bottom <= attribution.top) {
        "the attribution spans ${attribution.top}..${attribution.bottom} dp, " +
            "the location ends at ${location.bottom} dp"
    }
    if (!hasCard) {
        require(location.bottom >= attribution.top - MAP_BUTTONS_ABOVE_ATTRIBUTION_DP) {
            "the location ends at ${location.bottom} dp, far above the attribution at ${attribution.top} dp"
        }
        return
    }

    // Placed buttons stand whole above the card or beside it, never partly under it.
    val card = node(hasTestTag(MapTestTags.SELECTION_CARD)).boundsDp()
    val isAbove = location.bottom <= card.top + 1
    val isBeside = location.left >= card.right - 1
    require(isAbove || isBeside) { "the card at $card covers the map buttons at $layer..$location" }
    require(card.bottom <= attribution.top + 1) { "the card at $card covers the attribution at $attribution" }
}

// The map buttons: their margin to the edge, the room between them and how far the lowest
// stands above the attribution without a card (the empty card's padding and the gap).
internal const val MAP_EDGE_DP = 12f

// Above the first line of the credits, inside their scroll.
internal const val MAP_CREDITS_PADDING_DP = 3f
internal const val MAP_BUTTON_GAP_DP = 8f

// Rounding to whole pixels.
internal const val PIXEL_SLACK_DP = 0.5f
internal const val MAP_BUTTONS_ABOVE_ATTRIBUTION_DP = 32f

// The layer and location buttons with the gaps below each: 48 + 8 + 48 + 8 dp.
internal const val MAP_BUTTON_GROUP_DP = 112f
// The column with + and −: the layers, +, − and the location, each with the gap below it, without north.
private const val MAP_BUTTON_COLUMN_WITH_ZOOM_DP = 224f
private const val MAP_BUTTON_SIZE_DP = 48f
// + and − beside the layers and the location: + level with the layers, − with the location.
private const val MAP_ZOOM_BESIDE_DP = 112f
// The card slot's top padding and the gap below its message line, which is there also while
// it shows no message: the card starts 16 dp below the top of the slot.
internal const val MAP_CARD_SLOT_TOP_PADDING_DP = 16f

/**
 * The least room the map keeps for its card: the slot's padding (24 dp), the card's (32 dp), the larger gap of
 * the two cards (10 dp), its buttons (48 dp), 1 dp for rounding and the first line of its name, the first text
 * of the card.
 */
internal fun LayoutCheck.mapCardFloorDp(): Float {
    val title = nodes(
        hasAnyAncestor(hasTestTag(MapTestTags.SELECTION_CARD)) and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
        useUnmergedTree = true,
    ).first()
    return 115f + title.textLayout().getLineBottom(0) / title.layoutInfo.density.density
}
