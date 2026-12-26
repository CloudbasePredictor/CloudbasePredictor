@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.web.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.launch
import com.cloudbasepredictor.ui.places.MapPlacesSheet
import com.cloudbasepredictor.ui.places.MapPlacesSheetBody
import com.cloudbasepredictor.ui.places.MapPlacesSheetsState
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.WebOverlay
import com.cloudbasepredictor.web.WebOverlayHost
import com.cloudbasepredictor.web.WebOverlayStyle
import com.cloudbasepredictor.web.LocalWebOverlayState
import com.cloudbasepredictor.web.i18n.LocalWebStrings

/**
 * The browser container of the shared Recent or Launch sites sheet: an overlay at the bottom of the
 * window like the sheets of the Android app, as wasmJs has no modal bottom sheet. The launch sites
 * leave the top of the map free, where their flags show the numbers of the rows.
 */
@Composable
internal fun WebPlacesSheet(
    state: MapPlacesSheetsState,
    sheet: MapPlacesSheet,
    onRowClick: (PlaceSheetRow) -> Unit,
    onStarClick: (PlaceSheetRow) -> Unit,
    onClearRecent: () -> Unit,
) {
    val webStrings = LocalWebStrings.current
    // A tap that closes the overlay is handled a frame later: removing the overlay within the click
    // detaches the clickable while it still reads its composition locals.
    val scope = rememberCoroutineScope()
    val later: (() -> Unit) -> Unit = { action -> scope.launch { withFrameNanos { }; action() } }
    BoxWithConstraints {
        val maxListHeight = maxHeight * if (sheet == MapPlacesSheet.LAUNCH_SITES) LAUNCH_SITES_HEIGHT else RECENT_HEIGHT
        WebOverlay(onDismiss = { later(state::dismiss) }, style = SheetStyle) {
            MapPlacesSheetBody(
                state = state,
                sheet = sheet,
                strings = webStrings.placeSheets.sheet,
                onRowClick = onRowClick,
                onStarClick = onStarClick,
                onClearRecent = onClearRecent,
                deferClose = later,
                footer = {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { later(state::dismiss) }) { Text(webStrings.actionClose) }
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
        val state = remember {
            MapPlacesSheetsState().apply {
                inputs = PlacesSheetPreviewData.inputs
                sites = PlacesSheetPreviewData.launchSites
                openLaunchSites(PlacesSheetPreviewData.mapCenter)
            }
        }
        WebPlacesSheet(
            state = state,
            sheet = MapPlacesSheet.LAUNCH_SITES,
            onRowClick = {},
            onStarClick = {},
            onClearRecent = {},
        )
        WebOverlayHost(LocalWebOverlayState.current)
    }
}
