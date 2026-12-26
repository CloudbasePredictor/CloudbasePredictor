@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.places

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
import com.cloudbasepredictor.data.places.PlacesOverviewController
import com.cloudbasepredictor.data.places.PlacesOverviewSource
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.PlacesOverviewPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastDayChipUiModel
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the Favorites sheet says besides the words of the list of places. */
data class FavoritesPlacesTexts(
    val places: PlacesOverviewStrings,
    val formatAge: (ForecastAge) -> String,
    val errorText: (ForecastLoadError) -> String,
    val shareAll: String,
    val addManually: String = "",
)

/** Test tags of the Favorites sheet. */
object FavoritesPlacesTestTags {
    const val SHEET = "map_favorites_dialog"
    const val SHARE = "favorites_share_button"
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
 * The content of the Favorites sheet: the list of places of the favorites, with sharing all of them above
 * it and adding one by its coordinates below it. The platform draws the container around it.
 */
@Composable
fun FavoritesPlacesSheetBody(
    state: FavoritesPlacesState,
    favorites: List<SavedPlace>,
    model: ForecastModel,
    days: List<ForecastDayChipUiModel>,
    units: DisplayUnits,
    nowMillis: Long,
    texts: FavoritesPlacesTexts,
    onPlaceSelected: (SavedPlace) -> Unit,
    onDaySelected: (SavedPlace, String) -> Unit,
    onLoad: (SavedPlace) -> Unit,
    onShareClick: () -> Unit,
    /** Null where places are not added by their coordinates. */
    onAddManualClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val overview by state.controller.state.collectAsState()
    Column(modifier = modifier.fillMaxWidth().testTag(FavoritesPlacesTestTags.SHEET)) {
        if (favorites.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                IconButton(onClick = onShareClick, modifier = Modifier.testTag(FavoritesPlacesTestTags.SHARE)) {
                    Icon(Icons.Outlined.Share, contentDescription = texts.shareAll)
                }
            }
        }
        Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            PlacesOverviewList(
                strings = texts.places,
                formatAge = texts.formatAge,
                errorText = texts.errorText,
                rows = buildPlacesOverviewRows(current = null, favorites = favorites, state = overview),
                days = days,
                selectedDate = null,
                modelName = (overview.model ?: model).displayName,
                units = units,
                nowMillis = nowMillis,
                onDaySelected = onDaySelected,
                onPlaceSelected = onPlaceSelected,
                onLoad = onLoad,
            )
        }
        if (onAddManualClick != null) {
            OutlinedButton(
                onClick = onAddManualClick,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(vertical = 8.dp)
                    .testTag(FavoritesPlacesTestTags.ADD_MANUALLY),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(texts.addManually)
            }
        }
        footer?.invoke(this)
    }
}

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
                texts = FavoritesPlacesTexts(
                    places = PlacesOverviewPreviewData.strings,
                    formatAge = { "${it.value} h" },
                    errorText = { "No connection" },
                    shareAll = "Share favorites",
                    addManually = "Add manually",
                ),
                onPlaceSelected = {},
                onDaySelected = { _, _ -> },
                onLoad = {},
                onShareClick = {},
                onAddManualClick = {},
            )
        }
    }
}
