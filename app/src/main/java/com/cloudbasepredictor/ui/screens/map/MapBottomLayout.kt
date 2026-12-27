@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.components.MapAttributionStrip
import com.cloudbasepredictor.ui.components.ReadableContentMaxWidth
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * Stacks the attribution at the bottom, the card above it and the map buttons above the card: from the
 * top [upperButtons], [zoomButtons] and, nearest to the thumb, [lowerButtons]. Where the card leaves room
 * at the right edge, the buttons stay at the bottom beside it. Where the buttons do not fit whole between
 * [groupTop] and the card, they are not placed until the card goes away: a button that the card covers
 * only in part would keep a sliver that still takes taps. [placeMapButtons] says where the zoom buttons go.
 *
 * The height goes, in this order, to the buttons at the top (above [groupTop]), to
 * [attributionMinHeight] of the attribution (one line of the credits, which must stay readable), to the
 * card, to these buttons and last to the rest of the attribution, which scrolls in what is left: in a
 * narrow pane at a large font scale its text would otherwise wrap so high that the buttons climb over
 * the ones at the top and the card has no room left. Only where not even its least height is left do
 * the buttons other than zoom climb beside the chips, and the card over the rows at the top. Neither covers the
 * close button of a map pane, which ends above [closeBottom]: the buttons stand in a row under it, and the card
 * ends left of it. The timer takes no touches, so it needs no room of its own.
 */
@Composable
internal fun MapBottomLayout(
    groupTop: Dp,
    upperButtons: @Composable () -> Unit,
    zoomButtons: @Composable () -> Unit,
    lowerButtons: @Composable () -> Unit,
    card: @Composable () -> Unit,
    timer: @Composable () -> Unit,
    attribution: @Composable () -> Unit,
    attributionMinHeight: Dp,
    modifier: Modifier = Modifier,
    /** Where the room under the close button at the right edge starts; null without that button. */
    closeBottom: Dp? = null,
    /** The least height of the card slot that keeps the card's buttons under the first line of its name. */
    cardFloor: Dp = CARD_SLOT_PADDING + selectionCardStackedMinHeight() + 1.dp,
) {
    Layout(
        contents = listOf(upperButtons, zoomButtons, lowerButtons, card, attribution, { Box { timer() } }),
        modifier = modifier,
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = BUTTON_GAP.roundToPx()
        val edge = EDGE_MARGIN.roundToPx()
        val top = groupTop.roundToPx()
        val (upper, zoom, lower) = measurables.take(BUTTON_SLOTS).map { slot -> slot.map { it.measure(loose) } }
        val column = MapButtonColumn(upper.height(gap), zoom.height(gap), lower.height(gap), gap)
        val columnWidth = maxOf(upper.width(), lower.width()) + edge
        val minAttribution = attributionMinHeight.roundToPx()
        val aboveCredits = height - minAttribution
        val cardRoom = mapCardRoom(aboveCredits - top, whole = aboveCredits, floor = cardFloor.roundToPx())
        val rowTop = closeBottom?.roundToPx()
        // A card as high as the close button ends left of it.
        val cardEnd = if (rowTop != null && aboveCredits - cardRoom < rowTop) width - columnWidth else width
        val cardPlaceables = measurables[BUTTON_SLOTS].map {
            it.measure(loose.copy(maxWidth = cardEnd.coerceAtLeast(0), maxHeight = cardRoom.coerceAtLeast(0)))
        }
        val cardHeight = cardPlaceables.maxOfOrNull { it.height } ?: 0
        val cardWidth = minOf(width, ReadableContentMaxWidth.roundToPx())
        val isBesideCard = (width - cardWidth) / 2 >= columnWidth
        val belowTop = height - top
        // The column with zoom only takes room from the attribution's rest where it fits with the least of it.
        val cardUnderButtons = if (isBesideCard) 0 else cardHeight
        val columnHeight = column.heightIn(belowTop - minAttribution - cardUnderButtons)
        // The card and the buttons come first; the attribution scrolls in what they leave.
        val attributionRoom = minOf(belowTop - columnHeight, belowTop - cardHeight).coerceAtLeast(minAttribution)
        val attributionPlaceables = measurables[BUTTON_SLOTS + 1].map {
            it.measure(loose.copy(maxHeight = minOf(loose.maxHeight, attributionRoom)))
        }
        val attributionHeight = attributionPlaceables.maxOfOrNull { it.height } ?: 0
        // Left of the column, the zoom buttons need the room beside the card or the whole width above it.
        val sideRoom = if (isBesideCard) (width - cardWidth) / 2 else width - edge
        val placement = placeMapButtons(
            column = column,
            room = MapButtonRoom(
                top = top,
                rowTop = rowTop,
                aboveAttribution = (height - attributionHeight).coerceAtLeast(0),
                cardHeight = cardHeight,
                // Without a selection the card slot keeps only its padding, which takes no taps.
                hasCard = cardHeight >= BUTTON_SIZE.roundToPx(),
                isBesideCard = isBesideCard,
                hasSideRoom = sideRoom >= columnWidth + gap + zoom.width(),
            ),
        )

        val timerPlaceable = measurables.last().first().measure(loose)

        layout(width, height) {
            placeButtons(placement, upper, zoom, lower, right = width - edge, gap = gap)
            cardPlaceables.forEach {
                val x = minOf((width - it.width) / 2, cardEnd - it.width)
                it.place(x, placement.aboveAttribution - it.height)
            }
            timerPlaceable.place(edge, timerTop(placement.aboveAttribution, cardHeight, timerPlaceable.height, top))
            attributionPlaceables.forEach { it.place((width - it.width) / 2, height - it.height) }
        }
    }
}

private const val BUTTON_SLOTS = 3

/**
 * The timer stands on the attribution or on a card, and over the top of a card that leaves no room above it, but never
 * over the buttons above [top]. A slot lower than any card holds none.
 */
private fun MeasureScope.timerTop(aboveAttribution: Int, cardHeight: Int, timerHeight: Int, top: Int): Int {
    val shownCardHeight = if (cardHeight >= BUTTON_SIZE.roundToPx()) cardHeight else 0
    return maxOf(aboveAttribution - shownCardHeight - BUTTON_GAP.roundToPx() - timerHeight, top)
}

/** The card slot's padding and message gap, above and below the card. */
private val CARD_SLOT_PADDING = 24.dp

private fun Placeable.PlacementScope.placeButtons(
    placement: MapButtonsPlacement,
    upper: List<Placeable>,
    zoom: List<Placeable>,
    lower: List<Placeable>,
    right: Int,
    gap: Int,
) {
    placement.columnY?.let { columnY ->
        val belowUpper = placeColumn(upper, right, columnY, gap)
        val hasZoomInColumn = placement.zoom == ZoomPlace.COLUMN
        val lowerTop = if (hasZoomInColumn) placeColumn(zoom, right, belowUpper, gap) else belowUpper
        placeColumn(lower, right, lowerTop, gap)
    }
    placement.rowY?.let { placeRow(upper + lower, right, it, gap) }
    placement.zoomBesideY?.let { placeColumn(zoom, right - maxOf(upper.width(), lower.width()) - gap, it, gap) }
}

/** One under the other, [gap] apart, each ending at [right]; returns where the next group starts. */
private fun Placeable.PlacementScope.placeColumn(placeables: List<Placeable>, right: Int, startY: Int, gap: Int): Int {
    var y = startY
    placeables.forEach { placeable ->
        placeable.place(right - placeable.width, y)
        y += placeable.height + gap
    }
    return y
}

/** One beside the other, [gap] apart, the last ending at [right]. */
private fun Placeable.PlacementScope.placeRow(placeables: List<Placeable>, right: Int, y: Int, gap: Int) {
    var end = right
    placeables.asReversed().forEach { placeable ->
        placeable.place(end - placeable.width, y)
        end -= placeable.width + gap
    }
}

private fun List<Placeable>.height(gap: Int) = sumOf { it.height } + gap * (size - 1).coerceAtLeast(0)

private fun List<Placeable>.width() = maxOfOrNull { it.width } ?: 0

/**
 * The card scrolls in the room [belowTop] the buttons at the top rather than draw over them, as in the short
 * pane beside the forecast. Where even its [floor], its buttons and the first line of its name, does not fit
 * there, as in the short pane under the forecast, it keeps that much of the [whole] and draws over the rows at
 * the top, but not over the close button.
 */
private fun mapCardRoom(belowTop: Int, whole: Int, floor: Int): Int =
    if (belowTop >= floor) belowTop else minOf(floor, whole)

/** The heights of the map buttons in px; each group keeps [gap] below it, the lowest that to the attribution. */
internal class MapButtonColumn(upper: Int, val zoom: Int, lower: Int, val gap: Int) {
    /** North, the layers and Near me side by side. */
    val row = lower + gap

    /** North and the layers above Near me. */
    val essential = upper + gap + lower + gap

    /** With + and − between them. */
    val full = essential + zoom + gap

    /** The column with + and − where it fits in [room], else without them. */
    fun heightIn(room: Int): Int = if (room >= full) full else essential
}

/** The room for the map buttons in px, from the top of the layout. */
internal data class MapButtonRoom(
    /** The buttons stay below this line, which the row at the top ends at. */
    val top: Int,
    /** The line the close button ends above, which the buttons never pass; null without that button. */
    val rowTop: Int?,
    val aboveAttribution: Int,
    /** The card slot, which keeps its padding also without a card. */
    val cardHeight: Int,
    val hasCard: Boolean,
    /** The card leaves the column room at the right edge, so the buttons stand at the bottom. */
    val isBesideCard: Boolean,
    /** The zoom buttons fit left of the column without reaching the card. */
    val hasSideRoom: Boolean,
) {
    /** Where a column of [height] starts; null while the card leaves it no room. */
    fun columnY(height: Int): Int? {
        val lowest = aboveAttribution - height
        val aboveCard = aboveAttribution - cardHeight - height
        return when {
            isBesideCard -> lowest
            !hasCard -> aboveCard.coerceIn(minOf(top, lowest), lowest)
            aboveCard >= top -> minOf(aboveCard, lowest)
            else -> null
        }
    }
}

internal enum class ZoomPlace { COLUMN, BESIDE, NONE }

/** Where the map buttons go: the top of their column, or null while the card leaves them no room. */
internal data class MapButtonsPlacement(
    val columnY: Int?,
    /** The top of the row that north, the layers and Near me stand in instead of the column. */
    val rowY: Int?,
    val zoom: ZoomPlace,
    /** The top of + and − beside the column, level with Near me at the bottom. */
    val zoomBesideY: Int?,
    val aboveAttribution: Int,
)

/**
 * The zoom buttons come last, as a pinch does the same: where the column with them does not fit whole, they
 * stand left of the others, − level with Near me, and where not even there, they are not placed. Where the
 * others would climb over the close button, they stand in a row under it and give way to any card.
 */
internal fun placeMapButtons(column: MapButtonColumn, room: MapButtonRoom): MapButtonsPlacement {
    val fullY = room.columnY(column.full)?.takeIf { it >= room.top }
    val essentialY = room.columnY(column.essential)
    return when {
        fullY != null -> MapButtonsPlacement(fullY, null, ZoomPlace.COLUMN, null, room.aboveAttribution)
        room.rowTop != null && essentialY != null && essentialY < room.rowTop -> {
            val rowY = (room.aboveAttribution - room.cardHeight - column.row).coerceAtLeast(room.rowTop)
            MapButtonsPlacement(null, rowY.takeIf { !room.hasCard }, ZoomPlace.NONE, null, room.aboveAttribution)
        }
        else -> {
            val besideY = essentialY?.let { it + column.essential - column.gap - column.zoom }
                ?.takeIf { room.hasSideRoom && essentialY >= room.top && it >= room.top }
            val zoom = if (besideY != null) ZoomPlace.BESIDE else ZoomPlace.NONE
            MapButtonsPlacement(essentialY, null, zoom, besideY, room.aboveAttribution)
        }
    }
}

/** Plain discs in the slots of the buttons over a short pane: + and − stand beside the others. */
@Preview(showBackground = true, widthDp = 264, heightDp = 280)
@Composable
private fun MapBottomLayoutPreview() {
    CloudbasePredictorTheme {
        MapBottomLayout(
            groupTop = 68.dp,
            upperButtons = { PreviewDisc() },
            zoomButtons = {
                Column(verticalArrangement = Arrangement.spacedBy(BUTTON_GAP)) {
                    PreviewDisc()
                    PreviewDisc()
                }
            },
            lowerButtons = { PreviewDisc() },
            card = { Box(Modifier.fillMaxWidth().height(16.dp)) },
            timer = { PreviewDisc() },
            attribution = { MapAttributionStrip(text = PreviewData.mapAttributionText) },
            attributionMinHeight = 20.dp,
        )
    }
}

@Composable
private fun PreviewDisc() {
    Surface(modifier = Modifier.size(BUTTON_SIZE), shape = CircleShape, color = MaterialTheme.colorScheme.primary) {}
}
