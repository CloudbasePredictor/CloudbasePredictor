@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.ui.places.findSearchedLaunchSite
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.ui.places.townsNotice
import com.cloudbasepredictor.ui.places.isSearching
import com.cloudbasepredictor.ui.places.emptyText
import com.cloudbasepredictor.ui.places.MapSearchStrings
import com.cloudbasepredictor.ui.places.MapPlacesSheet
import com.cloudbasepredictor.ui.places.MapSearchEffects
import com.cloudbasepredictor.model.PlaceLocation
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.places.MapPlacesInputs
import com.cloudbasepredictor.ui.places.MapPlacesSheetsEffects
import com.cloudbasepredictor.ui.places.MapPlacesSheetsState
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import com.cloudbasepredictor.ui.places.rememberMapPlacesSheetsState
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.preferences.WebPreferencesState
import com.cloudbasepredictor.web.preview.WebPreviewData

/** The shared state of the sheets, fed from the stores and strings of the browser. */
@Composable
internal fun rememberWebMapSheets(
    repository: LaunchSiteRepository,
    favoritePlaces: List<SavedPlace>,
    preferences: WebPreferencesState,
    places: WebMapPlaces,
): MapPlacesSheetsState {
    val state = rememberMapPlacesSheetsState()
    val strings = LocalWebStrings.current.placeSheets.sheet
    val recent by places.recent.places.collectAsState()
    val altitudeUnit = preferences.unitPreset.resolveDisplayUnits().altitude
    state.inputs = remember(favoritePlaces, recent, altitudeUnit, strings, places) {
        MapPlacesInputs(favoritePlaces, recent, altitudeUnit, strings.rows, places.timeFormat, places.nowMillis)
    }
    MapPlacesSheetsEffects(
        state = state,
        showLaunchSites = preferences.showLaunchSites,
        mapCenter = { null },
        loadLaunchSites = repository::getLaunchSitesOrFail,
    )
    return state
}

/** What the search of the map shows now, from the shared state of the sheets. */
/** The search of the map while it is open: it asks for the rows of [WebMapPlaces.placeSearch], where there is one. */
@Composable
internal fun WebMapSearchEffects(places: WebMapPlaces, sheets: MapPlacesSheetsState, origin: () -> PlaceLocation?) {
    places.placeSearch?.let { search -> MapSearchEffects(state = sheets, placeSearch = search, origin = origin) }
}

/** What the search shows; null where the map has no search. */
internal fun WebMapPlaces.searchView(sheets: MapPlacesSheetsState, strings: MapSearchStrings): WebMapSearchView? =
    placeSearch?.let { webMapSearchView(sheets, strings) }

internal fun webMapSearchView(sheets: MapPlacesSheetsState, strings: MapSearchStrings): WebMapSearchView {
    val search = sheets.search
    val rows = sheets.searchRows
    return WebMapSearchView(
        text = search.text,
        isOpen = sheets.openSheet == MapPlacesSheet.SEARCH,
        rows = rows,
        message = when {
            sheets.openSheet != MapPlacesSheet.SEARCH || rows.isNotEmpty() -> null
            search.isSearching -> strings.searching
            else -> search.emptyText(strings)
        },
        notice = search.townsNotice(strings),
        strings = strings,
    )
}

/** What the field of the search does to the shared state; a pick shows the place with [onPicked]. */
internal fun webMapSearchCallbacks(sheets: MapPlacesSheetsState, onPicked: (PlaceSheetRow) -> Unit) =
    WebMapSearchCallbacks(
        onTextChanged = { text ->
            sheets.search.text = text
            if (sheets.openSheet != MapPlacesSheet.SEARCH) sheets.openSearch()
        },
        onOpen = { if (sheets.openSheet != MapPlacesSheet.SEARCH) sheets.openSearch() },
        onClose = sheets::dismiss,
        onClear = { sheets.search.text = "" },
        onPick = { row ->
            sheets.showRow(row)
            onPicked(row)
        },
    )

/**
 * The launch site whose details a row still needs: one of the search that is neither a favorite nor among the
 * [known] sites; null for any other row, or when it is not found.
 */
internal suspend fun PlaceSheetRow.launchSiteToLoad(
    known: ParaglidingLaunchSite?,
    repository: LaunchSiteRepository,
): ParaglidingLaunchSite? =
    if (known != null || favorite != null) null else findSearchedLaunchSite(repository::getLaunchSitesOrFail)

/** Shows the open sheet; a tap on a row closes it and shows the place on the map with its card. */
@Composable
internal fun WebMapSheetHost(
    sheets: MapPlacesSheetsState,
    onPlaceShown: (PlaceSheetRow) -> Unit,
    onAddFavorite: (PlaceSheetRow) -> Unit,
    onClearRecent: () -> Unit,
) {
    // The search shows as HTML over the map, like its field.
    val sheet = sheets.openSheet?.takeIf { it != MapPlacesSheet.SEARCH } ?: return
    WebPlacesSheet(
        state = sheets,
        sheet = sheet,
        onRowClick = onPlaceShown,
        onStarClick = onAddFavorite,
        onClearRecent = onClearRecent,
    )
}

@Preview(name = "Web map sheets", showBackground = true, widthDp = 390, heightDp = 700)
@Composable
private fun WebMapSheetsPreview() {
    CloudbasePredictorTheme {
        val sheets = rememberWebMapSheets(
            repository = WebPreviewData.launchSiteRepository,
            favoritePlaces = WebPreviewData.favoritePlaces,
            preferences = WebPreviewData.preferences,
            places = WebPreviewData.mapPlaces,
        )
        Text(sheets.launchSiteRows.size.toString())
    }
}
