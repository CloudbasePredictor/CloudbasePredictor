@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.map

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import com.cloudbasepredictor.ui.places.PlacesSheetChoice
import com.cloudbasepredictor.ui.places.PlacesSheetContent
import com.cloudbasepredictor.ui.places.PlacesSheetTestTags
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** The sheets that the chips of the map open, besides the favorites. */
enum class MapSheet {
    RECENT,
    LAUNCH_SITES,
}

/** Where the distances of a sheet are measured from: the device where it is known, else the map center. */
internal data class DistanceReference(
    val location: PlaceLocation,
    val isDevice: Boolean,
)

/**
 * The Recent or the Launch sites sheet over the map. The launch sites leave the top of the map free,
 * where their flags show the numbers of the rows. [nearMe] is null while the device location is unknown.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MapPlacesSheet(
    sheet: MapSheet,
    rows: List<PlaceSheetRow>,
    listState: LazyListState,
    nearMe: Boolean?,
    onNearMeChange: (Boolean) -> Unit,
    onRowClick: (PlaceSheetRow) -> Unit,
    onStarClick: (PlaceSheetRow) -> Unit,
    onClearRecent: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        MapPlacesSheetContent(
            sheet = sheet,
            rows = rows,
            listState = listState,
            nearMe = nearMe,
            onNearMeChange = onNearMeChange,
            onRowClick = onRowClick,
            onStarClick = onStarClick,
            onClearRecent = onClearRecent,
            modifier = Modifier
                .navigationBarsPadding()
                .then(
                    if (sheet == MapSheet.LAUNCH_SITES && rows.isNotEmpty()) {
                        Modifier.fillMaxHeight(LAUNCH_SITES_HEIGHT)
                    } else {
                        Modifier
                    },
                ),
        )
    }
}

@Composable
internal fun MapPlacesSheetContent(
    sheet: MapSheet,
    rows: List<PlaceSheetRow>,
    listState: LazyListState,
    nearMe: Boolean?,
    onNearMeChange: (Boolean) -> Unit,
    onRowClick: (PlaceSheetRow) -> Unit,
    onStarClick: (PlaceSheetRow) -> Unit,
    onClearRecent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = rememberPlacesSheetStrings()
    when (sheet) {
        MapSheet.LAUNCH_SITES -> PlacesSheetContent(
            title = strings.launchSites,
            subtitle = if (nearMe == true) strings.nearYou else strings.nearMapCenter,
            rows = rows,
            emptyText = strings.launchSitesEmpty,
            strings = strings,
            onRowClick = onRowClick,
            onStarClick = onStarClick,
            listState = listState,
            choices = if (nearMe == null) {
                emptyList()
            } else {
                listOf(
                    PlacesSheetChoice(strings.mapArea, isSelected = !nearMe, onClick = { onNearMeChange(false) }),
                    PlacesSheetChoice(strings.nearMe, isSelected = nearMe, onClick = { onNearMeChange(true) }),
                )
            },
            modifier = modifier.testTag(MapTestTags.LAUNCH_SITES_SHEET),
        )
        MapSheet.RECENT -> PlacesSheetContent(
            title = strings.recent,
            rows = rows,
            emptyText = strings.recentEmpty,
            strings = strings,
            onRowClick = onRowClick,
            onStarClick = onStarClick,
            listState = listState,
            headerActions = {
                if (rows.isNotEmpty()) {
                    TextButton(
                        onClick = onClearRecent,
                        modifier = Modifier.testTag(PlacesSheetTestTags.CLEAR),
                    ) { Text(strings.clear) }
                }
            },
            modifier = modifier.testTag(MapTestTags.RECENT_SHEET),
        )
    }
}

/** The part of the window that the launch sites take; the numbered flags stay visible above. */
private const val LAUNCH_SITES_HEIGHT = 0.6f

@Preview(showBackground = true, heightDp = 480)
@Composable
private fun MapPlacesSheetLaunchSitesPreview() {
    CloudbasePredictorTheme {
        Surface {
            MapPlacesSheetContent(
                sheet = MapSheet.LAUNCH_SITES,
                rows = PreviewData.launchSiteRows,
                listState = rememberLazyListState(),
                nearMe = false,
                onNearMeChange = {},
                onRowClick = {},
                onStarClick = {},
                onClearRecent = {},
            )
        }
    }
}

@Preview(showBackground = true, heightDp = 360)
@Composable
private fun MapPlacesSheetRecentPreview() {
    CloudbasePredictorTheme {
        Surface {
            MapPlacesSheetContent(
                sheet = MapSheet.RECENT,
                rows = PreviewData.recentRows,
                listState = rememberLazyListState(),
                nearMe = null,
                onNearMeChange = {},
                onRowClick = {},
                onStarClick = {},
                onClearRecent = {},
            )
        }
    }
}
