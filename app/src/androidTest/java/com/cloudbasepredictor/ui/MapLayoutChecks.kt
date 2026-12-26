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
    val visible = text.boundsDp()
    val firstLine = text.textLayout().getLineBottom(0) / text.layoutInfo.density.density
    require(visible.height >= firstLine - 1) {
        "only ${visible.height} dp of the name show, its first line takes $firstLine dp"
    }
}

/**
 * The row at the top, named by [topTags] from the left with the one at the right edge last, and
 * the layer and location buttons below them. Those two are either whole on screen,
 * or both left out while a card needs their room: a button the card covers in part would
 * keep a sliver that still takes taps.
 */
internal fun LayoutCheck.checkMapChrome(topTags: List<String>, hasCard: Boolean) {
    checkCreditsLine()
    val top = topTags.map { node(hasTestTag(it)) }
    if (hasCard) {
        // The card stays below the row at the top, also in the short pane beside the forecast, where it
        // would otherwise draw over the close button of the map. Only where less than its buttons and
        // the first line of its name is left below the row may it draw over the row.
        val card = node(hasTestTag(MapTestTags.SELECTION_CARD)).boundsDp()
        val rowBottom = top.maxOf { it.boundsDp().bottom }
        val strip = node(hasTestTag(MapTestTags.ATTRIBUTION_OVERLAY)).boundsDp()
        val roomBelowRow = strip.top - rowBottom - MAP_BUTTON_GAP_DP
        require(card.top >= rowBottom - PIXEL_SLACK_DP || roomBelowRow < mapCardFloorDp(case.fontScale)) {
            "the card starts at ${card.top} dp, over the controls at the top, which end at $rowBottom dp"
        }
    }
    val bottom = listOf(MapTestTags.LAYER_BUTTON, MapTestTags.CURRENT_LOCATION_BUTTON)
        .map { tag -> nodes(hasTestTag(tag)).filter { it.layoutInfo.isPlaced } }
    require(bottom.all { it.isEmpty() } || bottom.all { it.size == 1 }) {
        "only some of the layer and location buttons are placed"
    }
    if (bottom.all { it.isEmpty() }) {
        require(hasCard) { "the layer and location buttons are missing without a card" }
        // They give way only to a card that leaves them no room between the top buttons and the
        // card slot, which starts its top padding above the card.
        val card = node(hasTestTag(MapTestTags.SELECTION_CARD)).boundsDp()
        val room = card.top - MAP_CARD_SLOT_TOP_PADDING_DP - (top.last().boundsDp().bottom + MAP_BUTTON_GAP_DP)
        require(room < MAP_BUTTON_GROUP_DP - 1) {
            "the layer and location buttons are missing although $room dp above the card would hold them"
        }
        checkControls(top)
        return
    }
    val mapButtons = top + bottom.map { it.single() }
    checkControls(mapButtons)
    checkMapButtonPlaces(
        topEnd = top.last(),
        layerButton = mapButtons[top.size],
        locationButton = mapButtons.last(),
        hasCard = hasCard,
    )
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
    listOf(layer, location).forEach { button ->
        require(abs(edge - MAP_EDGE_DP - button.right) <= 1) {
            "a map button ends at ${button.right} dp, not $MAP_EDGE_DP dp before the edge at $edge dp"
        }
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

// The card slot's top padding and the gap below its message line, which is there also while
// it shows no message: the card starts 16 dp below the top of the slot.
internal const val MAP_CARD_SLOT_TOP_PADDING_DP = 16f

/** The least room the map keeps for its card: its buttons and the first line of its name. */
internal fun mapCardFloorDp(fontScale: Float): Float = 108f + 24f * fontScale
