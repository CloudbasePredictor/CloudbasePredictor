@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.favorites

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.util.toFixedDecimalString
import com.cloudbasepredictor.web.WebOverlay
import com.cloudbasepredictor.web.WebOverlayStyle
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.preview.WebDestinationPreviewData
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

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

/** Removal stands at the far end from the thumb; the rest of the row is one target that opens the forecast. */
@Composable
private fun FavoriteDialogRow(
    place: SavedPlace,
    onPlaceSelected: (SavedPlace) -> Unit,
    onPlaceDeleted: (SavedPlace) -> Unit,
) {
    val removeLabel = LocalWebStrings.current.removeFavoriteContentDescription.replace("%s", place.name)
    val removeInteraction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = RowSpacing),
        horizontalArrangement = Arrangement.spacedBy(ActionSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { onPlaceDeleted(place) }, interactionSource = removeInteraction) {
            Icon(
                imageVector = Icons.Outlined.Delete,
                contentDescription = removeLabel,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            OpenForecastTarget(
                place = place,
                onClick = { onPlaceSelected(place) },
                modifier = Modifier.fillMaxWidth(),
            )
            IconTooltip(text = removeLabel, iconInteraction = removeInteraction)
        }
    }
}

/**
 * Names the icon under the mouse or the keyboard focus. Not a Material `TooltipBox`: once its row
 * is removed, the accessibility tree of the page stops following the app, and the HTML map would hide
 * the part of the popup outside the card.
 */
@Composable
private fun IconTooltip(text: String, iconInteraction: InteractionSource) {
    val isHovered by iconInteraction.collectIsHoveredAsState()
    val isFocused by iconInteraction.collectIsFocusedAsState()
    var isShown by remember { mutableStateOf(false) }
    LaunchedEffect(isHovered, isFocused) {
        if (isHovered || isFocused) delay(TooltipDelay)
        isShown = isHovered || isFocused
    }
    if (isShown) {
        Text(
            text = text,
            modifier = Modifier
                .clearAndSetSemantics {}
                .background(MaterialTheme.colorScheme.inverseSurface, MaterialTheme.shapes.extraSmall)
                .heightIn(min = MinTargetHeight)
                .wrapContentHeight()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            color = MaterialTheme.colorScheme.inverseOnSurface,
            style = MaterialTheme.typography.bodySmall,
            maxLines = NAME_MAX_LINES,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The "Forecast" pill only shows where to tap: the whole target is a single button. */
@Composable
private fun OpenForecastTarget(place: SavedPlace, onClick: () -> Unit, modifier: Modifier = Modifier) {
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
                text = favoriteCoordinatesLabel(place),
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

internal fun favoriteCoordinatesLabel(place: SavedPlace): String {
    return "${place.latitude.toFixedDecimalString(COORDINATE_DECIMAL_PLACES)}, " +
        place.longitude.toFixedDecimalString(COORDINATE_DECIMAL_PLACES)
}

private const val COORDINATE_DECIMAL_PLACES = 4
private const val NAME_MAX_LINES = 2
private val TooltipDelay = 500.milliseconds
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
