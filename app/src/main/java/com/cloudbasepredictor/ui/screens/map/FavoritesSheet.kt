@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.map

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.places.PlacesSheetChoice
import com.cloudbasepredictor.ui.places.PlacesSheetContent
import com.cloudbasepredictor.ui.places.favoriteSheetRows
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The favorites as a sheet over every page, opened by the Favorites chip of the map and by the rail.
 * A favorite opens its forecast with one tap.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FavoritesSheet(
    favorites: List<SavedPlace>,
    reference: DistanceReference?,
    altitudeUnit: AltitudeUnit,
    onPlaceClick: (SavedPlace) -> Unit,
    onAddManualClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onShareClick: () -> Unit = {},
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        FavoritesSheetContent(
            favorites = favorites,
            reference = reference,
            altitudeUnit = altitudeUnit,
            onPlaceClick = { place ->
                onPlaceClick(place)
                onDismiss()
            },
            onAddManualClick = onAddManualClick,
            onShareClick = onShareClick,
            modifier = modifier.navigationBarsPadding(),
        )
    }
}

@Composable
internal fun FavoritesSheetContent(
    favorites: List<SavedPlace>,
    reference: DistanceReference?,
    altitudeUnit: AltitudeUnit,
    onPlaceClick: (SavedPlace) -> Unit,
    onAddManualClick: () -> Unit,
    onShareClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = rememberPlacesSheetStrings()
    // The owner's choice: nearest first is an option of the list once the device location is known.
    var nearestFirst by rememberSaveable { mutableStateOf(false) }
    val canSortByDistance = reference?.isDevice == true
    PlacesSheetContent(
        title = stringResource(R.string.dialog_title_favorites),
        subtitle = when {
            favorites.isEmpty() || reference == null -> null
            reference.isDevice -> strings.distancesFromYou
            else -> strings.distancesFromMapCenter
        },
        rows = favoriteSheetRows(
            favorites = favorites,
            reference = reference?.location,
            sortByDistance = canSortByDistance && nearestFirst,
            altitudeUnit = altitudeUnit,
        ),
        emptyText = stringResource(R.string.favorites_empty_message),
        strings = strings,
        choices = if (canSortByDistance && favorites.size > 1) {
            listOf(
                PlacesSheetChoice(strings.savedOrder, isSelected = !nearestFirst, onClick = { nearestFirst = false }),
                PlacesSheetChoice(strings.nearestFirst, isSelected = nearestFirst, onClick = { nearestFirst = true }),
            )
        } else {
            emptyList()
        },
        onRowClick = { row -> row.favorite?.let(onPlaceClick) },
        modifier = modifier.testTag(MapTestTags.FAVORITES_DIALOG),
        headerActions = {
            if (favorites.isNotEmpty()) {
                IconButton(
                    onClick = onShareClick,
                    modifier = Modifier.testTag(MapTestTags.SHARE_FAVORITES_BUTTON),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = stringResource(R.string.favorites_share_title),
                    )
                }
            }
        },
        footer = {
            OutlinedButton(
                onClick = onAddManualClick,
                modifier = Modifier
                    .testTag(MapTestTags.ADD_MANUAL_FAVORITE_BUTTON)
                    .padding(vertical = 4.dp),
            ) {
                Icon(imageVector = Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.action_add_manually))
            }
        },
    )
}

@Preview(showBackground = true, heightDp = 480)
@Composable
private fun FavoritesSheetContentPreview() {
    CloudbasePredictorTheme {
        Surface {
            FavoritesSheetContent(
                favorites = PreviewData.favoritePlaces,
                reference = DistanceReference(PreviewData.mapCenter, isDevice = true),
                altitudeUnit = AltitudeUnit.METERS,
                onPlaceClick = {},
                onAddManualClick = {},
                onShareClick = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun FavoritesSheetContentEmptyPreview() {
    CloudbasePredictorTheme {
        Surface {
            FavoritesSheetContent(
                favorites = emptyList(),
                reference = null,
                altitudeUnit = AltitudeUnit.METERS,
                onPlaceClick = {},
                onAddManualClick = {},
                onShareClick = {},
            )
        }
    }
}
