@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.favorites

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.FavoritesImportPlan
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.model.SharedFavoritesSelection
import com.cloudbasepredictor.ui.preview.FavoritesSharePreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenPlatform
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreenPlatform
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.util.toFixedDecimalString

/**
 * Shows what a link adds before anything is saved: [FavoritesImportPlan.newPlaces] with a check box each,
 * ticked as [selection] says, and [onAdd] for the ticked ones; the places saved already without one; or
 * that the link was cut short ([FavoritesImportPlan.isIncompleteLink]). A tap on the name of any place
 * gives [onOpenPlace] its forecast, to show once without saving it. [extraAction] stands beside the
 * buttons, on the web for the Android app.
 */
@Composable
fun AddSharedFavoritesDialog(
    strings: FavoritesShareStrings,
    platform: ForecastScreenPlatform,
    plan: FavoritesImportPlan,
    selection: SharedFavoritesSelection,
    onSelectionChange: (SharedFavoritesSelection) -> Unit,
    onAdd: (List<SharedFavorite>) -> Unit,
    onOpenPlace: (PlaceLocation) -> Unit,
    onDismiss: () -> Unit,
    extraAction: (@Composable () -> Unit)? = null,
) {
    val hasNewPlaces = plan.newPlaces.isNotEmpty()
    val ticked = selection.tickedIn(plan)
    platform.Dialog(
        title = strings.addFavorites,
        onDismiss = onDismiss,
        confirmActions = {
            if (hasNewPlaces) {
                Button(onClick = { onAdd(ticked) }, enabled = ticked.isNotEmpty()) {
                    Text(strings.addSelected.replace("%s", ticked.size.toString()))
                }
            }
        },
        dismissAction = {
            if (!plan.isIncompleteLink) extraAction?.invoke()
            TextButton(onClick = onDismiss) { Text(if (hasNewPlaces) strings.cancel else strings.close) }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(ContentSpacing),
        ) {
            Text(
                text = when {
                    hasNewPlaces -> strings.fromLink
                    plan.isIncompleteLink -> strings.incompleteLink
                    else -> strings.allAlreadySaved
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (hasNewPlaces) NewPlaces(plan, selection, strings, onSelectionChange, onOpenPlace)
            if (plan.alreadySaved.isNotEmpty()) SavedPlaces(plan, hasNewPlaces, strings, onOpenPlace)
        }
    }
}

@Composable
private fun NewPlaces(
    plan: FavoritesImportPlan,
    selection: SharedFavoritesSelection,
    strings: FavoritesShareStrings,
    onSelectionChange: (SharedFavoritesSelection) -> Unit,
    onOpenPlace: (PlaceLocation) -> Unit,
) {
    Column {
        plan.newPlaces.forEachIndexed { index, place ->
            if (index > 0) HorizontalDivider()
            SharedPlaceRow(
                name = place.name,
                latitude = place.latitude,
                longitude = place.longitude,
                showForecastLabel = strings.showForecast,
                onOpen = { onOpenPlace(place.toPlaceLocation()) },
            ) {
                val isTicked = selection.isTicked(place)
                val state = if (isTicked) strings.selectedState else strings.notSelectedState
                val label = listOf(strings.addPlace.replace("%s", place.name), state)
                    .filter(String::isNotEmpty)
                    .joinToString(" ")
                Checkbox(
                    checked = isTicked,
                    onCheckedChange = { onSelectionChange(selection.toggled(place)) },
                    modifier = Modifier.semantics { contentDescription = label },
                )
            }
        }
    }
}

/** The places of the link that are favorites already, under a heading where new places stand above them. */
@Composable
private fun SavedPlaces(
    plan: FavoritesImportPlan,
    hasHeading: Boolean,
    strings: FavoritesShareStrings,
    onOpenPlace: (PlaceLocation) -> Unit,
) {
    if (hasHeading) {
        Text(
            text = strings.alreadySaved,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = ContentSpacing),
        )
    }
    Column {
        plan.alreadySaved.forEachIndexed { index, place ->
            if (index > 0) HorizontalDivider()
            SharedPlaceRow(
                name = place.name,
                latitude = place.latitude,
                longitude = place.longitude,
                showForecastLabel = strings.showForecast,
                onOpen = { onOpenPlace(PlaceLocation(place.latitude, place.longitude, place.name)) },
            ) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(CheckPadding).size(CheckSize),
                )
            }
        }
    }
}

/** [leading] beside the name and the coordinates, which open the forecast of the place. */
@Composable
private fun SharedPlaceRow(
    name: String,
    latitude: Double,
    longitude: Double,
    showForecastLabel: String,
    onOpen: () -> Unit,
    leading: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Column(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = RowMinHeight)
                .clickable(onClickLabel = showForecastLabel, role = Role.Button, onClick = onOpen)
                .padding(horizontal = RowSpacing, vertical = RowPadding),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = NAME_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${latitude.toFixedDecimalString(COORDINATE_DECIMAL_PLACES)}, " +
                    longitude.toFixedDecimalString(COORDINATE_DECIMAL_PLACES),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private const val COORDINATE_DECIMAL_PLACES = 4
private const val NAME_MAX_LINES = 2
private val ContentSpacing = 8.dp
private val RowPadding = 8.dp
private val RowSpacing = 12.dp
private val RowMinHeight = 48.dp
private val CheckSize = 24.dp

/** Puts the mark of a saved place where the check box of a new one stands. */
private val CheckPadding = 12.dp

@Preview(showBackground = true)
@Composable
private fun AddSharedFavoritesDialogPreview() {
    CloudbasePredictorTheme {
        AddSharedFavoritesDialog(
            strings = FavoritesSharePreviewData.strings,
            platform = PreviewForecastScreenPlatform,
            plan = FavoritesSharePreviewData.importPlan,
            selection = FavoritesSharePreviewData.selection,
            onSelectionChange = {},
            onAdd = {},
            onOpenPlace = {},
            onDismiss = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun AddSharedFavoritesDialogWithoutFavoritesPreview() {
    CloudbasePredictorTheme {
        AddSharedFavoritesDialog(
            strings = FavoritesSharePreviewData.strings,
            platform = PreviewForecastScreenPlatform,
            plan = FavoritesSharePreviewData.importPlanWithoutFavorites,
            selection = FavoritesSharePreviewData.allTicked,
            onSelectionChange = {},
            onAdd = {},
            onOpenPlace = {},
            onDismiss = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun AddSharedFavoritesDialogAllSavedPreview() {
    CloudbasePredictorTheme {
        AddSharedFavoritesDialog(
            strings = FavoritesSharePreviewData.strings,
            platform = PreviewForecastScreenPlatform,
            plan = FavoritesSharePreviewData.importPlan.copy(newPlaces = emptyList()),
            selection = FavoritesSharePreviewData.allTicked,
            onSelectionChange = {},
            onAdd = {},
            onOpenPlace = {},
            onDismiss = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun AddSharedFavoritesDialogIncompletePreview() {
    CloudbasePredictorTheme {
        AddSharedFavoritesDialog(
            strings = FavoritesSharePreviewData.strings,
            platform = PreviewForecastScreenPlatform,
            plan = FavoritesSharePreviewData.incompleteImportPlan,
            selection = FavoritesSharePreviewData.allTicked,
            onSelectionChange = {},
            onAdd = {},
            onOpenPlace = {},
            onDismiss = {},
        )
    }
}
