@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.map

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

/** Shows the open sheet; a tap on a row closes it and shows the place on the map with its card. */
@Composable
internal fun WebMapSheetHost(
    sheets: MapPlacesSheetsState,
    onPlaceShown: (PlaceSheetRow) -> Unit,
    onAddFavorite: (PlaceSheetRow) -> Unit,
    onClearRecent: () -> Unit,
) {
    val sheet = sheets.openSheet ?: return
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
