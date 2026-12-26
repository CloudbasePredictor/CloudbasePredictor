@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.map

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.ui.places.MapPlacesSheet
import com.cloudbasepredictor.ui.places.MapPlacesSheetBody
import com.cloudbasepredictor.ui.places.MapPlacesSheetsState
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import com.cloudbasepredictor.ui.places.PlacesSheetStrings
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The Android container of the shared Recent or Launch sites sheet: a modal bottom sheet. The launch
 * sites leave the top of the map free, where their flags show the numbers of the rows.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MapPlacesSheet(
    state: MapPlacesSheetsState,
    sheet: MapPlacesSheet,
    strings: PlacesSheetStrings,
    onRowClick: (PlaceSheetRow) -> Unit,
    onStarClick: (PlaceSheetRow) -> Unit,
    onClearRecent: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = state::dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        MapPlacesSheetBody(
            state = state,
            sheet = sheet,
            strings = strings,
            onRowClick = onRowClick,
            onStarClick = onStarClick,
            onClearRecent = onClearRecent,
            modifier = Modifier
                .navigationBarsPadding()
                .then(
                    if (sheet == MapPlacesSheet.LAUNCH_SITES && state.launchSiteRows.isNotEmpty()) {
                        Modifier.fillMaxHeight(LAUNCH_SITES_HEIGHT)
                    } else {
                        Modifier
                    },
                ),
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
            val state = remember {
                MapPlacesSheetsState().apply {
                    inputs = PlacesSheetPreviewData.inputs
                    sites = PlacesSheetPreviewData.launchSites
                    openLaunchSites(PlacesSheetPreviewData.mapCenter)
                }
            }
            MapPlacesSheetBody(
                state = state,
                sheet = MapPlacesSheet.LAUNCH_SITES,
                strings = rememberPlacesSheetStrings(),
                onRowClick = {},
                onStarClick = {},
                onClearRecent = {},
            )
        }
    }
}
