@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.util.toFixedDecimalString

/** Opened from the star or the place name: save, rename or delete the place, share it, or go to another favorite. */
@Composable
fun PlaceDialog(
    strings: ForecastScreenStrings,
    platform: ForecastScreenPlatform,
    placeId: String?,
    currentName: String,
    isFavorite: Boolean,
    otherFavorites: List<SavedPlace>,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
    onShareLink: () -> Unit,
    onFavoriteSelected: (SavedPlace) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(placeId) { mutableStateOf(currentName) }
    var asksToDelete by rememberSaveable(placeId) { mutableStateOf(false) }
    val save = {
        if (name.isNotBlank()) {
            onSave(name.trim())
            onDismiss()
        }
    }

    platform.Dialog(
        title = strings.placeDialogTitle(isFavorite),
        onDismiss = onDismiss,
        confirmActions = {
            PlaceDialogActions(
                strings = strings,
                onDelete = { asksToDelete = true }.takeIf { isFavorite },
                onSave = save,
                canSave = name.isNotBlank(),
            )
        },
        dismissAction = {
            TextButton(onClick = onDismiss) { Text(text = strings.cancel) }
        },
    ) {
        PlaceDialogContent(
            strings = strings,
            nameField = {
                platform.NameField(
                    value = name,
                    onValueChange = { name = it },
                    label = strings.placeNameLabel,
                    onSubmit = save,
                    onCancel = onDismiss,
                )
            },
            otherFavorites = otherFavorites,
            onShareLink = {
                onShareLink()
                onDismiss()
            },
            onFavoriteSelected = { place ->
                onFavoriteSelected(place)
                onDismiss()
            },
        )
    }

    if (asksToDelete) {
        DeleteFavoriteDialog(
            strings = strings,
            platform = platform,
            // The saved name, also when another one is typed above.
            placeName = currentName,
            onDelete = {
                onDelete()
                onDismiss()
            },
            onDismiss = { asksToDelete = false },
        )
    }
}

@Composable
private fun PlaceDialogActions(
    strings: ForecastScreenStrings,
    onDelete: (() -> Unit)?,
    onSave: () -> Unit,
    canSave: Boolean,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onDelete != null) {
            TextButton(onClick = onDelete) {
                Text(text = strings.delete, color = MaterialTheme.colorScheme.error)
            }
        }
        TextButton(onClick = onSave, enabled = canSave) { Text(text = strings.save) }
    }
}

@Composable
private fun PlaceDialogContent(
    strings: ForecastScreenStrings,
    nameField: @Composable () -> Unit,
    otherFavorites: List<SavedPlace>,
    onShareLink: () -> Unit,
    onFavoriteSelected: (SavedPlace) -> Unit,
) {
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        nameField()
        TextButton(onClick = onShareLink) {
            Icon(imageVector = Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = strings.shareLink)
        }
        if (otherFavorites.isNotEmpty()) {
            HorizontalDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                otherFavorites.forEach { place ->
                    OtherFavoriteRow(
                        place = place,
                        screenReaderName = strings.otherFavoriteName(place.name),
                        onClick = { onFavoriteSelected(place) },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun OtherFavoriteRow(place: SavedPlace, screenReaderName: String?, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics { screenReaderName?.let { contentDescription = it } }
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = place.name,
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = "${place.latitude.toFixedDecimalString(COORDINATE_DECIMALS)}, " +
                place.longitude.toFixedDecimalString(COORDINATE_DECIMALS),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private const val COORDINATE_DECIMALS = 4

@Preview(showBackground = true)
@Composable
private fun PlaceDialogContentPreview() {
    CloudbasePredictorTheme {
        PlaceDialogContent(
            strings = PreviewForecastScreenStrings,
            nameField = { Text(ForecastPreviewData.savedPlace.name) },
            otherFavorites = ForecastPreviewData.favoritePlaces,
            onShareLink = {},
            onFavoriteSelected = {},
        )
    }
}
