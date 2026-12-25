@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.map

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import com.cloudbasepredictor.ui.places.launchSiteSheetBounds
import com.cloudbasepredictor.ui.places.launchSiteSheetRows
import com.cloudbasepredictor.ui.places.recentSheetRows
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.preferences.WebPreferencesState
import com.cloudbasepredictor.web.preview.WebPreviewData

/** The sheets that the chips of the map open, besides the favorites. */
enum class WebMapSheet {
    RECENT,
    LAUNCH_SITES,
}

/** What the DOM controls of the map tell about the sheets. */
class WebMapSheetCallbacks(
    val onRecentClick: () -> Unit,
    /** [center] is the middle of the map, null before it has loaded. */
    val onLaunchSitesClick: (center: PlaceLocation?) -> Unit,
    val onDeviceLocationChanged: (PlaceLocation?) -> Unit,
)

/**
 * The Recent and Launch sites sheets of the web map: which one is open, which one the card of one of
 * its places goes back to, and the rows of both.
 */
@Stable
internal class WebMapSheetsState(
    private val places: WebMapPlaces,
) {
    var openSheet by mutableStateOf<WebMapSheet?>(null)
    var behindCard by mutableStateOf<WebMapSheet?>(null)
    var nearMe by mutableStateOf(false)
    var deviceLocation by mutableStateOf<PlaceLocation?>(null)
    var mapCenter by mutableStateOf<PlaceLocation?>(null)
    var reference by mutableStateOf<PlaceLocation?>(null)
    var sites by mutableStateOf<List<ParaglidingLaunchSite>>(emptyList())

    /** The place of the last row that was tapped, counted so that a second tap flies there again. */
    var flyTarget by mutableStateOf<FlyTarget?>(null)
    var launchSiteRows by mutableStateOf<List<PlaceSheetRow>>(emptyList())
    var recentRows by mutableStateOf<List<PlaceSheetRow>>(emptyList())
    val recentList = LazyListState()
    val launchSitesList = LazyListState()

    /** The numbers of the launch sites on their flags while the sheet or the card of one of its rows is open. */
    val numbers: Map<String, Int>
        get() = if (WebMapSheet.LAUNCH_SITES == openSheet || WebMapSheet.LAUNCH_SITES == behindCard) {
            launchSiteRows.mapNotNull { row -> row.launchSite?.id?.let { id -> row.number?.let { id to it } } }.toMap()
        } else {
            emptyMap()
        }

    fun open(sheet: WebMapSheet, center: PlaceLocation?) {
        if (sheet == WebMapSheet.LAUNCH_SITES) {
            mapCenter = center ?: mapCenter
            reference = deviceLocation?.takeIf { nearMe } ?: mapCenter
        }
        behindCard = null
        openSheet = sheet
    }

    fun chooseNearMe(value: Boolean) {
        nearMe = value && deviceLocation != null
        reference = deviceLocation?.takeIf { nearMe } ?: mapCenter
    }

    fun reopenBehindCard() {
        val sheet = behindCard ?: return
        behindCard = null
        openSheet = sheet
    }

    fun clearRecent() = places.recent.clear()
}

/** A place that the map flies to; [count] tells one tap from the next on the same place. */
data class FlyTarget(val location: PlaceLocation, val count: Int)

@Composable
internal fun rememberWebMapSheets(
    repository: LaunchSiteRepository,
    favoritePlaces: List<SavedPlace>,
    preferences: WebPreferencesState,
    places: WebMapPlaces,
): WebMapSheetsState {
    val state = remember(places) { WebMapSheetsState(places) }
    val strings = LocalWebStrings.current.placeSheets.sheet
    val recent by places.recent.places.collectAsState()
    val reference = state.reference
    LaunchedEffect(reference, preferences.showLaunchSites) {
        state.sites = if (reference == null || !preferences.showLaunchSites) {
            emptyList()
        } else {
            runCatching { repository.getLaunchSites(launchSiteSheetBounds(reference)) }.getOrDefault(emptyList())
        }
    }
    val altitudeUnit = preferences.unitPreset.resolveDisplayUnits().altitude
    state.launchSiteRows = remember(state.sites, reference, favoritePlaces, altitudeUnit, strings) {
        reference?.let { launchSiteSheetRows(state.sites, it, favoritePlaces, altitudeUnit, strings.rows) }.orEmpty()
    }
    state.recentRows = remember(recent, favoritePlaces, strings, state.openSheet) {
        recentSheetRows(recent, favoritePlaces, places.nowMillis(), places.timeFormat, strings.rows)
    }
    return state
}

/** Shows the open sheet; a tap on a row closes it and shows the place on the map with its card. */
@Composable
internal fun WebMapSheetHost(
    sheets: WebMapSheetsState,
    onPlaceShown: (PlaceSheetRow) -> Unit,
    onAddFavorite: (PlaceSheetRow) -> Unit,
) {
    val sheet = sheets.openSheet ?: return
    WebPlacesSheet(
        sheet = sheet,
        rows = if (sheet == WebMapSheet.LAUNCH_SITES) sheets.launchSiteRows else sheets.recentRows,
        nearMe = sheets.nearMe.takeIf { sheets.deviceLocation != null },
        onNearMeChange = sheets::chooseNearMe,
        onRowClick = { row ->
            sheets.openSheet = null
            sheets.behindCard = sheet
            onPlaceShown(row)
            sheets.flyTarget = FlyTarget(row.location, (sheets.flyTarget?.count ?: 0) + 1)
        },
        onStarClick = onAddFavorite,
        onClearRecent = sheets::clearRecent,
        onDismiss = { sheets.openSheet = null },
        listState = if (sheet == WebMapSheet.LAUNCH_SITES) sheets.launchSitesList else sheets.recentList,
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
        Text(sheets.recentRows.size.toString())
    }
}
