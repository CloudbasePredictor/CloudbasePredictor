@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.forecast

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.WebOverlay
import com.cloudbasepredictor.web.WebTextField
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.preview.WebPreviewData

/**
 * Favorite editor opened from the star or the title of the forecast, with the actions of Android's
 * `SaveFavoriteDialog`: name and save the current location, rename or delete a saved one, or jump to
 * another favorite.
 */
@Suppress("LongMethod", "LongParameterList")
@Composable
internal fun WebSaveFavoriteDialog(
    currentName: String,
    isFavorite: Boolean,
    otherFavorites: List<SavedPlace>,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
    onJumpToFavorite: (SavedPlace) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalWebStrings.current
    var name by remember { mutableStateOf(currentName) }
    val save = {
        if (name.isNotBlank()) {
            onSave(name.trim())
            onDismiss()
        }
    }
    WebOverlay(onDismiss = onDismiss, modifier = modifier) {
        // The native input is always above the canvas, so it must leave when another overlay opens
        // over this one.
        val showsInput = isTopmost
        // Everything but the actions scrolls, so a short landscape screen keeps the actions in view.
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            Text(
                text = if (isFavorite) strings.editFavorite else strings.saveFavorite,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
            Column(verticalArrangement = Arrangement.spacedBy(LabelSpacing)) {
                Text(
                    text = strings.manualNamePlaceholder,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                Box(modifier = Modifier.fillMaxWidth().height(FieldHeight)) {
                    if (showsInput) {
                        WebTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = strings.manualNameLabel,
                            onSubmit = save,
                            onCancel = onDismiss,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            if (otherFavorites.isNotEmpty()) {
                OtherFavorites(
                    otherFavorites = otherFavorites,
                    onSelected = { place ->
                        onJumpToFavorite(place)
                        onDismiss()
                    },
                )
            }
        }
        // Three actions with long translations must fit one row on a 320 px wide screen.
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss, contentPadding = ActionPadding) {
                Text(strings.actionCancel)
            }
            if (isFavorite) {
                TextButton(
                    onClick = {
                        onDelete()
                        onDismiss()
                    },
                    contentPadding = ActionPadding,
                ) {
                    Text(text = strings.actionDelete, color = MaterialTheme.colorScheme.error)
                }
            }
            TextButton(onClick = save, enabled = name.isNotBlank(), contentPadding = ActionPadding) {
                Text(strings.actionSave)
            }
        }
    }
}

@Composable
private fun OtherFavorites(
    otherFavorites: List<SavedPlace>,
    onSelected: (SavedPlace) -> Unit,
) {
    Text(
        text = LocalWebStrings.current.jumpToAnotherFavorite,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelLarge,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = ListMaxHeight)
            .verticalScroll(rememberScrollState()),
    ) {
        otherFavorites.forEachIndexed { index, place ->
            if (index > 0) HorizontalDivider()
            FavoriteJumpRow(place = place, onClick = { onSelected(place) })
        }
    }
}

@Composable
private fun FavoriteJumpRow(
    place: SavedPlace,
    onClick: () -> Unit,
) {
    val strings = LocalWebStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = strings.jumpToFavoriteContentDescription.replace("%s", place.name)
            }
            .padding(vertical = RowSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = place.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = "${place.latitude}, ${place.longitude}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private val ListMaxHeight = 260.dp
private val FieldHeight = 48.dp
private val SectionSpacing = 12.dp
private val LabelSpacing = 4.dp
private val RowSpacing = 12.dp
private val ActionPadding = PaddingValues(horizontal = 8.dp)

@Preview(name = "Web save favorite dialog", showBackground = true, widthDp = 520, heightDp = 520)
@Composable
private fun WebSaveFavoriteDialogPreview() {
    CloudbasePredictorTheme {
        WebSaveFavoriteDialog(
            currentName = "Brauneck",
            isFavorite = true,
            otherFavorites = WebPreviewData.favoritePlaces,
            onSave = {},
            onDelete = {},
            onJumpToFavorite = {},
            onDismiss = {},
        )
    }
}
