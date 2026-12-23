@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.favorites

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.util.toFixedDecimalString
import com.cloudbasepredictor.web.WebOverlay
import com.cloudbasepredictor.web.WebOverlayStyle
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
) {
    val strings = LocalWebStrings.current
    BoxWithConstraints(modifier = modifier) {
        // On a phone in landscape the usual spacing would leave no room for the first favorite.
        val style = if (maxHeight < ShortScreenHeight) ShortScreenStyle else RegularStyle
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
                        savedPlaces.forEachIndexed { index, place ->
                            if (index > 0) HorizontalDivider()
                            FavoriteDialogRow(
                                place = place,
                                onPlaceSelected = onPlaceSelected,
                                onPlaceDeleted = onPlaceDeleted,
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ActionSpacing, Alignment.End),
            ) {
                TextButton(onClick = onDismiss) {
                    Text(strings.actionClose)
                }
            }
        }
    }
}

@Composable
private fun FavoriteDialogRow(
    place: SavedPlace,
    onPlaceSelected: (SavedPlace) -> Unit,
    onPlaceDeleted: (SavedPlace) -> Unit,
) {
    val strings = LocalWebStrings.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = RowSpacing),
        verticalArrangement = Arrangement.spacedBy(RowTextSpacing),
    ) {
        Text(
            text = place.name,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = favoriteCoordinatesLabel(place),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ActionSpacing, Alignment.End),
        ) {
            TextButton(
                onClick = { onPlaceDeleted(place) },
                modifier = Modifier.semantics {
                    contentDescription = strings.removeFavoriteContentDescription.replace("%s", place.name)
                },
            ) {
                Text(strings.actionRemove)
            }
            TextButton(
                onClick = { onPlaceSelected(place) },
                modifier = Modifier.semantics {
                    contentDescription = strings.openForecastContentDescription.replace("%s", place.name)
                },
            ) {
                Text(strings.openForecast)
            }
        }
    }
}

internal fun favoriteCoordinatesLabel(place: SavedPlace): String {
    return "${place.latitude.toFixedDecimalString(COORDINATE_DECIMAL_PLACES)}, " +
        place.longitude.toFixedDecimalString(COORDINATE_DECIMAL_PLACES)
}

private const val COORDINATE_DECIMAL_PLACES = 4
private val ShortScreenHeight = 360.dp
private val RegularStyle = WebOverlayStyle(margin = 24.dp, padding = 24.dp, spacing = 16.dp)
private val ShortScreenStyle = WebOverlayStyle(margin = 12.dp, padding = 16.dp, spacing = 8.dp)
private val ListMaxHeight = 360.dp
private val RowSpacing = 12.dp
private val RowTextSpacing = 2.dp
private val ActionSpacing = 8.dp

@Preview(name = "Web favorites dialog", showBackground = true, widthDp = 600, heightDp = 600)
@Composable
private fun WebFavoritesDialogPreview() {
    MaterialTheme {
        WebFavoritesDialog(
            savedPlaces = WebDestinationPreviewData.favoritePlaces,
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
