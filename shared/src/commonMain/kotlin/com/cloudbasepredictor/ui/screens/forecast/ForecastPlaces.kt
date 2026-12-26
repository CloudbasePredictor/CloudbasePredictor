@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.places.ForecastPlacesOverview
import com.cloudbasepredictor.ui.places.PlacesOverviewList
import com.cloudbasepredictor.ui.places.buildPlacesOverviewRows
import com.cloudbasepredictor.ui.places.rememberSortByDistance
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PlacesOverviewPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenPlatform
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.preview.previewForecastScreenActions
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The list of places, open while it is composed, and the dialogs of its places above it. A tap on a place or
 * one of its days closes it; renaming, deleting and sharing keep it open. The caller puts it in the sheet of
 * the platform directly: on the web, a composable of its own around the sheet left the list out of the
 * accessibility tree once a forecast of the list had loaded.
 */
@Composable
internal fun ForecastPlaces(
    uiState: ForecastUiState,
    dayChips: List<ForecastDayChipUiModel>,
    strings: ForecastScreenStrings,
    actions: ForecastScreenActions,
    platform: ForecastScreenPlatform,
    placesOverview: ForecastPlacesOverview,
    shareFavoritesDialog: (@Composable (onDismiss: () -> Unit) -> Unit)?,
    onDismiss: () -> Unit,
) {
    val onPlacesShown by rememberUpdatedState(actions.onPlacesShown)
    DisposableEffect(Unit) {
        onPlacesShown(true)
        onDispose { onPlacesShown(false) }
    }
    val current = uiState.selectedPlace
    val model = placesOverview.state.model ?: uiState.selectedModel
    val dialogs = rememberPlaceListDialogs()
    val sortByDistance = rememberSortByDistance(placesOverview.deviceLocation)
    val openPlace = { place: SavedPlace ->
        if (place.id != current?.id) actions.onFavoriteSelected(place)
        onDismiss()
    }
    PlacesOverviewList(
        strings = strings.places,
        formatAge = strings::age,
        errorText = strings::loadError,
        rows = buildPlacesOverviewRows(
            current = current,
            favorites = uiState.favoritePlaces,
            state = placesOverview.state,
            device = placesOverview.deviceLocation,
            byDistanceFromDevice = sortByDistance?.isSelected == true,
        ),
        days = dayChips,
        selectedDate = dayChips.getOrNull(uiState.selectedDayIndex)?.date,
        modelName = model.displayName,
        units = uiState.displayUnits,
        nowMillis = placesOverview.nowMillis,
        onDaySelected = { place, date ->
            if (place.id == current?.id) actions.onDateSelected(date) else actions.onPlaceDaySelected(place, date)
            onDismiss()
        },
        onPlaceSelected = openPlace,
        onLoad = actions.onLoadPlaceForecast,
        onPlaceActions = dialogs::showActions,
        onShareAll = shareFavoritesDialog?.let { dialogs::showShareAll },
        sortByDistance = sortByDistance?.takeIf { uiState.favoritePlaces.size > 1 },
    )
    // The place on screen goes the ways of the star, so that its header and link follow it.
    val isCurrent = { place: SavedPlace -> place.id == current?.id }
    PlaceListDialogsHost(
        dialogs = dialogs,
        places = listOfNotNull(current) + uiState.favoritePlaces,
        strings = strings,
        platform = platform,
        callbacks = PlaceListCallbacks(
            onOpen = openPlace,
            onRename = { place, name ->
                if (isCurrent(place)) actions.onSaveFavorite(name) else actions.onRenameFavorite(place, name)
            },
            onShareLink = { place -> if (isCurrent(place)) actions.onShareLink() else actions.onSharePlaceLink(place) },
            onDelete = { place ->
                if (isCurrent(place)) actions.onDeleteFavorite() else actions.onDeleteFavoritePlace(place)
            },
        ),
        shareFavoritesDialog = shareFavoritesDialog,
    )
}

@Preview(name = "Places list", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun ForecastPlacesPreview() {
    val data = PlacesOverviewPreviewData
    CloudbasePredictorTheme {
        ForecastPlaces(
            uiState = ForecastPreviewData.readyState.copy(
                selectedPlace = data.brauneck,
                favoritePlaces = data.favoritePlaces,
                dayChips = data.dayChips,
            ),
            dayChips = data.dayChips,
            strings = PreviewForecastScreenStrings,
            actions = previewForecastScreenActions,
            platform = PreviewForecastScreenPlatform,
            placesOverview = ForecastPlacesOverview(data.state, data.nowMillis),
            shareFavoritesDialog = { Text(data.strings.shareAll) },
            onDismiss = {},
        )
    }
}
