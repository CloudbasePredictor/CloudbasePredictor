@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** Opened from the star: save, rename or delete the place, or share it. The place name opens the list of places. */
@Composable
fun PlaceDialog(
    strings: ForecastScreenStrings,
    platform: ForecastScreenPlatform,
    placeId: String?,
    currentName: String,
    isFavorite: Boolean,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
    onShareLink: () -> Unit,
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
            onShareLink = {
                onShareLink()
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
    onShareLink: () -> Unit,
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
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaceDialogContentPreview() {
    CloudbasePredictorTheme {
        PlaceDialogContent(
            strings = PreviewForecastScreenStrings,
            nameField = { Text(ForecastPreviewData.savedPlace.name) },
            onShareLink = {},
        )
    }
}
