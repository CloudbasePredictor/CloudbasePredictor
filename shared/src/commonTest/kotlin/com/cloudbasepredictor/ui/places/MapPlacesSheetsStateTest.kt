package com.cloudbasepredictor.ui.places

import androidx.compose.runtime.saveable.SaverScope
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
    }

    /** Opens the launch sites around the map center, as the effect then loads them. */
    private fun MapPlacesSheetsState.openLoaded(at: PlaceLocation = center) {
        openLaunchSites(at)
        sitesLoaded(at, PlacesSheetPreviewData.launchSites)
    }

    @Test
    fun launchSites_areNumberedByDistanceFromTheMapCenter_andTheFlagsCarryTheNumbers() {
        val state = state()
        state.openLoaded()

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

        state.openLoaded()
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
        state.openLoaded()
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

    @Test
    fun launchSites_loadFirst_thenFailWithRetry_andNeverShowAnEarlierArea() {
        val state = state()
        state.openLaunchSites(center)
        assertTrue(state.isLoadingSites)
        assertFalse(state.hasSitesFailed)
        assertTrue(state.launchSiteRows.isEmpty())

        state.sitesLoaded(center, null)
        assertFalse(state.isLoadingSites)
        assertTrue(state.hasSitesFailed)

        val attempt = state.loadAttempt
        state.retrySites()
        assertEquals(attempt + 1, state.loadAttempt)
        assertTrue(state.isLoadingSites)
        state.sitesLoaded(center, PlacesSheetPreviewData.launchSites)
        assertTrue(state.launchSiteRows.isNotEmpty())

        // Near me looks elsewhere: the sites of the map area are not shown measured from the device.
        state.deviceLocation = device
        state.chooseNearMe(true)
        assertTrue(state.isLoadingSites)
        assertTrue(state.launchSiteRows.isEmpty())
        assertTrue(state.numbers.isEmpty())
        // A late answer for the map area changes nothing.
        state.sitesLoaded(center, PlacesSheetPreviewData.launchSites)
        assertTrue(state.isLoadingSites)
    }

    @Test
    fun recreatedWithNearMe_measuresFromTheDeviceOnceItsLocationArrives() {
        val saved = state().apply {
            deviceLocation = device
            openLoaded()
            chooseNearMe(true)
        }
        val restored = turned(saved)
        restored.inputs = PlacesSheetPreviewData.inputs
        assertTrue(restored.nearMe)
        assertEquals(center, restored.reference)
        assertNull(restored.nearMeChoice)

        restored.deviceLocation = device

        assertEquals(device, restored.reference)
        assertEquals(true, restored.nearMeChoice)

        // Without the location again the sheet measures from the map center and says so.
        restored.deviceLocation = null
        assertEquals(center, restored.reference)
        assertNull(restored.nearMeChoice)
    }

    @Test
    fun nearMe_aCloseFix_keepsTheRowsAndTheirArea_withoutLoadingAgain() {
        val state = nearMeLoaded()
        val rows = state.launchSiteRows
        val numbers = state.numbers

        // About 110 m north: GPS jitter, or a walk across the take-off.
        state.deviceLocation = PlaceLocation(latitude = device.latitude + 0.001, longitude = device.longitude)

        assertEquals(device, state.reference)
        assertFalse(state.isLoadingSites)
        assertEquals(rows, state.launchSiteRows)
        assertEquals(numbers, state.numbers)
    }

    @Test
    fun nearMe_aFarFix_loadsAroundTheDevice_andKeepsTheEarlierRowsMeanwhile() {
        val state = nearMeLoaded()
        // About 5.5 km north.
        val moved = PlaceLocation(latitude = device.latitude + 0.05, longitude = device.longitude)

        state.deviceLocation = moved

        assertEquals(moved, state.reference)
        assertFalse(state.isLoadingSites)
        assertTrue(state.launchSiteRows.isNotEmpty())
        val reloaded = PlacesSheetPreviewData.launchSites.take(1)
        state.sitesLoaded(moved, reloaded)
        assertEquals(reloaded.map { it.name }, state.launchSiteRows.map { it.title })
    }

    /** The launch sites loaded around the device, with Near me chosen. */
    private fun nearMeLoaded() = state().apply {
        deviceLocation = device
        openLoaded()
        chooseNearMe(true)
        sitesLoaded(device, PlacesSheetPreviewData.launchSites)
        assertTrue(launchSiteRows.isNotEmpty())
    }

    @Test
    fun recreatedBehindACard_keepsTheAreaOfTheSheet() {
        val saved = state().apply {
            openLoaded()
            showRow(launchSiteRows[2])
        }
        val restored = turned(saved)

        assertEquals(MapPlacesSheet.LAUNCH_SITES, restored.behindCard)
        assertEquals(center, restored.reference)
    }

    private val saverScope = SaverScope { true }

    /** The state as it comes back after the device turned. */
    private fun turned(state: MapPlacesSheetsState): MapPlacesSheetsState {
        val saver = MapPlacesSheetsState.Saver
        return requireNotNull(saver.restore(requireNotNull(with(saver) { saverScope.save(state) })))
    }
}
