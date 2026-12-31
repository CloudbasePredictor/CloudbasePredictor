package com.cloudbasepredictor.web.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.launch.LaunchTextTranslationStore
import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.model.LaunchTextCatalog
import com.cloudbasepredictor.model.LaunchTextLanguages
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.data.search.PlaceSearch
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import com.cloudbasepredictor.ui.panes.RestingMapLoader
import com.cloudbasepredictor.ui.places.LocalTimeFormat
import com.cloudbasepredictor.ui.places.LocationAccess
import com.cloudbasepredictor.ui.places.NearMeAction
import com.cloudbasepredictor.ui.places.NearMeCard
import com.cloudbasepredictor.ui.places.MapSearchStrings
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import com.cloudbasepredictor.web.WebRouteState
import com.cloudbasepredictor.web.preferences.WebPreferencesState
import com.cloudbasepredictor.web.preview.WebPreviewData
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class WebMapMarker(
    val id: String,
    val location: PlaceLocation,
    val title: String,
    val kind: WebMapMarkerKind,
    val launchSite: ParaglidingLaunchSite? = null,
    /** The number of the row of the open Launch sites sheet, shown on the flag. */
    val number: Int? = null,
)

/** What the Recent and Launch sites sheets and the card of a launch site need from the app. */
class WebMapPlaces(
    val recent: RecentPlacesStore,
    val timeFormat: LocalTimeFormat,
    val nowMillis: () -> Long,
    val launchTextTranslations: LaunchTextTranslationStore,
    /** The search by name of the map; null leaves the search out. */
    val placeSearch: PlaceSearch? = null,
) {
    private val device = MutableStateFlow<PlaceLocation?>(null)

    /** The device location as the map learns it, for the distances of the lists; null while it is unknown. */
    val deviceLocation: StateFlow<PlaceLocation?> = device.asStateFlow()

    fun onDeviceLocationChanged(location: PlaceLocation?) {
        device.value = location
    }
}

enum class WebMapMarkerKind {
    FAVORITE,
    SELECTED,
    LAUNCH_SITE,

    /** A favorite saved on top of a launch site — drawn once as a flag in the favorite color. */
    FAVORITE_LAUNCH_SITE,
}

data class WebMapRenderState(
    val initialCamera: MapCameraPosition,
    val layer: MapLayerPreference,
    val markers: List<WebMapMarker>,
    val selectedLaunchSite: ParaglidingLaunchSite? = null,
    val launchFavoriteName: String? = null,
    /** The languages whose machine translation the card of a launch site shows. */
    val translationCatalog: LaunchTextCatalog? = null,
    val translatedLaunchTexts: Set<LaunchTextLanguages> = emptySet(),
    val altitudeUnit: AltitudeUnit = AltitudeUnit.METERS,
    val showLaunchSites: Boolean = false,
    /** Sources of the shown launch sites that this version does not know. */
    val newLaunchSources: List<String> = emptyList(),
    /** The map leads to the favorites and the settings itself, for screens without the navigation rail. */
    val showsNavigation: Boolean = false,
    /** What the map has to do with the forecast in the same window; null where the map has the window to itself. */
    val pane: WebMapPane? = null,
    /** The "My location" card of Near me, in the place of that of a selection; null while it is closed. */
    val nearMe: NearMeCard? = null,
    /** [com.cloudbasepredictor.ui.places.NearMeKind] of the status of Near me, for the checks of the page. */
    val nearMeStatus: String? = null,
    /** A sheet of places is open over the map: Escape is its own then. */
    val hasSheet: Boolean = false,
    /** The search at the top of the map; null leaves it out. */
    val search: WebMapSearchView? = null,
)

/** What the search of the map shows: its field and, while it is open, the results under it. */
data class WebMapSearchView(
    val text: String,
    val isOpen: Boolean,
    val rows: List<PlaceSheetRow>,
    /** Instead of the rows while there are none: what the search looks through, that it searches, or found nothing. */
    val message: String?,
    /** Above the rows, when the towns could not be asked. */
    val notice: String?,
    val strings: MapSearchStrings,
)

/** The map in a window where the forecast can stand beside it: a tap opens the forecast at once. */
data class WebMapPane(
    /** The place of the forecast beside the map, which stays in the center; null without one. */
    val forecastPlace: PlaceLocation?,
    /** Whether the map can be closed: it cannot when it stands alone. */
    val canClose: Boolean,
    /** [ForecastMapLoads.openings]: another number brings the map back to the place. */
    val openings: Int = 0,
)

@Composable
internal expect fun WebMapDestination(
    routeState: WebRouteState,
    preferences: WebPreferencesState,
    favoritePlaces: List<SavedPlace>,
    savedCamera: MapCameraPosition?,
    launchSiteRepository: LaunchSiteRepository,
    onMapLayerSelected: (MapLayerPreference) -> Unit,
    onLocationConfirmed: (PlaceLocation) -> Unit,
    onCameraChanged: (MapCameraPosition) -> Unit,
    onAddFavorite: (SavedPlace) -> Unit,
    onFavoritesClick: () -> Unit,
    onSettingsClick: () -> Unit,
    places: WebMapPlaces,
    modifier: Modifier = Modifier,
    pane: WebMapPane? = null,
    onClose: () -> Unit = {},
    /** Loads the forecast beside the map once the user has moved it; also after the map closes. */
    forecastLoader: RestingMapLoader = rememberWebRestingMapLoader(),
    /** The pages opened by the address; another number closes the sheets. */
    addressOpens: Int = 0,
    networkReturns: StateFlow<Int> = MutableStateFlow(0),
)

/** What the DOM controls of the map tell about the sheets and the card of a launch site. */
class WebMapSheetCallbacks(
    val onRecentClick: () -> Unit,
    /** [center] is the middle of the map, null before it has loaded. */
    val onLaunchSitesClick: (center: PlaceLocation?) -> Unit,
    val onDeviceLocationChanged: (PlaceLocation?) -> Unit,
    /** Shows the translations, or the originals, of texts in these languages from now on. */
    val onLaunchTextsTranslated: (Set<LaunchTextLanguages>, Boolean) -> Unit,
    val search: WebMapSearchCallbacks = WebMapSearchCallbacks(),
)

/** What the search of the map does on what the user does in it. */
class WebMapSearchCallbacks(
    val onTextChanged: (String) -> Unit = {},
    val onOpen: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onClear: () -> Unit = {},
    val onPick: (PlaceSheetRow) -> Unit = {},
)

/** What the Near me button and the "My location" card of the DOM tell. */
class WebNearMeCallbacks(
    /** What the browser allows after a tap on Near me, with the position it knows already. */
    val onAccess: (LocationAccess, PlaceLocation?) -> Unit,
    /** A button of the card; [NearMeAction.RETRY] the map handles itself as another tap on Near me. */
    val onAction: (NearMeAction) -> Unit,
    val onClosed: () -> Unit,
)

@Preview
@Composable
private fun WebMapModelsPreview() {
    WebMapDestination(
        routeState = WebPreviewData.mapRoute,
        preferences = WebPreviewData.preferences,
        favoritePlaces = WebPreviewData.favoritePlaces,
        savedCamera = null,
        launchSiteRepository = WebPreviewData.launchSiteRepository,
        onMapLayerSelected = {},
        onLocationConfirmed = {},
        onCameraChanged = {},
        onAddFavorite = {},
        onFavoritesClick = {},
        onSettingsClick = {},
        places = WebPreviewData.mapPlaces,
    )
}
