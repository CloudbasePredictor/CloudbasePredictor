@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.places

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlinx.coroutines.CancellationException

/** The sheets of the map, kept when the device turns. */
@Composable
fun rememberMapPlacesSheetsState(): MapPlacesSheetsState =
    rememberSaveable(saver = MapPlacesSheetsState.Saver) { MapPlacesSheetsState() }

/**
 * Loads the launch sites of the sheet whenever it looks somewhere else or asks again, and looks around
 * [mapCenter] when the sheet is open without a place to look around. [loadLaunchSites] may throw; the
 * sheet then says that they did not load and offers to try again.
 */
@Composable
fun MapPlacesSheetsEffects(
    state: MapPlacesSheetsState,
    showLaunchSites: Boolean,
    mapCenter: () -> PlaceLocation?,
    loadLaunchSites: suspend (LaunchSiteBounds) -> List<ParaglidingLaunchSite>,
) {
    LaunchedEffect(state.openSheet) {
        if (state.openSheet == MapPlacesSheet.LAUNCH_SITES && state.reference == null) state.lookAround(mapCenter())
    }
    val reference = state.reference
    LaunchedEffect(reference, showLaunchSites, state.loadAttempt) {
        if (reference == null) return@LaunchedEffect
        val sites = if (!showLaunchSites) {
            emptyList()
        } else {
            try {
                loadLaunchSites(launchSiteSheetBounds(reference))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (@Suppress("TooGenericExceptionCaught") ignored: Exception) {
                // The platform logs its own failures.
                null
            }
        }
        state.sitesLoaded(reference, sites)
    }
}

/**
 * The list of the [sheet] that is open: the launch sites with the choice between the map area and the
 * device, or the recent places with Clear. A tap on a row calls [onRowClick] after the sheet has
 * closed; the platform then selects the place ([PlaceSheetRow.selection]). The platform draws the
 * container around it and may add a [footer].
 */
@Composable
fun MapPlacesSheetBody(
    state: MapPlacesSheetsState,
    sheet: MapPlacesSheet,
    strings: PlacesSheetStrings,
    onRowClick: (PlaceSheetRow) -> Unit,
    onStarClick: (PlaceSheetRow) -> Unit,
    onClearRecent: () -> Unit,
    modifier: Modifier = Modifier,
    /** Runs a tap that closes the sheet; the browser runs it a frame later, outside the click. */
    deferClose: (() -> Unit) -> Unit = { it() },
    footer: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val rows = state.rows(sheet)
    val nearMe = state.nearMeChoice
    val isLaunchSites = sheet == MapPlacesSheet.LAUNCH_SITES
    PlacesSheetContent(
        title = if (isLaunchSites) strings.launchSites else strings.recent,
        subtitle = when {
            !isLaunchSites -> null
            nearMe == true -> strings.nearYou
            else -> strings.nearMapCenter
        },
        rows = rows,
        emptyText = if (isLaunchSites) strings.launchSitesEmpty else strings.recentEmpty,
        strings = strings,
        onRowClick = { row ->
            deferClose {
                state.showRow(row)
                onRowClick(row)
            }
        },
        onStarClick = onStarClick,
        listState = state.listState(sheet),
        choices = if (isLaunchSites && nearMe != null) {
            listOf(
                PlacesSheetChoice(strings.mapArea, isSelected = !nearMe, onClick = { state.chooseNearMe(false) }),
                PlacesSheetChoice(strings.nearMe, isSelected = nearMe, onClick = { state.chooseNearMe(true) }),
            )
        } else {
            emptyList()
        },
        headerActions = {
            if (!isLaunchSites && rows.isNotEmpty()) {
                TextButton(
                    onClick = onClearRecent,
                    modifier = Modifier.testTag(PlacesSheetTestTags.CLEAR),
                ) { Text(strings.clear) }
            }
        },
        footer = footer,
        wait = if (isLaunchSites) launchSitesWait(state, strings) else null,
        modifier = modifier.testTag(
            if (isLaunchSites) PlacesSheetTestTags.LAUNCH_SITES_SHEET else PlacesSheetTestTags.RECENT_SHEET,
        ),
    )
}

private fun launchSitesWait(state: MapPlacesSheetsState, strings: PlacesSheetStrings): PlacesSheetWait? = when {
    state.isLoadingSites -> PlacesSheetWait.Loading(strings.launchSitesLoading)
    state.hasSitesFailed -> PlacesSheetWait.Failed(strings.launchSitesFailed, strings.retry, state::retrySites)
    else -> null
}

@Preview(name = "Launch sites sheet", showBackground = true, heightDp = 480)
@Composable
private fun MapPlacesSheetBodyPreview() {
    CloudbasePredictorTheme {
        Surface {
            val state = remember { PlacesSheetPreviewData.launchSitesState() }
            MapPlacesSheetBody(
                state = state,
                sheet = MapPlacesSheet.LAUNCH_SITES,
                strings = PlacesSheetPreviewData.strings,
                onRowClick = {},
                onStarClick = {},
                onClearRecent = {},
            )
        }
    }
}

@Preview(name = "Recent sheet", showBackground = true, heightDp = 360)
@Composable
private fun MapPlacesSheetBodyRecentPreview() {
    CloudbasePredictorTheme {
        Surface {
            val state = remember { PlacesSheetPreviewData.recentState() }
            MapPlacesSheetBody(
                state = state,
                sheet = MapPlacesSheet.RECENT,
                strings = PlacesSheetPreviewData.strings,
                onRowClick = {},
                onStarClick = {},
                onClearRecent = {},
            )
        }
    }
}

@Preview(name = "Launch sites that did not load", showBackground = true, heightDp = 240)
@Composable
private fun MapPlacesSheetBodyFailedPreview() {
    CloudbasePredictorTheme {
        Surface {
            MapPlacesSheetBody(
                state = remember { PlacesSheetPreviewData.failedLaunchSitesState() },
                sheet = MapPlacesSheet.LAUNCH_SITES,
                strings = PlacesSheetPreviewData.strings,
                onRowClick = {},
                onStarClick = {},
                onClearRecent = {},
            )
        }
    }
}
