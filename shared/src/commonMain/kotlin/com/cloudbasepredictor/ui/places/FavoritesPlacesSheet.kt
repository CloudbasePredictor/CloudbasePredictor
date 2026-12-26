@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.places

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
import com.cloudbasepredictor.data.places.PlacesOverviewController
import com.cloudbasepredictor.data.places.PlacesOverviewSource
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.PlacesOverviewPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenPlatform
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastDayChipUiModel
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreenPlatform
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreenStrings
import com.cloudbasepredictor.ui.screens.forecast.PlaceListCallbacks
import com.cloudbasepredictor.ui.screens.forecast.PlaceListDialogsHost
import com.cloudbasepredictor.ui.screens.forecast.rememberPlaceListDialogs
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Test tags of the Favorites sheet. */
object FavoritesPlacesTestTags {
    const val SHEET = "map_favorites_dialog"
    const val ADD_MANUALLY = "favorites_add_manual_button"
}

/**
 * The favorites of the map and the rail: the list of places of the forecast screen, the one list of
 * favorites in the app. The map shows no place of its own, so every favorite is listed by name; only a tap
 * loads a forecast, the open list reads the saved ones.
 */
@Stable
class FavoritesPlacesState(source: PlacesOverviewSource, nowMillis: () -> Long) {
    val controller = PlacesOverviewController(source, nowMillis)

    fun load(scope: CoroutineScope, place: SavedPlace, model: ForecastModel) {
        scope.launch { controller.load(place, model) }
    }
}

@Composable
fun rememberFavoritesPlacesState(source: PlacesOverviewSource, nowMillis: () -> Long): FavoritesPlacesState =
    remember(source) { FavoritesPlacesState(source, nowMillis) }

/**
 * While the sheet is composed and the app is seen it reads the saved forecasts of [favorites] again when they
 * or the model change, and every few minutes.
 */
@Composable
fun FavoritesPlacesEffects(
    state: FavoritesPlacesState,
    favorites: List<SavedPlace>,
    model: ForecastModel,
    isVisible: Boolean,
) {
    LaunchedEffect(state, favorites, model, isVisible) {
        if (!isVisible) return@LaunchedEffect
        while (true) {
            state.controller.show(current = null, favorites = favorites, model = model)
            delay(FAVORITES_READ_MILLIS)
        }
    }
}

/**
 * The content of the Favorites sheet: the list of places of the favorites with the actions of each, sharing
 * all of them in its header, and adding one by its coordinates below it. The platform draws the container
 * around it; [strings] and [platform] are those of the forecast screen, whose dialogs the actions open.
 */
@Composable
fun FavoritesPlacesSheetBody(
    state: FavoritesPlacesState,
    favorites: List<SavedPlace>,
    model: ForecastModel,
    days: List<ForecastDayChipUiModel>,
    units: DisplayUnits,
    nowMillis: Long,
    strings: ForecastScreenStrings,
    platform: ForecastScreenPlatform,
    callbacks: PlaceListCallbacks,
    onDaySelected: (SavedPlace, String) -> Unit,
    onLoad: (SavedPlace) -> Unit,
    onShareAll: () -> Unit,
    /** Null where places are not added by their coordinates. */
    addManually: AddManually?,
    modifier: Modifier = Modifier,
    /** Where the device is, once that is known: the distances are measured from it. */
    deviceLocation: PlaceLocation? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val overview by state.controller.state.collectAsState()
    val sortByDistance = rememberSortByDistance(deviceLocation)
    val dialogs = rememberPlaceListDialogs()
    Column(modifier = modifier.fillMaxWidth().testTag(FavoritesPlacesTestTags.SHEET)) {
        Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            PlacesOverviewList(
                strings = strings.places,
                formatAge = strings::age,
                errorText = strings::loadError,
                rows = buildPlacesOverviewRows(
                    current = null,
                    favorites = favorites,
                    state = overview,
                    device = deviceLocation,
                    byDistanceFromDevice = sortByDistance?.isSelected == true,
                ),
                days = days,
                selectedDate = null,
                modelName = (overview.model ?: model).displayName,
                units = units,
                nowMillis = nowMillis,
                onDaySelected = onDaySelected,
                onPlaceSelected = callbacks.onOpen,
                onLoad = onLoad,
                onPlaceActions = dialogs::showActions,
                onShareAll = onShareAll.takeIf { favorites.isNotEmpty() },
                sortByDistance = sortByDistance?.takeIf { favorites.size > 1 },
            )
        }
        if (addManually != null) {
            OutlinedButton(
                onClick = addManually.onClick,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(vertical = 8.dp)
                    .testTag(FavoritesPlacesTestTags.ADD_MANUALLY),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(addManually.label)
            }
        }
        footer?.invoke(this)
    }
    PlaceListDialogsHost(
        dialogs = dialogs,
        places = favorites,
        strings = strings,
        platform = platform,
        callbacks = callbacks,
        shareFavoritesDialog = null,
    )
}

/** The button that adds a favorite by its coordinates. */
class AddManually(val label: String, val onClick: () -> Unit)

/** How often the open sheet reads the saved forecasts again; reading downloads nothing. */
private const val FAVORITES_READ_MILLIS = 5 * 60_000L

@Preview(name = "Favorites sheet", showBackground = true, widthDp = 390, heightDp = 640)
@Composable
private fun FavoritesPlacesSheetBodyPreview() {
    CloudbasePredictorTheme {
        Surface {
            FavoritesPlacesSheetBody(
                state = rememberFavoritesPlacesState(NoPlacesOverviewSource) { PlacesOverviewPreviewData.nowMillis },
                favorites = PlacesOverviewPreviewData.favoritePlaces,
                model = ForecastModel.BEST_MATCH,
                days = PlacesOverviewPreviewData.dayChips,
                units = UnitPreset.METRIC_KMH.resolveDisplayUnits(),
                nowMillis = PlacesOverviewPreviewData.nowMillis,
                strings = PreviewForecastScreenStrings,
                platform = PreviewForecastScreenPlatform,
                callbacks = PlaceListCallbacks(onOpen = {}, onRename = { _, _ -> }, onShareLink = {}, onDelete = {}),
                onDaySelected = { _, _ -> },
                onLoad = {},
                onShareAll = {},
                addManually = AddManually(PlacesOverviewPreviewData.addManually) {},
            )
        }
    }
}
