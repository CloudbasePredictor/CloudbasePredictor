@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.map

import android.view.WindowManager
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.places.MapPlacesSheet
import com.cloudbasepredictor.ui.places.MapPlacesSheetBody
import com.cloudbasepredictor.ui.places.MapPlacesSheetsState
import com.cloudbasepredictor.ui.places.MapSearchBody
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
                    // While they load too, so that the sheet does not jump when the rows arrive.
                    if (sheet == MapPlacesSheet.LAUNCH_SITES &&
                        (state.launchSiteRows.isNotEmpty() || state.isLoadingSites)
                    ) {
                        Modifier.fillMaxHeight(LAUNCH_SITES_HEIGHT)
                    } else {
                        Modifier
                    },
                ),
        )
    }
}

/**
 * The open search over the whole map: its field where the bar was, the results under it down to the bottom
 * edge. A tap on a row closes it and shows the place with its card.
 */
@Composable
internal fun MapSearchPanel(
    state: MapPlacesSheetsState,
    strings: PlacesSheetStrings,
    onRowClick: (PlaceSheetRow) -> Unit,
    onStarClick: (PlaceSheetRow) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxSize()) {
        MapSearchBody(
            state = state,
            strings = strings,
            field = { MapSearchField(search = state.search, strings = strings.search, onClose = state::dismiss) },
            onRowClick = onRowClick,
            onStarClick = onStarClick,
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(SEARCH_INSETS))
                .padding(top = 4.dp)
                .imePadding()
                .navigationBarsPadding(),
        )
    }
}

private val SEARCH_INSETS = WindowInsetsSides.Horizontal + WindowInsetsSides.Top

/**
 * The open search of a map pane beside or under the forecast, over the whole window: the pane alone, less the
 * keyboard, would leave the results a row or nothing. Back closes it like the search over the map.
 */
@Composable
internal fun MapSearchWindow(
    state: MapPlacesSheetsState,
    strings: PlacesSheetStrings,
    onRowClick: (PlaceSheetRow) -> Unit,
    onStarClick: (PlaceSheetRow) -> Unit,
) {
    Dialog(
        onDismissRequest = state::dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Below Android 11 the keyboard reaches the insets of the window only when the window resizes for it.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            @Suppress("DEPRECATION")
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        MapSearchPanel(state = state, strings = strings, onRowClick = onRowClick, onStarClick = onStarClick)
    }
}

/** The part of the window that the launch sites take; the numbered flags stay visible above. */
private const val LAUNCH_SITES_HEIGHT = 0.6f

@Preview(name = "Search", showBackground = true, heightDp = 640)
@Composable
private fun MapSearchPanelPreview() {
    CloudbasePredictorTheme {
        MapSearchPanel(
            state = remember { PlacesSheetPreviewData.searchState() },
            strings = rememberPlacesSheetStrings(),
            onRowClick = {},
            onStarClick = {},
        )
    }
}

@Preview(showBackground = true, heightDp = 480)
@Composable
private fun MapPlacesSheetLaunchSitesPreview() {
    CloudbasePredictorTheme {
        Surface {
            val state = remember { PlacesSheetPreviewData.launchSitesState() }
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
