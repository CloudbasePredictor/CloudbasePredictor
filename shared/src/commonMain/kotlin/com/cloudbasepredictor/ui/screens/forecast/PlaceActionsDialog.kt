@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.OpenInNew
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenPlatform
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The actions of one place of the list of places, opened by its "⋮" or a long press. A place that is not a
 * favorite can only be opened and shared. Each action closes the dialog first.
 */
@Composable
fun PlaceActionsDialog(
    strings: ForecastScreenStrings,
    platform: ForecastScreenPlatform,
    place: SavedPlace,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onShareLink: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val then = { action: () -> Unit ->
        {
            onDismiss()
            action()
        }
    }
    platform.Dialog(
        title = place.name,
        onDismiss = onDismiss,
        confirmActions = {},
        dismissAction = { TextButton(onClick = onDismiss) { Text(text = strings.cancel) } },
    ) {
        PlaceActionsContent(
            strings = strings,
            isFavorite = place.isFavorite,
            onOpen = then(onOpen),
            onRename = then(onRename),
            onShareLink = then(onShareLink),
            onDelete = then(onDelete),
        )
    }
}

@Composable
private fun PlaceActionsContent(
    strings: ForecastScreenStrings,
    isFavorite: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onShareLink: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier
            .testTag(ForecastTestTags.PLACE_ACTIONS_DIALOG)
            .verticalScroll(rememberScrollState()),
    ) {
        PlaceAction(Icons.Outlined.OpenInNew, strings.places.open, onClick = onOpen)
        if (isFavorite) PlaceAction(Icons.Outlined.Edit, strings.places.rename, onClick = onRename)
        PlaceAction(Icons.Outlined.Share, strings.shareLink, onClick = onShareLink)
        if (isFavorite) {
            PlaceAction(Icons.Outlined.Delete, strings.delete, MaterialTheme.colorScheme.error, onClick = onDelete)
        }
    }
}

/** One line of the actions: the whole line is the button, as tall as a touch target. */
@Composable
private fun PlaceAction(
    icon: ImageVector,
    label: String,
    color: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Text(text = label, color = color, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Gives a favorite of the list of places another name. */
@Composable
fun RenamePlaceDialog(
    strings: ForecastScreenStrings,
    platform: ForecastScreenPlatform,
    place: SavedPlace,
    onRename: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(place.id) { mutableStateOf(place.name) }
    val save = {
        if (name.isNotBlank()) {
            onRename(name.trim())
            onDismiss()
        }
    }
    platform.Dialog(
        title = strings.places.renameTitle,
        onDismiss = onDismiss,
        confirmActions = { TextButton(onClick = save, enabled = name.isNotBlank()) { Text(text = strings.save) } },
        dismissAction = { TextButton(onClick = onDismiss) { Text(text = strings.cancel) } },
    ) {
        platform.NameField(
            value = name,
            onValueChange = { name = it },
            label = strings.placeNameLabel,
            onSubmit = save,
            onCancel = onDismiss,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaceActionsContentPreview() {
    CloudbasePredictorTheme {
        PlaceActionsContent(
            strings = PreviewForecastScreenStrings,
            isFavorite = ForecastPreviewData.savedPlace.isFavorite,
            onOpen = {},
            onRename = {},
            onShareLink = {},
            onDelete = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun RenamePlaceDialogPreview() {
    CloudbasePredictorTheme {
        RenamePlaceDialog(
            strings = PreviewForecastScreenStrings,
            platform = PreviewForecastScreenPlatform,
            place = ForecastPreviewData.savedPlace,
            onRename = {},
            onDismiss = {},
        )
    }
}
