@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.components.readableContentWidth
import com.cloudbasepredictor.ui.places.formatSiteAltitude
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import java.util.Locale

@Composable
internal fun MapSelectionCards(
    selectedPlace: SavedPlace?,
    selectedLaunchSite: ParaglidingLaunchSite?,
    selectedFavoriteLaunchSite: FavoriteLaunchSiteMarker?,
    /** Null where the forecast is already beside the map. */
    onOpenForecast: (() -> Unit)?,
    onDismissSelection: () -> Unit,
    modifier: Modifier = Modifier,
    altitudeUnit: AltitudeUnit = AltitudeUnit.METERS,
    /** Stands above the card, or in its place without a selection. */
    message: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        modifier = modifier
            .readableContentWidth()
            .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        message()
        when {
            selectedFavoriteLaunchSite != null -> {
                LaunchSiteCard(
                    launchSite = selectedFavoriteLaunchSite.launchSite,
                    altitudeUnit = altitudeUnit,
                    favoritePlace = selectedFavoriteLaunchSite.favoritePlace,
                    onOpenForecast = onOpenForecast,
                    onDismiss = onDismissSelection,
                    modifier = Modifier.fillMaxWidth().testTag(MapTestTags.SELECTION_CARD),
                )
            }
            selectedLaunchSite != null -> {
                LaunchSiteCard(
                    launchSite = selectedLaunchSite,
                    altitudeUnit = altitudeUnit,
                    onOpenForecast = onOpenForecast,
                    onDismiss = onDismissSelection,
                    modifier = Modifier.fillMaxWidth().testTag(MapTestTags.SELECTION_CARD),
                )
            }
            selectedPlace != null -> {
                SelectedPointCard(
                    selectedPlace = selectedPlace,
                    onOpenForecast = onOpenForecast,
                    onDismiss = onDismissSelection,
                    modifier = Modifier.fillMaxWidth().testTag(MapTestTags.SELECTION_CARD),
                )
            }
        }
    }
}

@Composable
internal fun LaunchSiteCard(
    launchSite: ParaglidingLaunchSite,
    favoritePlace: SavedPlace? = null,
    onOpenForecast: (() -> Unit)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    altitudeUnit: AltitudeUnit = AltitudeUnit.METERS,
) {
    val cardDisplay = launchSiteCardDisplay(
        launchSite = launchSite,
        favoritePlace = favoritePlace,
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)),
    ) {
        // The name and the details scroll on a short screen or at a large font scale; the buttons stay
        // visible.
        SelectionCardContent(
            spacing = LAUNCH_SITE_CARD_SPACING,
            onDismiss = onDismiss,
            onOpenForecast = onOpenForecast,
        ) {
            SelectionCardTitle(title = cardDisplay.title)
            cardDisplay.originalName?.let { originalName ->
                Text(
                    text = stringResource(R.string.map_launch_site_original_name_format, originalName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(R.string.map_launch_site_source),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )

            launchSite.altitudeMeters?.let { altitudeMeters ->
                Text(
                    text = stringResource(
                        R.string.map_launch_site_altitude_format,
                        formatSiteAltitude(altitudeMeters, altitudeUnit),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            launchSite.windSummary()?.let { windSummary ->
                Text(
                    text = stringResource(R.string.map_launch_site_wind_format, windSummary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            launchSite.activities.takeIf { it.isNotEmpty() }?.let { activities ->
                Text(
                    text = stringResource(
                        R.string.map_launch_site_activity_format,
                        activities.joinToString(", "),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            launchSite.landingName?.let { landingName ->
                Text(
                    text = stringResource(R.string.map_launch_site_landing_format, landingName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            launchSite.cardDescription()?.let { description ->
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                )
            }

            Text(
                text = String.format(
                    Locale.US,
                    stringResource(R.string.coordinates_lat_lon_format),
                    launchSite.latitude,
                    launchSite.longitude,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                text = stringResource(R.string.map_launch_site_data_attribution),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal data class LaunchSiteCardDisplay(
    val title: String,
    val originalName: String?,
)

internal fun launchSiteCardDisplay(
    launchSite: ParaglidingLaunchSite,
    favoritePlace: SavedPlace?,
): LaunchSiteCardDisplay {
    val launchSiteName = launchSite.name.trim()
    val favoriteName = favoritePlace?.name?.trim()?.takeIf { name -> name.isNotEmpty() }
    if (favoriteName == null || favoriteName == launchSiteName) {
        return LaunchSiteCardDisplay(
            title = launchSite.name,
            originalName = null,
        )
    }
    return LaunchSiteCardDisplay(
        title = favoriteName,
        originalName = launchSite.name,
    )
}

/**
 * The message of a map that cannot be loaded, in the place of the card of a selection, so that the map buttons
 * keep clear of it; above the [card] where there is one. A low map has room for only one of them.
 */
@Composable
internal fun MapUnavailableCards(
    onRetry: () -> Unit,
    /** Whether a low map shows the [card], which the user can close, rather than the message. */
    isCardFirst: Boolean,
    /** The card of a selection or of Near me, with the padding of the slot; null without one. */
    card: (@Composable () -> Unit)?,
) {
    val messageFloor = selectionCardStackedMinHeight()
    // At a larger font the two buttons of the other card may stand one under the other.
    val cardFloor = messageFloor + if (LocalDensity.current.fontScale > 1f) SELECTION_CARD_BUTTON_ROW else 0.dp
    BoxWithConstraints {
        val messageMaxHeight = maxHeight - cardFloor - CARD_MARGIN * 3
        val isLow = messageMaxHeight < messageFloor
        val besideButtons = maxWidth - (EDGE_MARGIN + BUTTON_SIZE) * 2
        when {
            card == null || isLow && !isCardFirst -> MapUnavailableCard(
                onRetry = onRetry,
                modifier = Modifier
                    // On a phone on its side the map buttons, which have no room above the card, stand beside it.
                    .widthIn(max = if (isLow && besideButtons >= SLOT_BESIDE_BUTTONS) besideButtons else maxWidth)
                    .readableContentWidth()
                    .padding(horizontal = 16.dp, vertical = CARD_MARGIN),
            )
            !isLow -> Column {
                MapUnavailableCard(
                    onRetry = onRetry,
                    modifier = Modifier
                        .readableContentWidth()
                        .padding(start = 16.dp, top = CARD_MARGIN, end = 16.dp)
                        .heightIn(max = messageMaxHeight),
                )
                card()
            }
            else -> card()
        }
    }
}

private val CARD_MARGIN = 8.dp

/** From this width of the slot the message fits on a phone on its side in every language. */
private val SLOT_BESIDE_BUTTONS = 520.dp

/** From this width of its content the message has Retry beside its text. */
private val WIDE_MESSAGE = 380.dp

/** The text scrolls on a short screen or at a large font scale; Retry stays visible. */
@Composable
private fun MapUnavailableCard(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = @Composable { textModifier: Modifier ->
        Column(
            modifier = textModifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.map_unavailable_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.map_unavailable_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val retry = @Composable {
        Button(onClick = onRetry) {
            Text(text = stringResource(R.string.action_retry))
        }
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)),
    ) {
        BoxWithConstraints(modifier = Modifier.padding(horizontal = 16.dp)) {
            if (maxWidth >= WIDE_MESSAGE) {
                Row(
                    modifier = Modifier.padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    texts(Modifier.weight(1f))
                    retry()
                }
            } else {
                Column(
                    modifier = Modifier.padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    texts(Modifier.weight(1f, fill = false))
                    retry()
                }
            }
        }
    }
}

@Composable
internal fun SelectedPointCard(
    selectedPlace: SavedPlace,
    onOpenForecast: (() -> Unit)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)),
    ) {
        // A long name scrolls on a short screen or at a large font scale; the buttons stay visible.
        SelectionCardContent(
            spacing = POINT_CARD_SPACING,
            onDismiss = onDismiss,
            onOpenForecast = onOpenForecast,
        ) {
            SelectionCardTitle(title = selectedPlace.name)
            // A bare point is named by its coordinates already.
            if (!selectedPlace.isNamedByCoordinates()) {
                Text(
                    text = String.format(
                        Locale.US,
                        stringResource(R.string.coordinates_lat_lon_format),
                        selectedPlace.latitude,
                        selectedPlace.longitude,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun SavedPlace.isNamedByCoordinates(): Boolean =
    name == SavedPlace.fromCoordinates(latitude, longitude).name

@Composable
private fun SelectionCardTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * The [details] of a card, first the name, above its buttons. Where the card is too short for the buttons
 * under the first line of the name, as in the lowest map under the forecast, a lone Close button stands
 * beside the details, so the name keeps that line. Two buttons beside the name would leave it too little
 * width.
 */
@Composable
private fun SelectionCardContent(
    spacing: Dp,
    onDismiss: () -> Unit,
    onOpenForecast: (() -> Unit)?,
    details: @Composable ColumnScope.() -> Unit,
) {
    val stackedHeight = selectionCardStackedMinHeight(spacing)
    BoxWithConstraints {
        if (onOpenForecast == null && constraints.hasBoundedHeight && maxHeight < stackedHeight) {
            Row(
                modifier = Modifier.padding(SELECTION_CARD_PADDING),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(spacing),
                    content = details,
                )
                SelectionCardActions(onDismiss = onDismiss, onOpenForecast = onOpenForecast, isBesideDetails = true)
            }
        } else {
            Column(
                modifier = Modifier.padding(SELECTION_CARD_PADDING),
                verticalArrangement = Arrangement.spacedBy(spacing),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(spacing),
                    content = details,
                )
                SelectionCardActions(onDismiss = onDismiss, onOpenForecast = onOpenForecast)
            }
        }
    }
}

private val SELECTION_CARD_PADDING = 16.dp
private val LAUNCH_SITE_CARD_SPACING = 8.dp
private val POINT_CARD_SPACING = 10.dp

/** The larger spacing of the two cards, so that a least height without [spacing] holds either card. */
private val SELECTION_CARD_MAX_SPACING = maxOf(LAUNCH_SITE_CARD_SPACING, POINT_CARD_SPACING)

/**
 * The least height of a card with its buttons under the first line of the name, [spacing] apart: its
 * padding, that line as the title style really sets it (at a large font scale it grows by more than the
 * font scale tells), the gap and the row of buttons.
 */
@Composable
internal fun selectionCardStackedMinHeight(spacing: Dp = SELECTION_CARD_MAX_SPACING): Dp {
    val style = MaterialTheme.typography.titleMedium
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val line = remember(style, density, measurer) { measurer.measure("Ag", style, maxLines = 1).size.height }
    return SELECTION_CARD_PADDING * 2 + with(density) { line.toDp() } + spacing + SELECTION_CARD_BUTTON_ROW
}

/** The height of a row of buttons with their touch targets. */
private val SELECTION_CARD_BUTTON_ROW = 48.dp

@Composable
private fun SelectionCardActions(
    onDismiss: () -> Unit,
    onOpenForecast: (() -> Unit)?,
    modifier: Modifier = Modifier,
    isBesideDetails: Boolean = false,
) {
    FlowRow(
        modifier = if (isBesideDetails) modifier else modifier.fillMaxWidth(),
        horizontalArrangement = if (isBesideDetails) Arrangement.spacedBy(8.dp) else Arrangement.SpaceBetween,
    ) {
        OutlinedButton(
            onClick = onDismiss,
            modifier = Modifier.testTag(MapTestTags.SELECTION_CARD_CLOSE_BUTTON),
        ) {
            Text(text = stringResource(R.string.action_close))
        }
        if (onOpenForecast != null) {
            Button(
                onClick = onOpenForecast,
                modifier = Modifier.testTag(MapTestTags.SELECTION_CARD_OPEN_BUTTON),
            ) {
                Text(text = stringResource(R.string.action_show_forecast))
            }
        }
    }
}

@Composable
private fun ParaglidingLaunchSite.windSummary(): String? {
    if (orientations.isEmpty()) return null
    val best = orientations.filter { it.rating >= 2 }.map { it.direction }
    val possible = orientations.filter { it.rating == 1 }.map { it.direction }
    return when {
        best.isNotEmpty() && possible.isNotEmpty() -> {
            stringResource(
                R.string.map_launch_site_wind_best_possible,
                best.joinToString(", "),
                possible.joinToString(", "),
            )
        }
        best.isNotEmpty() -> best.joinToString(", ")
        possible.isNotEmpty() -> possible.joinToString(", ")
        else -> null
    }
}

private fun ParaglidingLaunchSite.cardDescription(): String? {
    val text = listOfNotNull(description, weather, flightRules).firstOrNull { it.isNotBlank() } ?: return null
    return text.shortenForCard(maxLength = 220)
}

private fun String.shortenForCard(maxLength: Int): String {
    if (length <= maxLength) return this
    return take(maxLength)
        .trimEnd()
        .trimEnd('.', ',', ';', ':')
        .plus("...")
}

@Preview(showBackground = true)
@Composable
private fun SelectedPointCardPreview() {
    CloudbasePredictorTheme {
        SelectedPointCard(
            selectedPlace = PreviewData.mapUiState.selectedPlace ?: PreviewData.savedPlace,
            onOpenForecast = {},
            onDismiss = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TappedPointCardPreview() {
    CloudbasePredictorTheme {
        SelectedPointCard(
            selectedPlace = PreviewData.tappedPoint,
            onOpenForecast = {},
            onDismiss = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LaunchSiteCardPreview() {
    CloudbasePredictorTheme {
        LaunchSiteCard(
            launchSite = PreviewData.paraglidingLaunchSite,
            onOpenForecast = {},
            onDismiss = {},
        )
    }
}

/** As in the lowest map under the forecast: the buttons stand beside the name. */
@Preview(showBackground = true)
@Composable
private fun ShortLaunchSiteCardPreview() {
    CloudbasePredictorTheme {
        LaunchSiteCard(
            launchSite = PreviewData.paraglidingLaunchSite,
            onOpenForecast = null,
            onDismiss = {},
            modifier = Modifier.height(80.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun MapSelectionCardsPreview() {
    CloudbasePredictorTheme {
        MapSelectionCards(
            selectedPlace = null,
            selectedLaunchSite = null,
            selectedFavoriteLaunchSite = FavoriteLaunchSiteMarker(
                favoritePlace = PreviewData.savedPlace,
                launchSite = PreviewData.paraglidingLaunchSite,
            ),
            onOpenForecast = {},
            onDismissSelection = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun MapUnavailableCardsPreview() {
    CloudbasePredictorTheme {
        MapUnavailableCards(
            onRetry = {},
            isCardFirst = false,
            card = {
                MapSelectionCards(
                    selectedPlace = PreviewData.savedPlace,
                    selectedLaunchSite = null,
                    selectedFavoriteLaunchSite = null,
                    onOpenForecast = {},
                    onDismissSelection = {},
                )
            },
        )
    }
}

/** On a phone on its side Retry stands beside the text. */
@Preview(showBackground = true, widthDp = 720, heightDp = 170)
@Composable
private fun MapUnavailableOnItsSidePreview() {
    CloudbasePredictorTheme {
        MapUnavailableCards(onRetry = {}, isCardFirst = false, card = null)
    }
}
