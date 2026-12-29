@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.places

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocationCity
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The texts of the places sheets, from the resources on Android and from the web strings in the
 * browser. [addFavorite] and [isFavorite] carry one `%s`, the name of the place.
 */
data class PlacesSheetStrings(
    val launchSites: String,
    val recent: String,
    val favorites: String,
    val nearMapCenter: String,
    val nearYou: String,
    val mapArea: String,
    val nearMe: String,
    val launchSitesEmpty: String,
    val launchSitesLoading: String,
    val launchSitesFailed: String,
    val retry: String,
    val recentEmpty: String,
    val clear: String,
    /** `%s` is the name. */
    val addFavorite: String,
    /** `%s` is the name. */
    val isFavorite: String,
    val rows: PlaceRowTexts,
    val search: MapSearchStrings,
)

/** One of the choices above the list, such as "Map area" and "Near me". */
data class PlacesSheetChoice(
    val label: String,
    val isSelected: Boolean,
    val onClick: () -> Unit,
)

/** What a list without rows says while it waits for them or after they failed, with a way to try again. */
sealed interface PlacesSheetWait {
    data class Loading(val text: String) : PlacesSheetWait

    data class Failed(val text: String, val retryLabel: String, val onRetry: () -> Unit) : PlacesSheetWait
}

/** The test tags of the sheets, the same on Android and in the browser. */
object PlacesSheetTestTags {
    const val LIST = "places_sheet_list"
    const val ROW = "places_sheet_row"
    const val STAR = "places_sheet_star"
    const val CLEAR = "places_sheet_clear"
    const val LOADING = "places_sheet_loading"
    const val RETRY = "places_sheet_retry"
    const val LAUNCH_SITES_SHEET = "map_launch_sites_sheet"
    const val RECENT_SHEET = "map_recent_sheet"
}

/**
 * The list of one places sheet: the title with its [headerActions], the [choices], then the [rows].
 * The platform puts it in its own sheet: a bottom sheet on Android, an overlay in the browser. A tap
 * on a row calls [onRowClick]; the star calls [onStarClick] for a place that is no favorite yet.
 */
@Composable
fun PlacesSheetContent(
    title: String,
    rows: List<PlaceSheetRow>,
    emptyText: String,
    strings: PlacesSheetStrings,
    onRowClick: (PlaceSheetRow) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    choices: List<PlacesSheetChoice> = emptyList(),
    listState: LazyListState = rememberLazyListState(),
    onStarClick: ((PlaceSheetRow) -> Unit)? = null,
    headerActions: @Composable RowScope.() -> Unit = {},
    rowActions: (@Composable (PlaceSheetRow) -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    /** Shown instead of [emptyText] while there are no rows. */
    wait: PlacesSheetWait? = null,
    /** Drawn instead of the title, as the field of the search. */
    header: (@Composable () -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (header != null) {
            header()
        } else {
            PlacesSheetHeader(title = title, subtitle = subtitle, actions = headerActions)
        }
        PlacesSheetChoices(choices)
        if (rows.isEmpty()) {
            PlacesSheetNoRows(emptyText, wait)
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .testTag(PlacesSheetTestTags.LIST),
            ) {
                items(rows, key = { it.key }) { row ->
                    PlaceSheetRowItem(
                        row = row,
                        strings = strings,
                        onClick = { onRowClick(row) },
                        onStarClick = onStarClick,
                        actions = rowActions,
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = RowTextStart))
                }
            }
        }
        if (footer != null) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = SheetPadding, vertical = 4.dp),
                content = footer,
            )
        }
    }
}

@Composable
private fun PlacesSheetNoRows(emptyText: String, wait: PlacesSheetWait?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = SheetPadding, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (wait is PlacesSheetWait.Loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp).testTag(PlacesSheetTestTags.LOADING),
                strokeWidth = 2.dp,
            )
        }
        Text(
            text = when (wait) {
                is PlacesSheetWait.Loading -> wait.text
                is PlacesSheetWait.Failed -> wait.text
                null -> emptyText
            },
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (wait is PlacesSheetWait.Failed) {
            TextButton(onClick = wait.onRetry, modifier = Modifier.testTag(PlacesSheetTestTags.RETRY)) {
                Text(wait.retryLabel)
            }
        }
    }
}

@Composable
private fun PlacesSheetHeader(
    title: String,
    subtitle: String?,
    actions: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = SheetPadding, end = SheetPadding / 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(
                text = title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        actions()
    }
}

@Composable
private fun PlacesSheetChoices(choices: List<PlacesSheetChoice>) {
    if (choices.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = SheetPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            choices.forEach { choice ->
                FilterChip(
                    selected = choice.isSelected,
                    onClick = choice.onClick,
                    label = { Text(choice.label, maxLines = 1) },
                )
            }
        }
    }
}

@Composable
private fun PlaceSheetRowItem(
    row: PlaceSheetRow,
    strings: PlacesSheetStrings,
    onClick: () -> Unit,
    onStarClick: ((PlaceSheetRow) -> Unit)?,
    actions: (@Composable (PlaceSheetRow) -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinRowHeight)
            .padding(end = SheetPadding / 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = MinRowHeight)
                .clickable(onClick = onClick)
                .testTag(PlacesSheetTestTags.ROW)
                .padding(start = SheetPadding, top = 8.dp, bottom = 8.dp, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlaceRowLeading(row)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = row.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                row.status?.let { LaunchSiteStatusChip(it) }
                Text(
                    text = row.detail,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        when {
            actions != null -> actions(row)
            onStarClick != null -> PlaceStarButton(row, strings, onStarClick)
        }
    }
}

/** A filled star shows a favorite; an outlined one adds the place. */
@Composable
private fun PlaceStarButton(
    row: PlaceSheetRow,
    strings: PlacesSheetStrings,
    onStarClick: (PlaceSheetRow) -> Unit,
) {
    val description = (if (row.isFavorite) strings.isFavorite else strings.addFavorite).replace("%s", row.title)
    IconButton(
        onClick = { onStarClick(row) },
        enabled = !row.isFavorite,
        modifier = Modifier.testTag(PlacesSheetTestTags.STAR),
    ) {
        Icon(
            imageVector = if (row.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
            contentDescription = description,
            tint = if (row.isFavorite) FavoriteColor else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The flag with the number that the map shows beside it, the history mark, the star or the town. */
@Composable
private fun PlaceRowLeading(row: PlaceSheetRow) {
    Box(modifier = Modifier.size(LeadingSize).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        when (row.kind) {
            PlaceSheetRowKind.LAUNCH_SITE -> {
                Icon(
                    imageVector = Icons.Filled.Flag,
                    contentDescription = null,
                    tint = if (row.isFavorite) FavoriteColor else LaunchSiteColor,
                )
                row.number?.let { number -> NumberBadge(number, Modifier.align(Alignment.TopEnd)) }
            }
            PlaceSheetRowKind.RECENT -> Icon(
                imageVector = Icons.Outlined.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PlaceSheetRowKind.FAVORITE -> Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = null,
                tint = FavoriteColor,
            )
            PlaceSheetRowKind.TOWN -> Icon(
                imageVector = Icons.Outlined.LocationCity,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The number of a launch site, drawn the same on its flag on the map. */
@Composable
fun NumberBadge(number: Int, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.offset(x = 4.dp, y = (-4).dp).sizeIn(minWidth = BadgeSize, minHeight = BadgeSize),
        shape = CircleShape,
        color = NumberBadgeColor,
        contentColor = Color.White,
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 3.dp)) {
            Text(
                text = number.toString(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 12.sp,
                maxLines = 1,
            )
        }
    }
}

/** The colors of the markers on the map, the same in light and dark. */
val LaunchSiteColor = Color(0xFF00796B)
val FavoriteColor = Color(0xFFFFC107)
val NumberBadgeColor = Color(0xFF1F2F3A)

private val SheetPadding = 16.dp
private val LeadingSize = 32.dp
private val BadgeSize = 16.dp
private val MinRowHeight = 56.dp
private val RowTextStart = SheetPadding + LeadingSize + 12.dp

@Preview(showBackground = true, widthDp = 360, heightDp = 520)
@Composable
private fun PlacesSheetLaunchSitesPreview() {
    CloudbasePredictorTheme {
        Surface {
            PlacesSheetContent(
                title = PlacesSheetPreviewData.strings.launchSites,
                subtitle = PlacesSheetPreviewData.strings.nearMapCenter,
                rows = PlacesSheetPreviewData.launchSiteRows,
                emptyText = PlacesSheetPreviewData.strings.launchSitesEmpty,
                strings = PlacesSheetPreviewData.strings,
                choices = listOf(
                    PlacesSheetChoice(PlacesSheetPreviewData.strings.mapArea, isSelected = true, onClick = {}),
                    PlacesSheetChoice(PlacesSheetPreviewData.strings.nearMe, isSelected = false, onClick = {}),
                ),
                onRowClick = {},
                onStarClick = {},
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 420)
@Composable
private fun PlacesSheetRecentPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        Surface(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
            PlacesSheetContent(
                title = PlacesSheetPreviewData.strings.recent,
                rows = PlacesSheetPreviewData.recentRows,
                emptyText = PlacesSheetPreviewData.strings.recentEmpty,
                strings = PlacesSheetPreviewData.strings,
                onRowClick = {},
                onStarClick = {},
            )
        }
    }
}
