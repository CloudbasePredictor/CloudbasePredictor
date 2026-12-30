package com.cloudbasepredictor.ui.places

import androidx.compose.runtime.saveable.SaverScope
import com.cloudbasepredictor.data.search.PlaceSearchResult
import com.cloudbasepredictor.data.search.PlaceSearchResultKind
import com.cloudbasepredictor.data.search.PlaceSearchState
import com.cloudbasepredictor.data.search.SearchOrigin
import com.cloudbasepredictor.data.search.TownSearchStatus
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapSearchTest {
    private val strings = PlacesSheetPreviewData.strings.search
    private val texts = PlacesSheetPreviewData.strings.rows

    private fun open(text: String, answer: PlaceSearchState?) = MapPlacesSheetsState().apply {
        inputs = PlacesSheetPreviewData.inputs
        openSearch()
        search.text = text
        search.results = answer
    }

    private fun distance(meters: Double) = formatDistance(meters, AltitudeUnit.METERS)

    private fun answer(text: String, towns: TownSearchStatus, vararg results: PlaceSearchResult) =
        PlaceSearchState(query = text, results = results.toList(), towns = towns)

    @Test
    fun rows_describeEachSourceInTheOrderOfTheSearch() {
        val rows = open(PlacesSheetPreviewData.searchText, PlacesSheetPreviewData.searchResults).searchRows

        val launchSite = PlaceSheetRowKind.LAUNCH_SITE
        val kinds = listOf(PlaceSheetRowKind.FAVORITE, launchSite, launchSite, PlaceSheetRowKind.TOWN)
        assertEquals(kinds, rows.map { it.kind })
        assertEquals("Favorite · ${distance(160.0)}", rows[0].detail)
        assertTrue(rows[0].isFavorite)
        assertEquals("Launch site · DE · ${distance(900.0)}", rows[1].detail)
        assertEquals("brauneck-sw", rows[1].searchedLaunchSiteId)
        assertEquals("Town · Bavaria, Germany · ${distance(101_000.0)}", rows[3].detail)
        assertNull(rows[3].searchedLaunchSiteId)
    }

    @Test
    fun aFavoriteResult_selectsTheSavedFavorite() {
        val favorite = ForecastPreviewData.favoritePlaces.first()
        val result = PlaceSearchResult(
            kind = PlaceSearchResultKind.FAVORITE,
            id = favorite.id,
            name = favorite.name,
            detail = null,
            latitude = favorite.latitude,
            longitude = favorite.longitude,
            distanceMeters = null,
        )
        val favorites = ForecastPreviewData.favoritePlaces
        val row = searchSheetRows(listOf(result), favorites, AltitudeUnit.METERS, texts).single()

        assertEquals(SheetPlaceSelection.Favorite(favorite), row.selection(emptyList()))
    }

    @Test
    fun anEmptyField_tellsWhatTheSearchLooksThrough() {
        val search = open("", null).search

        assertEquals(strings.hint, search.emptyText(strings))
        assertFalse(search.isSearching)
        assertNull(search.townsNotice(strings))
    }

    @Test
    fun openedAgainWhereItsAnswerWasMeasured_keepsThatAnswer() {
        val search = open("br", answer("br", TownSearchStatus.READY)).search
        search.resultsOrigin = SearchOrigin(47.6, 11.5)

        assertEquals("br", search.keptAnswerText(SearchOrigin(47.6, 11.5)))
    }

    @Test
    fun openedAgainAfterTheMapMoved_searchesAgain() {
        val search = open("br", answer("br", TownSearchStatus.READY)).search
        search.resultsOrigin = SearchOrigin(47.6, 11.5)

        assertNull(search.keptAnswerText(SearchOrigin(48.27, 10.62)))
    }

    @Test
    fun openedAgainWithoutTheTowns_searchesAgain() {
        val search = open("br", answer("br", TownSearchStatus.OFFLINE)).search

        assertNull(search.keptAnswerText(null))
    }

    @Test
    fun oneCharacterWithoutAFavorite_tellsWhatTheSearchLooksThrough() {
        val search = open("b", answer("b", TownSearchStatus.OFF)).search

        assertEquals(strings.hint, search.emptyText(strings))
    }

    @Test
    fun twoCharacters_searchUntilTheTownsHaveAnswered() {
        val state = open("br", answer("br", TownSearchStatus.LOADING))

        assertTrue(state.search.isSearching)
        assertTrue(state.searchRows.isEmpty())

        state.search.results = answer("br", TownSearchStatus.READY)
        assertFalse(state.search.isSearching)
    }

    @Test
    fun offline_keepsTheOtherResults_andSaysSo() {
        val launch = PlacesSheetPreviewData.searchResults.results[1]
        val state = open("brau", answer("brau", TownSearchStatus.OFFLINE, launch))

        assertEquals(1, state.searchRows.size)
        assertEquals(strings.townsOffline, state.search.townsNotice(strings))
        assertFalse(state.search.isSearching)
    }

    @Test
    fun noResults_sayNothingWasFoundForTheText() {
        val search = open(" xyzzy ", answer(" xyzzy ", TownSearchStatus.READY)).search

        assertEquals("Nothing found for “xyzzy”", search.emptyText(strings))
        assertFalse(search.isSearching)
    }

    @Test
    fun aGeocodingError_saysTheTownsFailed() {
        val search = open("brau", answer("brau", TownSearchStatus.ERROR)).search

        assertEquals(strings.townsFailed, search.townsNotice(strings))
    }

    @Test
    fun anAnswerForAnEarlierText_isNotShown() {
        val state = open("braun", PlacesSheetPreviewData.searchResults)

        assertNull(state.search.current)
        assertTrue(state.searchRows.isEmpty())
        assertTrue(state.search.isSearching)
    }

    @Test
    fun theRowsShowOnlyWhileTheSearchIsOpen() {
        val state = open(PlacesSheetPreviewData.searchText, PlacesSheetPreviewData.searchResults)
        state.dismiss()

        assertTrue(state.searchRows.isEmpty())
        assertEquals(PlacesSheetPreviewData.searchText, state.search.text)
    }

    @Test
    fun aRowTap_closesTheSearch_andBackFromTheCardOpensItWithItsText() {
        val state = open(PlacesSheetPreviewData.searchText, PlacesSheetPreviewData.searchResults)
        val row = state.searchRows[3]

        state.showRow(row)
        assertNull(state.openSheet)
        assertEquals(row.location, state.flyTarget?.location)
        assertTrue(state.reopensOnBack)

        state.reopenBehindCard()
        assertEquals(MapPlacesSheet.SEARCH, state.openSheet)
        assertEquals(PlacesSheetPreviewData.searchText, state.search.text)
    }

    @Test
    fun theTypedText_isKeptWhenTheDeviceTurns() {
        val state = open(PlacesSheetPreviewData.searchText, PlacesSheetPreviewData.searchResults)
        val saver = MapPlacesSheetsState.Saver
        val restored = requireNotNull(saver.restore(requireNotNull(with(saver) { SaverScope { true }.save(state) })))

        assertEquals(MapPlacesSheet.SEARCH, restored.openSheet)
        assertEquals(PlacesSheetPreviewData.searchText, restored.search.text)
    }

    @Test
    fun aSearchedLaunchSite_findsItsDetailsAroundItsPoint() = runTest {
        val row = open(PlacesSheetPreviewData.searchText, PlacesSheetPreviewData.searchResults).searchRows[1]
        val site = ParaglidingLaunchSite(id = "brauneck-sw", name = "Brauneck SW", latitude = 47.665, longitude = 11.52)

        assertEquals(site, row.findSearchedLaunchSite { bounds ->
            val point = row.location
            assertTrue(point.latitude in bounds.south..bounds.north && point.longitude in bounds.west..bounds.east)
            listOf(site)
        })
        assertNull(row.findSearchedLaunchSite { emptyList() })
        assertNull(row.findSearchedLaunchSite { error("offline") })
    }

    @Test
    fun aLaunchJoinedIntoAnotherOne_isFoundByItsFormerId() = runTest {
        val row = open(PlacesSheetPreviewData.searchText, PlacesSheetPreviewData.searchResults).searchRows[1]
        val near = ParaglidingLaunchSite(id = "pge:1", name = "Brauneck", latitude = 47.665, longitude = 11.518)
        val joined = near.copy(id = "pge:2", members = listOf("pge:2", "brauneck-sw"))

        assertEquals(joined, row.findSearchedLaunchSite { listOf(near, joined) })
    }

    @Test
    fun anotherNameThatMatched_isInTheRow() {
        val found = PlacesSheetPreviewData.searchResults.results[1].copy(matchedName = "Brauneckhaus")
        val row = open("brauneckh", answer("brauneckh", TownSearchStatus.READY, found)).searchRows.single()

        assertEquals("Brauneck SW", row.title)
        assertEquals("Launch site · Brauneckhaus · DE · ${distance(900.0)}", row.detail)
    }

    @Test
    fun aTown_isNoLaunchSite() = runTest {
        val town = open(PlacesSheetPreviewData.searchText, PlacesSheetPreviewData.searchResults).searchRows[3]

        assertNull(town.findSearchedLaunchSite { error("not asked") })
        assertTrue(town.selection(emptyList()) is SheetPlaceSelection.Point)
    }
}
