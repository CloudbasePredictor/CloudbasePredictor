@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.map

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.places.FavoritesPlacesSheetBody
import com.cloudbasepredictor.ui.places.FavoritesPlacesState
import com.cloudbasepredictor.ui.places.AddManually
import com.cloudbasepredictor.ui.screens.forecast.AndroidForecastScreenPlatform
import com.cloudbasepredictor.ui.screens.forecast.PlaceListCallbacks
import com.cloudbasepredictor.ui.screens.forecast.toShareIntent
import com.cloudbasepredictor.model.ForecastLink
import com.cloudbasepredictor.model.PlaceLocation
import androidx.compose.ui.platform.LocalContext
import com.cloudbasepredictor.ui.preview.PlacesOverviewPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastDayChipUiModel
import com.cloudbasepredictor.ui.screens.forecast.forecastScreenStrings
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The Android container of the shared Favorites sheet, the list of places of the forecast screen: a modal
 * bottom sheet over every page, opened by the Favorites chip of the map and by the rail. A tap on a place or
 * one of its days opens its forecast.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FavoritesSheet(
    state: FavoritesPlacesState,
    favorites: List<SavedPlace>,
    model: ForecastModel,
    days: List<ForecastDayChipUiModel>,
    units: DisplayUnits,
    nowMillis: Long,
    onPlaceClick: (SavedPlace) -> Unit,
    onLoad: (SavedPlace) -> Unit,
    onAddManualClick: () -> Unit,
    onShareClick: () -> Unit,
    onDismiss: () -> Unit,
    edits: FavoriteEdits = FavoriteEdits(),
    onPlaceDayClick: (SavedPlace, String) -> Unit = { place, _ -> onPlaceClick(place) },
    deviceLocation: PlaceLocation? = null,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        FavoritesSheetContent(
            state = state,
            favorites = favorites,
            model = model,
            days = days,
            units = units,
            nowMillis = nowMillis,
            onPlaceClick = { place ->
                onPlaceClick(place)
                onDismiss()
            },
            onPlaceDayClick = { place, date ->
                onPlaceDayClick(place, date)
                onDismiss()
            },
            onLoad = onLoad,
            onAddManualClick = onAddManualClick,
            onShareClick = onShareClick,
            edits = edits,
            deviceLocation = deviceLocation,
            modifier = Modifier.navigationBarsPadding(),
        )
    }
}

/** Renaming and deleting a favorite of the sheet; its link is shared by the system. */
internal class FavoriteEdits(
    val onRename: (SavedPlace, String) -> Unit = { _, _ -> },
    val onDelete: (SavedPlace) -> Unit = {},
)

@Composable
private fun FavoritesSheetContent(
    state: FavoritesPlacesState,
    favorites: List<SavedPlace>,
    model: ForecastModel,
    days: List<ForecastDayChipUiModel>,
    units: DisplayUnits,
    nowMillis: Long,
    onPlaceClick: (SavedPlace) -> Unit,
    onLoad: (SavedPlace) -> Unit,
    onAddManualClick: () -> Unit,
    onShareClick: () -> Unit,
    modifier: Modifier = Modifier,
    onPlaceDayClick: (SavedPlace, String) -> Unit = { place, _ -> onPlaceClick(place) },
    edits: FavoriteEdits = FavoriteEdits(),
    deviceLocation: PlaceLocation? = null,
) {
    val context = LocalContext.current
    FavoritesPlacesSheetBody(
        state = state,
        favorites = favorites,
        model = model,
        days = days,
        units = units,
        nowMillis = nowMillis,
        strings = forecastScreenStrings(),
        platform = AndroidForecastScreenPlatform,
        callbacks = PlaceListCallbacks(
            onOpen = onPlaceClick,
            onRename = edits.onRename,
            onShareLink = { place ->
                val link = ForecastLink(location = PlaceLocation.fromSavedPlace(place), model = model)
                context.startActivity(link.toShareIntent())
            },
            onDelete = edits.onDelete,
        ),
        onDaySelected = onPlaceDayClick,
        onLoad = onLoad,
        onShareAll = onShareClick,
        addManually = AddManually(stringResource(R.string.action_add_manually), onAddManualClick),
        modifier = modifier,
        deviceLocation = deviceLocation,
    )
}

@Preview(showBackground = true, heightDp = 640)
@Composable
private fun FavoritesSheetContentPreview() {
    CloudbasePredictorTheme {
        Surface {
            FavoritesSheetContent(
                state = remember {
                    FavoritesPlacesState(NoPlacesOverviewSource) { PlacesOverviewPreviewData.nowMillis }
                },
                favorites = PlacesOverviewPreviewData.favoritePlaces,
                model = ForecastModel.BEST_MATCH,
                days = PlacesOverviewPreviewData.dayChips,
                units = UnitPreset.METRIC_KMH.resolveDisplayUnits(),
                nowMillis = PlacesOverviewPreviewData.nowMillis,
                onPlaceClick = {},
                onLoad = {},
                onAddManualClick = {},
                onShareClick = {},
            )
        }
    }
}
