@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.web.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import com.cloudbasepredictor.ui.places.PlacesSheetChoice
import com.cloudbasepredictor.ui.places.PlacesSheetContent
import com.cloudbasepredictor.ui.places.PlacesSheetTestTags
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.WebOverlay
import com.cloudbasepredictor.web.WebOverlayHost
import com.cloudbasepredictor.web.WebOverlayStyle
import com.cloudbasepredictor.web.LocalWebOverlayState
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import androidx.compose.ui.platform.testTag

/**
 * The Recent or the Launch sites sheet over the map, at the bottom of the window like the sheets of
 * the Android app. The launch sites leave the top of the map free, where their flags show the numbers
 * of the rows. [nearMe] is null while the location of the device is unknown.
 */
@Composable
internal fun WebPlacesSheet(
    sheet: WebMapSheet,
    rows: List<PlaceSheetRow>,
    nearMe: Boolean?,
    onNearMeChange: (Boolean) -> Unit,
    onRowClick: (PlaceSheetRow) -> Unit,
    onStarClick: (PlaceSheetRow) -> Unit,
    onClearRecent: () -> Unit,
    onDismiss: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
) {
    val webStrings = LocalWebStrings.current
    val strings = webStrings.placeSheets.sheet
    BoxWithConstraints {
        val maxListHeight = maxHeight * if (sheet == WebMapSheet.LAUNCH_SITES) LAUNCH_SITES_HEIGHT else RECENT_HEIGHT
        WebOverlay(onDismiss = onDismiss, style = SheetStyle) {
            PlacesSheetContent(
                title = if (sheet == WebMapSheet.LAUNCH_SITES) strings.launchSites else strings.recent,
                subtitle = when {
                    sheet != WebMapSheet.LAUNCH_SITES -> null
                    nearMe == true -> strings.nearYou
                    else -> strings.nearMapCenter
                },
                rows = rows,
                emptyText = if (sheet == WebMapSheet.LAUNCH_SITES) strings.launchSitesEmpty else strings.recentEmpty,
                strings = strings,
                onRowClick = onRowClick,
                onStarClick = onStarClick,
                listState = listState,
                choices = if (sheet == WebMapSheet.LAUNCH_SITES && nearMe != null) {
                    listOf(
                        PlacesSheetChoice(strings.mapArea, isSelected = !nearMe, onClick = { onNearMeChange(false) }),
                        PlacesSheetChoice(strings.nearMe, isSelected = nearMe, onClick = { onNearMeChange(true) }),
                    )
                } else {
                    emptyList()
                },
                headerActions = {
                    if (sheet == WebMapSheet.RECENT && rows.isNotEmpty()) {
                        TextButton(
                            onClick = onClearRecent,
                            modifier = Modifier.testTag(PlacesSheetTestTags.CLEAR),
                        ) { Text(strings.clear) }
                    }
                },
                footer = {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onDismiss) { Text(webStrings.actionClose) }
                    }
                },
                modifier = Modifier.heightIn(max = maxListHeight),
            )
        }
    }
}

private val SheetStyle = WebOverlayStyle(
    alignment = Alignment.BottomCenter,
    maxWidth = 560.dp,
    margin = 8.dp,
    padding = 8.dp,
    spacing = 0.dp,
)

/** The part of the window that the launch sites take; the numbered flags stay visible above. */
private const val LAUNCH_SITES_HEIGHT = 0.6f
private const val RECENT_HEIGHT = 0.8f

@Preview(name = "Web launch sites sheet", showBackground = true, widthDp = 390, heightDp = 700)
@Composable
private fun WebPlacesSheetPreview() {
    CloudbasePredictorTheme {
        WebPlacesSheet(
            sheet = WebMapSheet.LAUNCH_SITES,
            rows = PlacesSheetPreviewData.launchSiteRows,
            nearMe = false,
            onNearMeChange = {},
            onRowClick = {},
            onStarClick = {},
            onClearRecent = {},
            onDismiss = {},
        )
        WebOverlayHost(LocalWebOverlayState.current)
    }
}
