@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.favorites

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.FavoritesImportPlan
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.ui.preview.FavoritesSharePreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenPlatform
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreenPlatform
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.util.toFixedDecimalString

/**
 * Shows what a link adds before anything is saved: [FavoritesImportPlan.newPlaces] with [onAdd], the
 * others only by name, or that the link was cut short ([FavoritesImportPlan.isIncompleteLink]).
 * [extraAction] stands beside the buttons, on the web for the Android app.
 */
@Composable
fun AddSharedFavoritesDialog(
    strings: FavoritesShareStrings,
    platform: ForecastScreenPlatform,
    plan: FavoritesImportPlan,
    onAdd: (List<SharedFavorite>) -> Unit,
    onDismiss: () -> Unit,
    extraAction: (@Composable () -> Unit)? = null,
) {
    val hasNewPlaces = plan.newPlaces.isNotEmpty()
    platform.Dialog(
        title = strings.addFavorites,
        onDismiss = onDismiss,
        confirmActions = {
            if (hasNewPlaces) {
                Button(onClick = { onAdd(plan.newPlaces) }) {
                    Text(strings.addCount.replace("%s", plan.newPlaces.size.toString()))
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
            if (hasNewPlaces) {
                Column {
                    plan.newPlaces.forEachIndexed { index, place ->
                        if (index > 0) HorizontalDivider()
                        NewPlaceRow(place)
                    }
                }
            }
            if (plan.alreadySavedNames.isNotEmpty()) {
                Text(
                    text = strings.alreadySaved.replace("%s", plan.alreadySavedNames.joinToString(", ")),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun NewPlaceRow(place: SharedFavorite) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = RowPadding),
        horizontalArrangement = Arrangement.spacedBy(RowSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(CheckSize),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = place.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = NAME_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${place.latitude.toFixedDecimalString(COORDINATE_DECIMAL_PLACES)}, " +
                    place.longitude.toFixedDecimalString(COORDINATE_DECIMAL_PLACES),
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
private val CheckSize = 22.dp

@Preview(showBackground = true)
@Composable
private fun AddSharedFavoritesDialogPreview() {
    CloudbasePredictorTheme {
        AddSharedFavoritesDialog(
            strings = FavoritesSharePreviewData.strings,
            platform = PreviewForecastScreenPlatform,
            plan = FavoritesSharePreviewData.importPlan,
            onAdd = {},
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
            onAdd = {},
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
            onAdd = {},
            onDismiss = {},
        )
    }
}
