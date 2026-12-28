package com.cloudbasepredictor.ui.screens.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** In dp at density 1: buttons of 48, gaps of 8, the row at the top ending at 68. */
class MapButtonPlacementTest {
    private val column = MapButtonColumn(upper = 48, zoom = 104, lower = 48, gap = 8)

    @Test
    fun aTallMap_hasZoomInTheColumn_justAboveTheAttribution() {
        val placement = placeMapButtons(column, room(aboveAttribution = 700))

        assertEquals(ZoomPlace.COLUMN, placement.zoom)
        // The card slot's padding of 16 stays below the column.
        assertEquals(700 - 16 - column.full, placement.columnY)
    }

    @Test
    fun aShortMap_hasZoomBeside_levelWithTheLowestButton() {
        val placement = placeMapButtons(column, room(aboveAttribution = 290))

        assertEquals(ZoomPlace.BESIDE, placement.zoom)
        val columnY = requireNotNull(placement.columnY)
        // − ends where Near me ends.
        assertEquals(columnY + column.essential - 8, requireNotNull(placement.zoomBesideY) + column.zoom)
    }

    @Test
    fun withoutRoomBeside_zoomStaysAway_andTheOthersKeepTheirPlace() {
        val placement = placeMapButtons(column, room(aboveAttribution = 290, hasSideRoom = false))

        assertEquals(ZoomPlace.NONE, placement.zoom)
        assertNull(placement.zoomBesideY)
        assertEquals(290 - 16 - column.essential, placement.columnY)
    }

    @Test
    fun whereEvenTheOthersClimb_zoomStaysAway() {
        val placement = placeMapButtons(column, room(aboveAttribution = 150))

        assertEquals(ZoomPlace.NONE, placement.zoom)
        // As low as they go, over the card slot's padding.
        assertEquals(150 - column.essential, placement.columnY)
    }

    @Test
    fun aTallCard_takesTheRoom_ofZoomFirst_thenOfAllButtons() {
        val withRoomBeside = placeMapButtons(column, room(aboveAttribution = 600, cardHeight = 400, hasCard = true))
        assertEquals(ZoomPlace.BESIDE, withRoomBeside.zoom)
        assertEquals(600 - 400 - column.essential, withRoomBeside.columnY)

        val withoutRoom = placeMapButtons(column, room(aboveAttribution = 600, cardHeight = 480, hasCard = true))
        assertNull(withoutRoom.columnY)
        assertEquals(ZoomPlace.NONE, withoutRoom.zoom)
    }

    @Test
    fun besideTheCard_theColumnStandsAtTheBottom() {
        val placement = placeMapButtons(
            column,
            room(aboveAttribution = 400, cardHeight = 300, hasCard = true, isBesideCard = true),
        )

        assertEquals(ZoomPlace.COLUMN, placement.zoom)
        assertEquals(400 - column.full, placement.columnY)
    }

    @Test
    fun aTurnedMap_countsNorthInTheColumn() {
        // North above the layers: 48 + 8 + 48.
        val withNorth = MapButtonColumn(upper = 104, zoom = 104, lower = 48, gap = 8)
        val tall = placeMapButtons(withNorth, room(aboveAttribution = 420))
        assertEquals(ZoomPlace.COLUMN, tall.zoom)
        assertEquals(420 - 16 - withNorth.full, tall.columnY)

        // Room for the column without north, 224, but not with it, 280.
        val short = placeMapButtons(withNorth, room(aboveAttribution = 330))
        assertEquals(ZoomPlace.BESIDE, short.zoom)
        assertEquals(330 - 16 - withNorth.essential, short.columnY)
    }

    @Test
    fun aTurnedMap_withACard_givesZoomWayFirst() {
        val withNorth = MapButtonColumn(upper = 104, zoom = 104, lower = 48, gap = 8)
        val beside = placeMapButtons(withNorth, room(aboveAttribution = 600, cardHeight = 300, hasCard = true))
        assertEquals(ZoomPlace.BESIDE, beside.zoom)
        assertEquals(600 - 300 - withNorth.essential, beside.columnY)

        val none = placeMapButtons(withNorth, room(aboveAttribution = 600, cardHeight = 380, hasCard = true))
        assertEquals(ZoomPlace.NONE, none.zoom)
        assertNull(none.columnY)
    }

    @Test
    fun underACloseButton_theOthersStandInARow_whereTheColumnWouldClimbOverIt() {
        val row = placeMapButtons(column, room(aboveAttribution = 150, rowTop = 68))
        assertNull(row.columnY)
        assertEquals(ZoomPlace.NONE, row.zoom)
        assertEquals(150 - 16 - column.row, row.rowY)
        // North takes its room beside the others, not above them.
        val withNorth = MapButtonColumn(upper = 104, zoom = 104, lower = 48, gap = 8)
        assertEquals(row, placeMapButtons(withNorth, room(aboveAttribution = 150, rowTop = 68)))

        // The row does not climb over the close button either.
        assertEquals(68, placeMapButtons(column, room(aboveAttribution = 125, rowTop = 68)).rowY)

        // Above the chips' lower edge, but still under the close button.
        val columnBesideTheChips = placeMapButtons(column, room(aboveAttribution = 190, top = 124, rowTop = 68))
        assertNull(columnBesideTheChips.rowY)
        assertEquals(190 - column.essential, columnBesideTheChips.columnY)
    }

    @Test
    fun underACloseButton_theRowGivesWayToACard() {
        listOf(false, true).forEach { isBesideCard ->
            val room = room(aboveAttribution = 150, cardHeight = 140, hasCard = true, isBesideCard, rowTop = 68)
            val placement = placeMapButtons(column, room)
            assertNull(placement.columnY)
            assertNull(placement.rowY)
        }
    }

    private fun room(
        aboveAttribution: Int,
        cardHeight: Int = 16,
        hasCard: Boolean = false,
        isBesideCard: Boolean = false,
        hasSideRoom: Boolean = true,
        top: Int = 68,
        rowTop: Int? = null,
    ) = MapButtonRoom(
        top = top,
        rowTop = rowTop,
        aboveAttribution = aboveAttribution,
        cardHeight = cardHeight,
        hasCard = hasCard,
        isBesideCard = isBesideCard,
        hasSideRoom = hasSideRoom,
    )
}
