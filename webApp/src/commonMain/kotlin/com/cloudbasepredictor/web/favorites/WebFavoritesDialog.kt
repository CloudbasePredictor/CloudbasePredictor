@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.favorites

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.places.favoriteSheetRows
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.screens.forecast.DeleteFavoriteDialog
import com.cloudbasepredictor.web.WebOverlay
import com.cloudbasepredictor.web.WebOverlayStyle
import com.cloudbasepredictor.web.forecast.WebForecastScreenPlatform
import com.cloudbasepredictor.web.forecast.WebForecastScreenStrings
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.preview.WebDestinationPreviewData

/**
 * Favorite locations dialog, opened from the app-shell star in the mobile top bar or desktop rail.
 * Replaces the previous Favorites navigation tab so the web navigation matches the Android app's
 * four destinations (Map, Forecast, Settings, About), while keeping the saved-favorites list
 * reachable (open + remove).
 */
@Suppress("LongMethod")
@Composable
fun WebFavoritesDialog(
    savedPlaces: List<SavedPlace>,
    onPlaceSelected: (SavedPlace) -> Unit,
    onPlaceDeleted: (SavedPlace) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onShareClick: (() -> Unit)? = null,
    distances: FavoriteDistances? = null,
) {
    val strings = LocalWebStrings.current
    val sheetStrings = strings.placeSheets.sheet
    // The owner's choice: nearest first is an option of the list once the device location is known.
    var nearestFirst by remember { mutableStateOf(false) }
    val canSortByDistance = distances?.isFromDevice == true && savedPlaces.size > 1
    val rows = favoriteSheetRows(
        favorites = savedPlaces,
        reference = distances?.reference,
        sortByDistance = canSortByDistance && nearestFirst,
        altitudeUnit = distances?.altitudeUnit ?: AltitudeUnit.METERS,
    )
    BoxWithConstraints(modifier = modifier) {
        // On a phone in landscape the usual spacing would leave no room for the first favorite.
        // On a narrow one it would leave none for the name beside the forecast button.
        val isSmall = maxHeight < ShortScreenHeight || maxWidth < NarrowScreenWidth
        val style = if (isSmall) SmallScreenStyle else RegularStyle
        WebOverlay(
            onDismiss = onDismiss,
            style = style,
        ) {
            // The title scrolls with the list: a short landscape screen has no room for both.
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(style.spacing),
            ) {
                Text(
                    text = strings.favoriteLocations,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                )
                if (savedPlaces.isNotEmpty() && distances?.reference != null) {
                    Text(
                        text = if (distances.isFromDevice) {
                            sheetStrings.distancesFromYou
                        } else {
                            sheetStrings.distancesFromMapCenter
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (canSortByDistance) {
                    Row(horizontalArrangement = Arrangement.spacedBy(ActionSpacing)) {
                        FilterChip(
                            selected = !nearestFirst,
                            onClick = { nearestFirst = false },
                            label = { Text(sheetStrings.savedOrder) },
                        )
                        FilterChip(
                            selected = nearestFirst,
                            onClick = { nearestFirst = true },
                            label = { Text(sheetStrings.nearestFirst) },
                        )
                    }
                }
                if (savedPlaces.isEmpty()) {
                    Text(
                        text = strings.favoritesEmpty,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = ListMaxHeight)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        rows.forEachIndexed { index, row ->
                            val place = requireNotNull(row.favorite)
                            if (index > 0) HorizontalDivider()
                            key(place.id) {
                                FavoriteDialogRow(
                                    place = place,
                                    detail = row.detail,
                                    onPlaceSelected = onPlaceSelected,
                                    onPlaceDeleted = onPlaceDeleted,
                                )
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ActionSpacing, Alignment.End),
            ) {
                if (onShareClick != null && savedPlaces.isNotEmpty()) {
                    TextButton(onClick = onShareClick) {
                        Text(strings.favoritesShare.share.shareFavorites)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(strings.actionClose)
                }
            }
        }
    }
}

/** Removal stands at the far end from the thumb; the rest of the row is one target that opens the forecast. */
@Composable
private fun FavoriteDialogRow(
    place: SavedPlace,
    detail: String,
    onPlaceSelected: (SavedPlace) -> Unit,
    onPlaceDeleted: (SavedPlace) -> Unit,
) {
    val strings = LocalWebStrings.current
    val binFocus = remember { FocusRequester() }
    var asksToDelete by remember { mutableStateOf(false) }
    if (asksToDelete) {
        DeleteFavoriteDialog(
            strings = remember(strings) { WebForecastScreenStrings(strings) },
            platform = WebForecastScreenPlatform,
            placeName = place.name,
            onDelete = {
                asksToDelete = false
                onPlaceDeleted(place)
            },
            onDismiss = {
                asksToDelete = false
                // Back to where the question came from; after a removal the list takes the focus.
                // The row can have gone meanwhile.
                runCatching { binFocus.requestFocus() }
            },
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = RowSpacing),
        horizontalArrangement = Arrangement.spacedBy(ActionSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = { asksToDelete = true },
            modifier = Modifier.focusRequester(binFocus),
        ) {
            Icon(
                imageVector = Icons.Outlined.Delete,
                contentDescription = strings.removeFavoriteContentDescription.replace("%s", place.name),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OpenForecastTarget(
            place = place,
            detail = detail,
            onClick = { onPlaceSelected(place) },
            modifier = Modifier.weight(1f),
        )
    }
}

/** The "Forecast" pill only shows where to tap: the whole target is a single button. */
@Composable
private fun OpenForecastTarget(place: SavedPlace, detail: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val strings = LocalWebStrings.current
    Row(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = strings.openForecastContentDescription.replace("%s", place.name) }
            .heightIn(min = MinTargetHeight)
            .padding(vertical = RowTextSpacing),
        horizontalArrangement = Arrangement.spacedBy(ActionSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RowTextSpacing)) {
            Text(
                text = place.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = NAME_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = detail,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Text(
            text = strings.navForecast,
            modifier = Modifier
                .clearAndSetSemantics {}
                .background(MaterialTheme.colorScheme.primary, CircleShape)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            color = MaterialTheme.colorScheme.onPrimary,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

/** Where the distances of the list are measured from; [reference] is null where nothing is known. */
data class FavoriteDistances(
    val reference: PlaceLocation?,
    val isFromDevice: Boolean,
    val altitudeUnit: AltitudeUnit,
)

private const val NAME_MAX_LINES = 2
private val ShortScreenHeight = 360.dp
private val NarrowScreenWidth = 440.dp
private val RegularStyle = WebOverlayStyle(margin = 24.dp, padding = 24.dp, spacing = 16.dp)
private val SmallScreenStyle = WebOverlayStyle(margin = 12.dp, padding = 16.dp, spacing = 8.dp)
private val ListMaxHeight = 360.dp
private val RowSpacing = 4.dp
private val MinTargetHeight = 48.dp
private val RowTextSpacing = 2.dp
private val ActionSpacing = 8.dp

@Preview(name = "Web favorites dialog", showBackground = true, widthDp = 600, heightDp = 600)
@Composable
private fun WebFavoritesDialogPreview() {
    MaterialTheme {
        WebFavoritesDialog(
            savedPlaces = WebDestinationPreviewData.favoritePlaces,
            distances = FavoriteDistances(PlacesSheetPreviewData.mapCenter, isFromDevice = true, AltitudeUnit.METERS),
            onPlaceSelected = {},
            onPlaceDeleted = {},
            onDismiss = {},
        )
    }
}

@Preview(name = "Web favorites dialog empty", showBackground = true, widthDp = 600, heightDp = 600)
@Composable
private fun WebFavoritesDialogEmptyPreview() {
    MaterialTheme {
        WebFavoritesDialog(
            savedPlaces = emptyList(),
            onPlaceSelected = {},
            onPlaceDeleted = {},
            onDismiss = {},
        )
    }
}
