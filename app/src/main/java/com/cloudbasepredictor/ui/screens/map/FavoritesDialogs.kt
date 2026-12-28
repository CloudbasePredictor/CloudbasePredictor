@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.map

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cloudbasepredictor.R
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.ui.places.FavoritesPlacesEffects
import com.cloudbasepredictor.ui.places.FavoritesPlacesState
import com.cloudbasepredictor.ui.preview.PlacesOverviewPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastDayChipUiModel
import com.cloudbasepredictor.ui.screens.forecast.toShareIntent
import com.cloudbasepredictor.model.FavoritesImportPlan
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.model.SharedFavoritesSelection
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import dev.zacsweers.metrox.viewmodel.metroViewModel

/** Over every page and in every window, so that turning the device keeps an open dialog with its input. */
@Composable
internal fun FavoritesDialogsRoute(
    state: FavoritesDialogsState,
    /** Opens the forecast of a place, on a day (yyyy-MM-dd) when there is one. */
    onOpenForecast: (PlaceLocation, String?) -> Unit,
    /** Beside the rail a place that is added shows its forecast; the map alone only marks it. */
    opensAddedFavorite: Boolean,
    navigation: SharedPlaceNavigation,
    viewModel: MapViewModel = metroViewModel(),
    placesViewModel: FavoritesPlacesViewModel = metroViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sharedFavoritesImport by viewModel.sharedFavoritesImport.collectAsStateWithLifecycle()
    val sharedFavoritesSelection by viewModel.sharedFavoritesSelection.collectAsStateWithLifecycle()
    val receivedSharedLinks by viewModel.receivedSharedFavoritesLinks.collectAsStateWithLifecycle()
    val displayUnits by viewModel.displayUnits.collectAsStateWithLifecycle()
    val deviceLocation by viewModel.deviceLocation.collectAsStateWithLifecycle()
    val model by placesViewModel.model.collectAsStateWithLifecycle()
    val timeFormat = rememberLocalTimeFormat()
    val context = LocalContext.current
    val isStarted = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.STARTED)
    ReportFavoriteFailures(viewModel)
    if (state.isListOpen) {
        FavoritesPlacesEffects(placesViewModel.places, uiState.favoritePlaces, model, isVisible = isStarted)
    }
    FavoritesDialogs(
        state = state,
        favorites = uiState.favoritePlaces,
        places = FavoritesPlacesContent(
            state = placesViewModel.places,
            model = model,
            days = remember(state.isListOpen, timeFormat) { placesViewModel.days(timeFormat) },
            units = displayUnits,
            nowMillis = placesViewModel.nowMillis(),
            onLoad = placesViewModel::load,
            edits = FavoriteEdits(
                onRename = viewModel::renameFavorite,
                onDelete = viewModel::deleteFavorite,
                onShareLink = { place -> context.startActivity(placesViewModel.linkTo(place).toShareIntent()) },
            ),
            deviceLocation = deviceLocation,
        ),
        opensAtStart = uiState.startWithFavorites,
        sharedFavoritesImport = sharedFavoritesImport,
        sharedFavoritesSelection = sharedFavoritesSelection,
        receivedSharedLinks = receivedSharedLinks,
        sharedPlaceNavigation = SharedPlaceNavigation(navigation.isMapOnTop, navigation.topEntryId) { place ->
            viewModel.recordLinkedPlaceOpened(place)
            navigation.onOpenOnce(place)
        },
        onSharedFavoritesSelectionChange = viewModel::selectSharedFavorites,
        onAddSharedFavorites = viewModel::addSharedFavorites,
        onDismissSharedFavorites = viewModel::dismissSharedFavorites,
        onPlaceClick = { place ->
            viewModel.recordFavoriteOpened(place)
            onOpenForecast(PlaceLocation.fromSavedPlace(place), null)
        },
        onPlaceDayClick = { place, date ->
            viewModel.recordFavoriteOpened(place)
            onOpenForecast(PlaceLocation.fromSavedPlace(place), date)
        },
        onManualFavoriteSave = { place ->
            viewModel.addManualFavorite(place)
            if (opensAddedFavorite) onOpenForecast(PlaceLocation.fromSavedPlace(place), null)
        },
    )
}

@Composable
private fun ReportFavoriteFailures(viewModel: MapViewModel) {
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            if (event == MapEvent.FavoriteUpdateFailed) {
                Toast.makeText(context, R.string.favorite_update_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

/**
 * The list of the favorites, the form that adds one by its coordinates, the link that shares them and
 * the question whether to add the places of a received link.
 */
@Composable
internal fun FavoritesDialogs(
    state: FavoritesDialogsState,
    favorites: List<SavedPlace>,
    opensAtStart: Boolean,
    onPlaceClick: (SavedPlace) -> Unit,
    onManualFavoriteSave: (SavedPlace) -> Unit,
    /** A day of a place: its forecast on that day (yyyy-MM-dd). */
    onPlaceDayClick: (SavedPlace, String) -> Unit = { place, _ -> onPlaceClick(place) },
    places: FavoritesPlacesContent = previewFavoritesPlacesContent(),
    sharedFavoritesImport: FavoritesImportPlan? = null,
    sharedFavoritesSelection: SharedFavoritesSelection = SharedFavoritesSelection(),
    receivedSharedLinks: Int = 0,
    sharedPlaceNavigation: SharedPlaceNavigation = SharedPlaceNavigation(),
    onSharedFavoritesSelectionChange: (SharedFavoritesSelection) -> Unit = {},
    onAddSharedFavorites: (List<SharedFavorite>) -> Unit = {},
    onDismissSharedFavorites: () -> Unit = {},
) {
    ReturnToSharedFavorites(state, receivedSharedLinks, sharedPlaceNavigation)
    LaunchedEffect(opensAtStart, favorites.size, state.isStartOver, sharedFavoritesImport) {
        when {
            // A link opened the app for its places, not for the list; its question replaces the list.
            sharedFavoritesImport != null -> {
                state.endStart()
                state.isListOpen = false
                state.isShareOpen = false
            }
            opensAtStart && !state.isStartOver && favorites.size >= MIN_FAVORITES_FOR_STARTUP_DIALOG -> state.open()
        }
    }

    if (state.isListOpen) {
        FavoritesSheet(
            state = places.state,
            favorites = favorites,
            model = places.model,
            days = places.days,
            units = places.units,
            nowMillis = places.nowMillis,
            onPlaceClick = onPlaceClick,
            onPlaceDayClick = onPlaceDayClick,
            onLoad = places.onLoad,
            edits = places.edits,
            deviceLocation = places.deviceLocation,
            onAddManualClick = {
                state.isListOpen = false
                state.isManualOpen = true
            },
            onDismiss = { state.isListOpen = false },
            onShareClick = {
                state.isListOpen = false
                state.isShareOpen = true
            },
        )
    }

    if (state.isShareOpen) {
        AndroidShareFavoritesDialog(favorites = favorites, onDismiss = { state.isShareOpen = false })
    }

    if (sharedFavoritesImport != null && state.sharedPlaceOpenedFrom == null) {
        AndroidAddSharedFavoritesDialog(
            plan = sharedFavoritesImport,
            selection = sharedFavoritesSelection,
            onSelectionChange = onSharedFavoritesSelectionChange,
            onAdd = onAddSharedFavorites,
            onOpenPlace = { place ->
                // Null only without a back stack; the map then brings the list back.
                state.sharedPlaceOpenedFrom = sharedPlaceNavigation.onOpenOnce(place) ?: NO_ENTRY
            },
            onDismiss = onDismissSharedFavorites,
        )
    }

    if (state.isManualOpen) {
        ManualFavoriteDialog(
            onSave = onManualFavoriteSave,
            onDismiss = { state.isManualOpen = false },
            modifier = Modifier.testTag(MapTestTags.MANUAL_FAVORITE_DIALOG),
        )
    }
}

/** Where the pages stand for the places of a received link that show their forecast once. */
internal class SharedPlaceNavigation(
    /** Whether the map is the page on top, as when Back has left every forecast. */
    val isMapOnTop: Boolean = true,
    /** The id of the back stack entry on top. */
    val topEntryId: String? = null,
    /** Opens a forecast over the page on top and gives the id of the entry under it. */
    val onOpenOnce: (PlaceLocation) -> String? = { null },
)

/**
 * The list of a link comes back when Back has returned to the page that a place was opened from, or to
 * the map; a link that comes in meanwhile replaces it and is asked at once.
 */
@Composable
private fun ReturnToSharedFavorites(
    state: FavoritesDialogsState,
    receivedSharedLinks: Int,
    navigation: SharedPlaceNavigation,
) {
    LaunchedEffect(receivedSharedLinks) {
        // Fewer than seen: the process was ended and the count started again, but no new link came in.
        if (receivedSharedLinks > state.seenSharedLink) state.sharedPlaceOpenedFrom = null
        state.seenSharedLink = receivedSharedLinks
    }
    LaunchedEffect(navigation.isMapOnTop, navigation.topEntryId) {
        val from = state.sharedPlaceOpenedFrom ?: return@LaunchedEffect
        if (navigation.isMapOnTop || navigation.topEntryId == from) state.sharedPlaceOpenedFrom = null
    }
}

private const val NO_ENTRY = ""
private const val MIN_FAVORITES_FOR_STARTUP_DIALOG = 2

/** What the Favorites sheet shows besides the favorites: the shared list of places and its forecasts. */
internal class FavoritesPlacesContent(
    val state: FavoritesPlacesState,
    val model: ForecastModel,
    val days: List<ForecastDayChipUiModel>,
    val units: DisplayUnits,
    val nowMillis: Long,
    val onLoad: (SavedPlace) -> Unit,
    val edits: FavoriteEdits = FavoriteEdits(),
    /** Where the map last saw the device: the distances of the list are measured from it. */
    val deviceLocation: PlaceLocation? = null,
) {
    fun copyWithEdits(edits: FavoriteEdits) =
        FavoritesPlacesContent(state, model, days, units, nowMillis, onLoad, edits, deviceLocation)

    fun copyWithDevice(deviceLocation: PlaceLocation?) =
        FavoritesPlacesContent(state, model, days, units, nowMillis, onLoad, edits, deviceLocation)
}

/** The list of places without saved forecasts, for previews and tests of the dialogs. */
@Composable
internal fun previewFavoritesPlacesContent(): FavoritesPlacesContent {
    val state = remember { FavoritesPlacesState(NoPlacesOverviewSource) { PlacesOverviewPreviewData.nowMillis } }
    return FavoritesPlacesContent(
        state = state,
        model = ForecastModel.BEST_MATCH,
        days = PlacesOverviewPreviewData.dayChips,
        units = UnitPreset.METRIC_KMH.resolveDisplayUnits(),
        nowMillis = PlacesOverviewPreviewData.nowMillis,
        onLoad = {},
    )
}

@Preview(showBackground = true)
@Composable
private fun FavoritesDialogsPreview() {
    CloudbasePredictorTheme {
        FavoritesDialogs(
            state = FavoritesDialogsState(isListOpen = true),
            favorites = PreviewData.favoritePlaces,
            opensAtStart = false,
            onPlaceClick = {},
            onManualFavoriteSave = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun FavoritesDialogsSharedLinkPreview() {
    CloudbasePredictorTheme {
        FavoritesDialogs(
            state = FavoritesDialogsState(),
            favorites = PreviewData.favoritePlaces,
            opensAtStart = true,
            onPlaceClick = {},
            onManualFavoriteSave = {},
            sharedFavoritesImport = PreviewData.sharedFavoritesImport,
            sharedFavoritesSelection = PreviewData.sharedFavoritesSelection,
        )
    }
}
