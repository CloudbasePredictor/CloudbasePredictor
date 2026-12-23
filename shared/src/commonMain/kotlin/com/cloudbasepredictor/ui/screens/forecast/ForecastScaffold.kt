@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenPlatform
import com.cloudbasepredictor.ui.preview.previewForecastScreenActions
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The forecast screen of both apps: the header, the chart with help and model over it, the map
 * panel pulled up from below, and the days.
 *
 * [controlsBesideChart] puts the header and the days left of the chart, for a screen with too little
 * height for them. [mapPanel] fills the chart area and reports in pixels how much of its bottom it
 * covers. [altitudeChartModifier] goes to the charts with an altitude axis, [dayRowModifier] to the row
 * of days, which [dayRowScrollState] scrolls.
 */
@Composable
fun ForecastScaffold(
    uiState: ForecastUiState,
    strings: ForecastScreenStrings,
    actions: ForecastScreenActions,
    platform: ForecastScreenPlatform,
    mapPanel: @Composable BoxWithConstraintsScope.(onHeightChanged: (Float) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    controlsBesideChart: Boolean = false,
    altitudeChartModifier: Modifier = Modifier,
    dayRowScrollState: ScrollState = rememberScrollState(),
    dayRowModifier: Modifier = Modifier,
) {
    // A dialog belongs to the place it was opened for: going back in the browser changes the place below it.
    var openDialog by rememberSaveable(uiState.selectedPlace?.id) { mutableStateOf<ForecastDialog?>(null) }
    val openPlaceDialog = { openDialog = ForecastDialog.PLACE }

    // Keep the day picker on screen across loading transitions (e.g. when moving
    // the map panel or switching day) so its row doesn't disappear and shift the
    // whole layout. Reuse the last known day chips until fresh ones arrive.
    var lastDayChips by remember { mutableStateOf<List<ForecastDayChipUiModel>>(emptyList()) }
    if (uiState is ForecastReadyUiState) {
        lastDayChips = uiState.dayChips
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        // One arrangement for both layouts, so that turning a phone keeps the map panel.
        Row(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
        ) {
            if (controlsBesideChart) {
                ForecastSideControls(uiState, lastDayChips, strings, actions, openPlaceDialog)
            }
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                if (!controlsBesideChart) {
                    ForecastTopBar(
                        strings = strings,
                        placeName = uiState.selectedPlace?.name,
                        isFavorite = uiState.selectedPlace?.isFavorite == true,
                        selectedMode = uiState.selectedForecastMode,
                        onModeSelected = actions.onModeSelected,
                        onFavoriteClick = openPlaceDialog,
                        isRefreshEnabled = uiState.canRefresh,
                        isRefreshing = uiState.isRefreshing,
                        onRefresh = actions.onRefresh,
                        onOpenMap = actions.onOpenMap,
                    )
                }
                ForecastChartArea(
                    uiState = uiState,
                    strings = strings,
                    actions = actions,
                    platform = platform,
                    onOpenDialog = { openDialog = it },
                    mapPanel = mapPanel,
                    altitudeChartModifier = altitudeChartModifier,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
                if (!controlsBesideChart && lastDayChips.isNotEmpty()) {
                    ForecastDatePicker(
                        dayChips = lastDayChips,
                        selectedDayIndex = uiState.selectedDayIndex,
                        onDateSelected = actions.onDateSelected,
                        scrollState = dayRowScrollState,
                        modifier = dayRowModifier,
                    )
                }
            }
        }

        ForecastDialogs(openDialog, uiState, strings, actions, platform, onDismiss = { openDialog = null })
    }
}

internal enum class ForecastDialog { PLACE, MODEL, HELP }

@Composable
private fun ForecastChartArea(
    uiState: ForecastUiState,
    strings: ForecastScreenStrings,
    actions: ForecastScreenActions,
    platform: ForecastScreenPlatform,
    onOpenDialog: (ForecastDialog) -> Unit,
    mapPanel: @Composable BoxWithConstraintsScope.(onHeightChanged: (Float) -> Unit) -> Unit,
    altitudeChartModifier: Modifier,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var mapPanelHeightPx by remember { mutableFloatStateOf(0f) }
    var modelButtonBottomPx by remember { mutableIntStateOf(0) }

    BoxWithConstraints(modifier = modifier.testTag(ForecastTestTags.FORECAST_CHART_AREA)) {
        val contentModifier = Modifier
            .fillMaxWidth()
            .height((maxHeight - with(density) { mapPanelHeightPx.toDp() }).coerceAtLeast(0.dp))

        when (uiState) {
            is ForecastLoadingUiState,
            is ForecastNoPlaceUiState -> ForecastLoadingContent(
                text = strings.loading(uiState.selectedPlace?.name),
                modifier = contentModifier,
            )
            is ForecastErrorUiState -> ForecastErrorContent(
                message = strings.loadError(uiState.error),
                retryLabel = strings.retry,
                onRetry = actions.onRefresh,
                modifier = contentModifier,
            )
            is ForecastReadyUiState -> Box(modifier = contentModifier) {
                ForecastChart(
                    uiState = uiState,
                    description = strings.chartDescription(uiState.forecastText),
                    noThermalsMessage = strings.noThermals,
                    overlayBackHandler = platform.overlayBackHandler,
                    topOverlayClearance = with(density) { modelButtonBottomPx.toDp() },
                    actions = actions,
                    altitudeChartModifier = altitudeChartModifier,
                )
                ForecastHelpButton(
                    strings = strings,
                    onClick = { onOpenDialog(ForecastDialog.HELP) },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = HELP_BUTTON_START, top = 8.dp),
                )
            }
        }

        mapPanel { mapPanelHeightPx = it }

        ForecastModelButton(
            strings = strings,
            selectedModel = uiState.selectedModel,
            resolvedModel = uiState.resolvedModel,
            onClick = { onOpenDialog(ForecastDialog.MODEL) },
            age = (uiState as? ForecastReadyUiState)?.age,
            isOutdated = (uiState as? ForecastReadyUiState)?.isOutdated == true,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .onSizeChanged { modelButtonBottomPx = it.height }
                .padding(start = HELP_BUTTON_END, top = 8.dp, end = 8.dp),
        )
    }
}

@Composable
private fun ForecastDialogs(
    openDialog: ForecastDialog?,
    uiState: ForecastUiState,
    strings: ForecastScreenStrings,
    actions: ForecastScreenActions,
    platform: ForecastScreenPlatform,
    onDismiss: () -> Unit,
) {
    when (openDialog) {
        ForecastDialog.PLACE -> {
            val place = uiState.selectedPlace
            PlaceDialog(
                strings = strings,
                platform = platform,
                placeId = place?.id,
                currentName = favoriteDialogInitialName(place),
                isFavorite = place?.isFavorite == true,
                otherFavorites = uiState.favoritePlaces.filterNot { it.id == place?.id },
                onSave = actions.onSaveFavorite,
                onDelete = actions.onDeleteFavorite,
                onShareLink = actions.onShareLink,
                onFavoriteSelected = actions.onFavoriteSelected,
                onDismiss = onDismiss,
            )
        }
        ForecastDialog.MODEL -> platform.Sheet(onDismiss = onDismiss) {
            ForecastModelList(
                strings = strings,
                selectedModel = uiState.selectedModel,
                resolvedModel = uiState.resolvedModel,
                onModelSelected = { model ->
                    actions.onModelSelected(model)
                    onDismiss()
                },
            )
        }
        ForecastDialog.HELP -> if (uiState is ForecastReadyUiState) {
            ForecastHelpDialog(uiState, strings, platform, onDismiss)
        }
        null -> Unit
    }
}

internal val ForecastUiState.canRefresh: Boolean
    get() = selectedPlace != null && (this is ForecastReadyUiState || this is ForecastErrorUiState)

internal val ForecastUiState.isRefreshing: Boolean
    get() = (this as? ForecastReadyUiState)?.isRefreshing == true

private val HELP_BUTTON_START = 40.dp

// The help button is 48 dp wide; the model button wraps its label instead of covering it.
private val HELP_BUTTON_END = HELP_BUTTON_START + 48.dp + 4.dp

@Preview(name = "Forecast", showBackground = true, widthDp = 360, heightDp = 740)
@Composable
private fun ForecastScaffoldPreview() {
    CloudbasePredictorTheme {
        ForecastScaffold(
            uiState = ForecastPreviewData.readyState,
            strings = PreviewForecastScreenStrings,
            actions = previewForecastScreenActions,
            platform = PreviewForecastScreenPlatform,
            mapPanel = {},
        )
    }
}

@Preview(name = "Forecast, controls beside the chart", showBackground = true, widthDp = 720, heightDp = 360)
@Composable
private fun ForecastScaffoldLandscapePreview() {
    CloudbasePredictorTheme {
        ForecastScaffold(
            uiState = ForecastPreviewData.outdatedState,
            strings = PreviewForecastScreenStrings,
            actions = previewForecastScreenActions,
            platform = PreviewForecastScreenPlatform,
            mapPanel = {},
            controlsBesideChart = true,
        )
    }
}
