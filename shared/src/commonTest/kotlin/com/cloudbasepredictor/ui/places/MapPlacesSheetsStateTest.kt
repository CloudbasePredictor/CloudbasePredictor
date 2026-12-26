package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapPlacesSheetsStateTest {
    private val center = PlacesSheetPreviewData.mapCenter
    private val device = PlaceLocation(latitude = 47.70, longitude = 11.56)

    private fun state() = MapPlacesSheetsState().apply {
        inputs = PlacesSheetPreviewData.inputs
        sites = PlacesSheetPreviewData.launchSites
    }

    @Test
    fun launchSites_areNumberedByDistanceFromTheMapCenter_andTheFlagsCarryTheNumbers() {
        val state = state()
        state.openLaunchSites(center)

        assertEquals(MapPlacesSheet.LAUNCH_SITES, state.openSheet)
        assertEquals(center, state.reference)
        val rows = state.launchSiteRows
        assertEquals((1..rows.size).toList(), rows.map { it.number })
        assertEquals("Brauneck Nord", rows.first().title)
        assertEquals(rows.associate { it.launchSite!!.id to it.number!! }, state.numbers)
    }

    @Test
    fun numbers_showOnlyWhileTheLaunchSitesOrTheCardOfOneOfTheirRowsAreOpen() {
        val state = state()
        state.openRecent()
        assertTrue(state.numbers.isEmpty())

        state.openLaunchSites(center)
        state.showRow(state.launchSiteRows.first())
        assertTrue(state.numbers.isNotEmpty())

        state.forgetBehindCard()
        assertTrue(state.numbers.isEmpty())
    }

    @Test
    fun nearMe_isOfferedOnceTheDeviceIsKnown_andMeasuresFromIt() {
        val state = state()
        state.openLaunchSites(center)
        assertNull(state.nearMeChoice)

        state.chooseNearMe(true)
        assertFalse(state.nearMe)

        state.deviceLocation = device
        assertEquals(false, state.nearMeChoice)
        state.chooseNearMe(true)
        assertEquals(true, state.nearMeChoice)
        assertEquals(device, state.reference)

        state.chooseNearMe(false)
        assertEquals(center, state.reference)
    }

    @Test
    fun rowTap_closesTheSheet_fliesThere_andBackReopensIt() {
        val state = state()
        state.openLaunchSites(center)
        val row = state.launchSiteRows[1]

        state.showRow(row)
        assertNull(state.openSheet)
        assertEquals(row.location, state.flyTarget?.location)
        assertTrue(state.reopensOnBack)

        state.showRow(row)
        assertEquals(2, state.flyTarget?.count)

        assertTrue(state.reopenBehindCard())
        assertEquals(MapPlacesSheet.LAUNCH_SITES, state.openSheet)
        assertFalse(state.reopensOnBack)
        assertFalse(state.reopenBehindCard())
    }

    @Test
    fun anotherSelection_forgetsTheSheetBehindTheCard() {
        val state = state()
        state.openRecent()
        state.showRow(state.recentRows.first())

        state.forgetBehindCard()

        assertFalse(state.reopensOnBack)
        assertFalse(state.reopenBehindCard())
        assertNull(state.openSheet)
    }

    @Test
    fun recent_listsThePlacesWhileItsSheetIsOpen() {
        val state = state()
        assertTrue(state.recentRows.isEmpty())

        state.openRecent()

        assertEquals(PlacesSheetPreviewData.recentRows, state.recentRows)
        state.dismiss()
        assertNull(state.openSheet)
    }

    @Test
    fun recreatedSheet_looksAroundTheMapCenterAgain() {
        val state = MapPlacesSheetsState(openSheet = MapPlacesSheet.LAUNCH_SITES, nearMe = true)
        state.inputs = PlacesSheetPreviewData.inputs
        assertNull(state.reference)
        assertTrue(state.launchSiteRows.isEmpty())

        state.lookAround(center)

        assertEquals(center, state.reference)
    }
}
