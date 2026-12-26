@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.places.ForecastPlacesOverview
import com.cloudbasepredictor.ui.places.PlacesOverviewList
import com.cloudbasepredictor.ui.places.buildPlacesOverviewRows
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PlacesOverviewPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenPlatform
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.preview.previewForecastScreenActions
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The list of places, open while it is composed, and the dialogs of its places above it. A tap on a place or
 * one of its days closes it; renaming, deleting and sharing keep it open.
 */
@Composable
internal fun ForecastPlacesSheet(
    uiState: ForecastUiState,
    dayChips: List<ForecastDayChipUiModel>,
    strings: ForecastScreenStrings,
    actions: ForecastScreenActions,
    platform: ForecastScreenPlatform,
    placesOverview: ForecastPlacesOverview,
    shareFavoritesDialog: (@Composable (onDismiss: () -> Unit) -> Unit)?,
    onDismiss: () -> Unit,
) {
    platform.Sheet(onDismiss = onDismiss) {
        ForecastPlaces(uiState, dayChips, strings, actions, platform, placesOverview, shareFavoritesDialog, onDismiss)
    }
}

@Composable
private fun ForecastPlaces(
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
    // The dialog open above the list, and the place it is for.
    var dialogKind by rememberSaveable { mutableStateOf<PlaceListDialogKind?>(null) }
    var dialogPlaceId by rememberSaveable { mutableStateOf<String?>(null) }
    val showDialog = { kind: PlaceListDialogKind, place: SavedPlace? ->
        dialogKind = kind
        dialogPlaceId = place?.id
    }
    val openPlace = { place: SavedPlace ->
        if (place.id != current?.id) actions.onFavoriteSelected(place)
        onDismiss()
    }
    PlacesOverviewList(
        strings = strings.places,
        formatAge = strings::age,
        errorText = strings::loadError,
        rows = buildPlacesOverviewRows(current, uiState.favoritePlaces, placesOverview.state),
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
        onPlaceActions = { place -> showDialog(PlaceListDialogKind.ACTIONS, place) },
        onShareAll = shareFavoritesDialog?.let { { showDialog(PlaceListDialogKind.SHARE_ALL, null) } },
    )
    val closeDialog = { dialogKind = null }
    val place = (listOfNotNull(current) + uiState.favoritePlaces).firstOrNull { it.id == dialogPlaceId }
    when (val kind = dialogKind) {
        null -> Unit
        PlaceListDialogKind.SHARE_ALL -> shareFavoritesDialog?.invoke(closeDialog)
        else -> if (place != null) PlaceListDialogs(
            kind = kind,
            place = place,
            // The place on screen goes the ways of the star, so that its header and link follow it.
            isCurrent = place.id == current?.id,
            strings = strings,
            actions = actions,
            platform = platform,
            onOpen = { openPlace(place) },
            onShow = { next -> showDialog(next, place) },
            onClose = closeDialog,
        )
    }
}

/** The actions of a place of the list, and the rename and delete dialogs they open. */
@Composable
private fun PlaceListDialogs(
    kind: PlaceListDialogKind,
    place: SavedPlace,
    isCurrent: Boolean,
    strings: ForecastScreenStrings,
    actions: ForecastScreenActions,
    platform: ForecastScreenPlatform,
    onOpen: () -> Unit,
    onShow: (PlaceListDialogKind) -> Unit,
    onClose: () -> Unit,
) {
    when (kind) {
        PlaceListDialogKind.ACTIONS -> PlaceActionsDialog(
            strings = strings,
            platform = platform,
            place = place,
            onOpen = onOpen,
            onRename = { onShow(PlaceListDialogKind.RENAME) },
            onShareLink = { if (isCurrent) actions.onShareLink() else actions.onSharePlaceLink(place) },
            onDelete = { onShow(PlaceListDialogKind.DELETE) },
            onDismiss = onClose,
        )
        PlaceListDialogKind.RENAME -> RenamePlaceDialog(
            strings = strings,
            platform = platform,
            place = place,
            onRename = { name ->
                if (isCurrent) actions.onSaveFavorite(name) else actions.onRenameFavorite(place, name)
            },
            onDismiss = onClose,
        )
        PlaceListDialogKind.DELETE -> DeleteFavoriteDialog(
            strings = strings,
            platform = platform,
            placeName = place.name,
            onDelete = {
                if (isCurrent) actions.onDeleteFavorite() else actions.onDeleteFavoritePlace(place)
                onClose()
            },
            onDismiss = onClose,
        )
        PlaceListDialogKind.SHARE_ALL -> Unit
    }
}

private enum class PlaceListDialogKind { ACTIONS, RENAME, DELETE, SHARE_ALL }

@Preview(name = "Places sheet", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun ForecastPlacesSheetPreview() {
    val data = PlacesOverviewPreviewData
    CloudbasePredictorTheme {
        ForecastPlacesSheet(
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
