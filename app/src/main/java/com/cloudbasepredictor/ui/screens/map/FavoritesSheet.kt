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
import com.cloudbasepredictor.ui.places.FavoritesPlacesTexts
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
            onLoad = onLoad,
            onAddManualClick = onAddManualClick,
            onShareClick = onShareClick,
            modifier = Modifier.navigationBarsPadding(),
        )
    }
}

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
) {
    val strings = forecastScreenStrings()
    FavoritesPlacesSheetBody(
        state = state,
        favorites = favorites,
        model = model,
        days = days,
        units = units,
        nowMillis = nowMillis,
        texts = FavoritesPlacesTexts(
            places = strings.places,
            formatAge = strings::age,
            errorText = strings::loadError,
            shareAll = stringResource(R.string.favorites_share_title),
            addManually = stringResource(R.string.action_add_manually),
        ),
        onPlaceSelected = onPlaceClick,
        // The forecast opens on its first day: the map does not choose the day of the forecast screen.
        onDaySelected = { place, _ -> onPlaceClick(place) },
        onLoad = onLoad,
        onShareClick = onShareClick,
        onAddManualClick = onAddManualClick,
        modifier = modifier,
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
