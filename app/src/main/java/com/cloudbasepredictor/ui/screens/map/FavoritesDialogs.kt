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
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.FavoritesImportPlan
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.model.SharedFavoritesSelection
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.places.DistanceReference
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import dev.zacsweers.metrox.viewmodel.metroViewModel

/** Over every page and in every window, so that turning the device keeps an open dialog with its input. */
@Composable
internal fun FavoritesDialogsRoute(
    state: FavoritesDialogsState,
    onOpenForecast: (PlaceLocation) -> Unit,
    /** Beside the rail a place that is added shows its forecast; the map alone only marks it. */
    opensAddedFavorite: Boolean,
    navigation: SharedPlaceNavigation,
    viewModel: MapViewModel = metroViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sharedFavoritesImport by viewModel.sharedFavoritesImport.collectAsStateWithLifecycle()
    val sharedFavoritesSelection by viewModel.sharedFavoritesSelection.collectAsStateWithLifecycle()
    val receivedSharedLinks by viewModel.receivedSharedFavoritesLinks.collectAsStateWithLifecycle()
    val deviceLocation by viewModel.deviceLocation.collectAsStateWithLifecycle()
    val displayUnits by viewModel.displayUnits.collectAsStateWithLifecycle()
    ReportFavoriteFailures(viewModel)
    FavoritesDialogs(
        state = state,
        favorites = uiState.favoritePlaces,
        reference = deviceLocation?.let { DistanceReference(it, isDevice = true) }
            ?: remember(state.isListOpen) { viewModel.mapCenter() }?.let { DistanceReference(it, isDevice = false) },
        altitudeUnit = displayUnits.altitude,
        opensAtStart = uiState.startWithFavorites,
        sharedFavoritesImport = sharedFavoritesImport,
        sharedFavoritesSelection = sharedFavoritesSelection,
        receivedSharedLinks = receivedSharedLinks,
        sharedPlaceNavigation = navigation,
        onSharedFavoritesSelectionChange = viewModel::selectSharedFavorites,
        onAddSharedFavorites = viewModel::addSharedFavorites,
        onDismissSharedFavorites = viewModel::dismissSharedFavorites,
        onPlaceClick = { place ->
            viewModel.recordFavoriteOpened(place)
            onOpenForecast(PlaceLocation.fromSavedPlace(place))
        },
        onManualFavoriteSave = { place ->
            viewModel.addManualFavorite(place)
            if (opensAddedFavorite) onOpenForecast(PlaceLocation.fromSavedPlace(place))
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
    reference: DistanceReference? = null,
    altitudeUnit: AltitudeUnit = AltitudeUnit.METERS,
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
            favorites = favorites,
            reference = reference,
            altitudeUnit = altitudeUnit,
            onPlaceClick = onPlaceClick,
            onAddManualClick = {
                state.isListOpen = false
                state.isManualOpen = true
            },
            onDismiss = { state.isListOpen = false },
            modifier = Modifier.testTag(MapTestTags.FAVORITES_DIALOG),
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

@Preview(showBackground = true)
@Composable
private fun FavoritesDialogsPreview() {
    CloudbasePredictorTheme {
        FavoritesDialogs(
            state = FavoritesDialogsState(isListOpen = true),
            favorites = PreviewData.favoritePlaces,
            reference = DistanceReference(PreviewData.mapCenter, isDevice = false),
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
