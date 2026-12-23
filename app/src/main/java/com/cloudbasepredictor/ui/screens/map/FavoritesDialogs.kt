@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.map

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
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
    viewModel: MapViewModel = metroViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    ReportFavoriteFailures(viewModel)
    FavoritesDialogs(
        state = state,
        favorites = uiState.favoritePlaces,
        opensAtStart = uiState.startWithFavorites,
        onPlaceClick = { place -> onOpenForecast(PlaceLocation.fromSavedPlace(place)) },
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

/** The list of the favorites and the form that adds one by its coordinates. */
@Composable
internal fun FavoritesDialogs(
    state: FavoritesDialogsState,
    favorites: List<SavedPlace>,
    opensAtStart: Boolean,
    onPlaceClick: (SavedPlace) -> Unit,
    onManualFavoriteSave: (SavedPlace) -> Unit,
) {
    LaunchedEffect(opensAtStart, favorites.size, state.isStartOver) {
        if (opensAtStart && !state.isStartOver && favorites.size >= MIN_FAVORITES_FOR_STARTUP_DIALOG) {
            state.open()
        }
    }

    if (state.isListOpen) {
        FavoritesListDialog(
            favorites = favorites,
            onPlaceClick = onPlaceClick,
            onAddManualClick = {
                state.isListOpen = false
                state.isManualOpen = true
            },
            onDismiss = { state.isListOpen = false },
            modifier = Modifier.testTag(MapTestTags.FAVORITES_DIALOG),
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

private const val MIN_FAVORITES_FOR_STARTUP_DIALOG = 2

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
