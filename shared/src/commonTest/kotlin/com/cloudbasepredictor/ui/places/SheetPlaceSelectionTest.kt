package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.data.place.RecentPlaceKind
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SheetPlaceSelectionTest {
    private val site = PlacesSheetPreviewData.launchSites.first()
    private val siteLocation = PlaceLocation(site.latitude, site.longitude, site.name)
    private val favorite = SavedPlace("fav", "Home hill", 47.1, 11.0, isFavorite = true)

    private fun recentRow(location: PlaceLocation) = PlaceSheetRow(
        key = location.name.orEmpty(),
        title = location.name.orEmpty(),
        detail = "",
        kind = PlaceSheetRowKind.RECENT,
        location = location,
        isFavorite = false,
    )

    @Test
    fun launchSiteRow_selectsItsSite() {
        val row = PlacesSheetPreviewData.launchSiteRows.first()
        assertEquals(SheetPlaceSelection.LaunchSite(row.launchSite!!), row.selection(emptyList()))
    }

    @Test
    fun recentPlace_isTheKnownLaunchSiteOfTheSameNameNearby() {
        assertEquals(SheetPlaceSelection.LaunchSite(site), recentRow(siteLocation).selection(listOf(site)))
    }

    @Test
    fun renamedRecentLaunchUsesItsOtherNameWithinReach() {
        val renamed = site.copy(id = "merged", name = "New name", otherNames = listOf(site.name))
        val row = recentRow(siteLocation)
        assertEquals(SheetPlaceSelection.LaunchSite(renamed), row.selection(listOf(renamed)))
        assertEquals(SheetPlaceSelection.LaunchSite(site), row.selection(listOf(renamed, site)))
        assertTrue(row.selection(listOf(renamed.copy(latitude = site.latitude + 0.001))) is SheetPlaceSelection.Point)
    }

    @Test
    fun searchedLaunchUsesItsIdOrMergedMemberEvenWithANeighborOfTheSameName() {
        val merged = site.copy(id = "merged", members = listOf("searched"))
        val exact = site.copy(id = "searched")
        val row = recentRow(siteLocation).copy(searchedLaunchSiteId = exact.id)

        assertEquals(SheetPlaceSelection.LaunchSite(exact), row.selection(listOf(site, merged, exact)))
        assertEquals(SheetPlaceSelection.LaunchSite(merged), row.selection(listOf(site, merged)))
        assertTrue(row.selection(listOf(site)) is SheetPlaceSelection.Point)
        assertEquals(SheetPlaceSelection.Favorite(favorite), row.copy(favorite = favorite).selection(listOf(exact)))
    }

    @Test
    fun recentPlace_withAnotherName_staysAPointUnderItsName() {
        val selection = recentRow(siteLocation.copy(name = "Picnic")).selection(listOf(site))
        assertTrue(selection is SheetPlaceSelection.Point)
        assertEquals("Picnic", selection.place.name)
    }

    @Test
    fun favoriteRow_selectsTheFavorite() {
        val row = PlaceSheetRow(
            key = "favorite-${favorite.id}",
            title = favorite.name,
            detail = "",
            kind = PlaceSheetRowKind.FAVORITE,
            location = PlaceLocation.fromSavedPlace(favorite),
            isFavorite = true,
            favorite = favorite,
        )
        assertEquals(SheetPlaceSelection.Favorite(favorite), row.selection(listOf(site)))
    }

    @Test
    fun star_savesThePlaceAsFavoriteUnderItsName() {
        val saved = siteLocation.toNewFavorite()
        assertEquals(site.name, saved.name)
        assertTrue(saved.isFavorite)
    }

    @Test
    fun aPlaceOpenedWithoutTheMap_isRecent_andAKnownLaunchSiteStaysOne() {
        val recent = RecentPlacesStore(InMemoryKeyValueStorage()) { 1_000L }
        recent.record(siteLocation, RecentPlaceKind.LAUNCH_SITE)
        val point = PlaceLocation(46.0, 10.0)

        recent.recordOpened(point, listOf(favorite))
        recent.recordOpened(PlaceLocation.fromSavedPlace(favorite), listOf(favorite))
        recent.recordOpened(siteLocation, listOf(favorite))

        assertEquals(
            listOf(
                site.name to RecentPlaceKind.LAUNCH_SITE,
                // The name of a favorite is read from the favorite.
                null to RecentPlaceKind.FAVORITE,
                null to RecentPlaceKind.POINT,
            ),
            recent.places.value.map { it.name to it.kind },
        )
    }

    @Test
    fun recentKind_isTheLaunchSite_elseTheFavoriteWithinReachOrThePoint() {
        val nearFavorite = PlaceLocation(favorite.latitude + 0.0005, favorite.longitude)
        assertEquals(RecentPlaceKind.LAUNCH_SITE, recentPlaceKind(nearFavorite, isLaunchSite = true, listOf(favorite)))
        assertEquals(RecentPlaceKind.FAVORITE, recentPlaceKind(nearFavorite, isLaunchSite = false, listOf(favorite)))
        assertEquals(RecentPlaceKind.LAUNCH_SITE, recentPlaceKind(siteLocation, isLaunchSite = true, listOf(favorite)))
        assertEquals(RecentPlaceKind.POINT, recentPlaceKind(siteLocation, isLaunchSite = false, emptyList()))
    }
}
