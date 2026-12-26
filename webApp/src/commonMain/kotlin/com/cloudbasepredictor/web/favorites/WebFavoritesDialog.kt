@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.web.favorites

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.places.FavoritesPlacesSheetBody
import com.cloudbasepredictor.ui.places.FavoritesPlacesState
import com.cloudbasepredictor.ui.screens.forecast.PlaceListCallbacks
import com.cloudbasepredictor.web.forecast.WebForecastScreenPlatform
import com.cloudbasepredictor.ui.preview.PlacesOverviewPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastDayChipUiModel
import com.cloudbasepredictor.web.LocalWebOverlayState
import com.cloudbasepredictor.web.WebOverlay
import com.cloudbasepredictor.web.WebOverlayHost
import com.cloudbasepredictor.web.WebOverlayStyle
import com.cloudbasepredictor.web.forecast.WebForecastScreenStrings
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import kotlinx.coroutines.launch

/**
 * The browser container of the shared Favorites sheet, the list of places of the forecast screen: an overlay
 * at the bottom of the window, opened from the star of the top bar or the rail and the Favorites chip of the
 * map. A tap on a place opens its forecast, a tap on a day the forecast of that day.
 */
@Composable
fun WebFavoritesDialog(
    state: FavoritesPlacesState,
    savedPlaces: List<SavedPlace>,
    model: ForecastModel,
    days: List<ForecastDayChipUiModel>,
    units: DisplayUnits,
    nowMillis: Long,
    onPlaceSelected: (SavedPlace) -> Unit,
    onDaySelected: (SavedPlace, String) -> Unit,
    onLoad: (SavedPlace) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onShareClick: () -> Unit = {},
    edits: WebFavoriteEdits = WebFavoriteEdits(),
    /** Where the map last saw the device: the distances of the list are measured from it. */
    deviceLocation: PlaceLocation? = null,
) {
    val strings = LocalWebStrings.current
    val forecastStrings = remember(strings) { WebForecastScreenStrings(strings) }
    // A tap that closes the overlay is handled a frame later: removing the overlay within the click
    // detaches the clickable while it still reads its composition locals.
    val scope = rememberCoroutineScope()
    val later: (() -> Unit) -> Unit = { action -> scope.launch { withFrameNanos { }; action() } }
    BoxWithConstraints(modifier = modifier) {
        val maxListHeight = maxHeight * LIST_HEIGHT
        WebOverlay(onDismiss = { later(onDismiss) }, style = SheetStyle) {
            FavoritesPlacesSheetBody(
                state = state,
                favorites = savedPlaces,
                model = model,
                days = days,
                units = units,
                nowMillis = nowMillis,
                deviceLocation = deviceLocation,
                strings = forecastStrings,
                platform = WebForecastScreenPlatform,
                callbacks = PlaceListCallbacks(
                    onOpen = { place -> later { onPlaceSelected(place) } },
                    onRename = edits.onRename,
                    onShareLink = edits.onShareLink,
                    onDelete = edits.onDelete,
                ),
                onDaySelected = { place, date -> later { onDaySelected(place, date) } },
                onLoad = onLoad,
                onShareAll = { later(onShareClick) },
                addManually = null,
                modifier = Modifier.heightIn(max = maxListHeight),
                footer = {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { later(onDismiss) }) { Text(strings.actionClose) }
                    }
                },
            )
        }
    }
}

/** Renaming, deleting and sharing the link of a favorite of the sheet. */
class WebFavoriteEdits(
    val onRename: (SavedPlace, String) -> Unit = { _, _ -> },
    val onDelete: (SavedPlace) -> Unit = {},
    val onShareLink: (SavedPlace) -> Unit = {},
)

private val SheetStyle = WebOverlayStyle(
    alignment = Alignment.BottomCenter,
    maxWidth = 720.dp,
    margin = 8.dp,
    padding = 8.dp,
    spacing = 0.dp,
)

/** The part of the window that the list takes at most. */
private const val LIST_HEIGHT = 0.85f

@Preview(name = "Web favorites sheet", showBackground = true, widthDp = 600, heightDp = 700)
@Composable
private fun WebFavoritesDialogPreview() {
    MaterialTheme {
        WebFavoritesDialog(
            state = remember { FavoritesPlacesState(NoPlacesOverviewSource) { PlacesOverviewPreviewData.nowMillis } },
            savedPlaces = PlacesOverviewPreviewData.favoritePlaces,
            model = ForecastModel.BEST_MATCH,
            days = PlacesOverviewPreviewData.dayChips,
            units = UnitPreset.METRIC_KMH.resolveDisplayUnits(),
            nowMillis = PlacesOverviewPreviewData.nowMillis,
            onPlaceSelected = {},
            onDaySelected = { _, _ -> },
            onLoad = {},
            onDismiss = {},
        )
        WebOverlayHost(LocalWebOverlayState.current)
    }
}
