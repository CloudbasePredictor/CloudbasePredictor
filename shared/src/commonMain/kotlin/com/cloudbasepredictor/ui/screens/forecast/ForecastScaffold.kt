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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.places.ForecastPlacesOverview
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenPlatform
import com.cloudbasepredictor.ui.preview.previewForecastScreenActions
import com.cloudbasepredictor.ui.screens.forecast.views.ForecastOverlayBackHandler
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The forecast screen of both apps: the header, the chart, the map panel pulled up from below, and the
 * days. Nothing lies over the chart but what the chart draws itself and passing [messages].
 *
 * [controls] says where the header and the days stand. [mapPanel] is left out where the map has its own
 * pane; otherwise it fills the chart area and reports in pixels how much of its bottom it covers.
 * [altitudeChartModifier] goes to the charts with an altitude axis; the Stüve diagram is zoomed by
 * [stuveZoom] instead of the zoom in the state. [dayRowModifier] goes to the row
 * of days, which [dayRowScrollState] scrolls. [messages] stand at the bottom of the chart for a moment.
 */
@Suppress("LongMethod")
@Composable
fun ForecastScaffold(
    uiState: ForecastUiState,
    strings: ForecastScreenStrings,
    actions: ForecastScreenActions,
    platform: ForecastScreenPlatform,
    mapPanel: ForecastMapPanelSlot?,
    modifier: Modifier = Modifier,
    controls: ForecastControls = ForecastControls.AROUND_CHART,
    altitudeChartModifier: Modifier = Modifier,
    stuveZoom: StuveAltitudeZoom = rememberStuveAltitudeZoom(),
    dayRowScrollState: ScrollState = rememberScrollState(),
    dayRowModifier: Modifier = Modifier,
    /** The list of places that the place name opens; without it the name opens the place dialog. */
    placesOverview: ForecastPlacesOverview? = null,
    messages: @Composable () -> Unit = {},
    /** The dialog that shares all favorites, opened from the list of places; without it the list has no button. */
    shareFavoritesDialog: (@Composable (onDismiss: () -> Unit) -> Unit)? = null,
) {
    // A dialog belongs to the place it was opened for: going back in the browser changes the place below it.
    var openDialog by rememberSaveable(uiState.selectedPlace?.id) { mutableStateOf<ForecastDialog?>(null) }
    val openPlaceDialog = { openDialog = ForecastDialog.PLACE }
    // Without the list of places the name opens the place dialog, as the star does.
    val open: (ForecastDialog?) -> Unit = { dialog ->
        openDialog = if (dialog == ForecastDialog.PLACES && placesOverview == null) ForecastDialog.PLACE else dialog
    }
    val openPlaces = { open(ForecastDialog.PLACES) }
    // The header, or the views beside the chart, say whether they had room for the help button; where they
    // had not, the model list has it.
    var isHelpInModelList by remember { mutableStateOf(false) }

    // Keep the day picker on screen across loading transitions (e.g. when moving
    // the map panel or switching day) so its row doesn't disappear and shift the
    // whole layout. Reuse the last known day chips until fresh ones arrive; at
    // another place only their days, as the foehn belongs to the place before.
    var lastDayChips by remember { mutableStateOf<List<ForecastDayChipUiModel>>(emptyList()) }
    var lastDayChipsPlaceId by remember { mutableStateOf<String?>(null) }
    if (uiState is ForecastReadyUiState) {
        lastDayChips = uiState.dayChips
        lastDayChipsPlaceId = uiState.selectedPlace?.id
        // Not in the chart, which a turned phone may compose anew.
        TerrainMessage(uiState, actions.terrainMessages, actions.showTerrainMessage)
    } else if (uiState.selectedPlace?.id != lastDayChipsPlaceId) {
        lastDayChips = lastDayChips.map { it.copy(foehnMark = null, foehnTenths = null) }
        lastDayChipsPlaceId = uiState.selectedPlace?.id
    }

    Surface(
        // The controls keep the keyboard focus when a turned phone or a narrower window moves them.
        modifier = modifier.fillMaxSize().keepsFocusOfControls(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        // One arrangement for both layouts, so that turning a phone keeps the map panel.
        Row(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
        ) {
            if (controls == ForecastControls.BESIDE_CHART) {
                ForecastSideControls(
                    uiState = uiState,
                    dayChips = lastDayChips,
                    strings = strings,
                    actions = actions,
                    onOpenPlaceDialog = openPlaceDialog,
                    onOpenPlaces = openPlaces,
                    onOpenModels = { openDialog = ForecastDialog.MODEL },
                    onOpenHelp = { openDialog = ForecastDialog.HELP },
                )
            }
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                ForecastHeader(
                    controls = controls,
                    uiState = uiState,
                    dayChips = lastDayChips,
                    strings = strings,
                    actions = actions,
                    onOpenDialog = open,
                    onHelpPlacementChanged = { isInHeader -> isHelpInModelList = !isInHeader },
                )
                Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    if (controls == ForecastControls.ONE_ROW) {
                        ForecastSideViews(
                            uiState = uiState,
                            strings = strings,
                            actions = actions,
                            onOpenHelp = { openDialog = ForecastDialog.HELP },
                            onHelpPlacementChanged = { isHere -> isHelpInModelList = !isHere },
                        )
                    }
                    ForecastChartArea(
                        uiState = uiState,
                        strings = strings,
                        actions = actions,
                        platform = platform,
                        mapPanel = mapPanel,
                        messages = messages,
                        altitudeChartModifier = altitudeChartModifier,
                        stuveZoom = stuveZoom,
                        onOpenFoehn = { openDialog = ForecastDialog.FOEHN },
                        onOpenHelp = { openDialog = ForecastDialog.HELP },
                        isLow = controls != ForecastControls.AROUND_CHART,
                        // Beside the controls nothing above the chart keeps it from under the status bar.
                        topInsets = if (controls == ForecastControls.BESIDE_CHART) {
                            WindowInsets.statusBars
                        } else {
                            WindowInsets(0)
                        },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                if (controls == ForecastControls.AROUND_CHART && lastDayChips.isNotEmpty()) {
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

        ForecastDialogs(
            openDialog = openDialog,
            uiState = uiState,
            dayChips = lastDayChips,
            strings = strings,
            actions = actions,
            platform = platform,
            // The column beside the chart always has room for help.
            isHelpInModelList = isHelpInModelList && controls != ForecastControls.BESIDE_CHART,
            placesOverview = placesOverview,
            onOpen = open,
            shareFavoritesDialog = shareFavoritesDialog,
        )
    }
}

/** Where the place, the views and the days stand. The chart gets the height, so a low screen has them elsewhere. */
enum class ForecastControls {
    /** The header above the chart and the days below it. */
    AROUND_CHART,

    /** Everything in a column before the chart, for a screen with too little height. */
    BESIDE_CHART,

    /**
     * One low row above the chart and the views in a strip beside it, for a screen that is too low for the
     * bars and too narrow for the column: beside the map of a phone on its side, or in a split screen.
     */
    ONE_ROW,
}

internal enum class ForecastDialog { PLACE, PLACES, MODEL, HELP, DAYS, FOEHN }

/** What stands above the chart. */
@Composable
private fun ForecastHeader(
    controls: ForecastControls,
    uiState: ForecastUiState,
    dayChips: List<ForecastDayChipUiModel>,
    strings: ForecastScreenStrings,
    actions: ForecastScreenActions,
    onOpenDialog: (ForecastDialog) -> Unit,
    onHelpPlacementChanged: (Boolean) -> Unit,
) {
    val ready = uiState as? ForecastReadyUiState
    when (controls) {
        ForecastControls.AROUND_CHART -> ForecastTopBar(
            strings = strings,
            placeName = uiState.selectedPlace?.name,
            isFavorite = uiState.selectedPlace?.isFavorite == true,
            selectedMode = uiState.selectedForecastMode,
            onModeSelected = actions.onModeSelected,
            onFavoriteClick = { onOpenDialog(ForecastDialog.PLACE) },
            selectedModel = uiState.selectedModel,
            resolvedModel = uiState.resolvedModel,
            age = ready?.age,
            isOutdated = ready?.isOutdated == true,
            onModelClick = { onOpenDialog(ForecastDialog.MODEL) },
            isHelpEnabled = ready != null,
            onHelpClick = { onOpenDialog(ForecastDialog.HELP) },
            isRefreshEnabled = uiState.canRefresh,
            isRefreshing = uiState.isRefreshing,
            onRefresh = actions.onRefresh,
            onOpenMap = actions.onOpenMap,
            onClose = actions.onClose,
            onHelpPlacementChanged = onHelpPlacementChanged,
            onPlaceNameClick = { onOpenDialog(ForecastDialog.PLACES) },
        )
        ForecastControls.ONE_ROW -> ForecastCompactBar(
            uiState = uiState,
            dayChips = dayChips,
            strings = strings,
            actions = actions,
            onOpenDays = { onOpenDialog(ForecastDialog.DAYS) },
            onOpenPlaceDialog = { onOpenDialog(ForecastDialog.PLACE) },
            onOpenModels = { onOpenDialog(ForecastDialog.MODEL) },
        )
        ForecastControls.BESIDE_CHART -> Unit
    }
}

/**
 * The map panel in the chart area. It reports in pixels how much of the bottom it covers; while an overlay
 * on the chart is open, chartTakesBack says that the overlay closes first on Back.
 */
typealias ForecastMapPanelSlot =
    @Composable BoxWithConstraintsScope.(onHeightChanged: (Float) -> Unit, chartTakesBack: Boolean) -> Unit

/** [handler], which also tells [onEnabledChanged] whether it wants the next Back. */
@Composable
private fun rememberTrackedBackHandler(
    handler: ForecastOverlayBackHandler,
    onEnabledChanged: (Boolean) -> Unit,
): ForecastOverlayBackHandler {
    val currentOnEnabledChanged by rememberUpdatedState(onEnabledChanged)
    return remember(handler) {
        { enabled, onBack ->
            DisposableEffect(enabled) {
                currentOnEnabledChanged(enabled)
                onDispose { currentOnEnabledChanged(false) }
            }
            handler(enabled, onBack)
        }
    }
}

@Composable
private fun ForecastChartArea(
    uiState: ForecastUiState,
    strings: ForecastScreenStrings,
    actions: ForecastScreenActions,
    platform: ForecastScreenPlatform,
    mapPanel: ForecastMapPanelSlot?,
    messages: @Composable () -> Unit,
    altitudeChartModifier: Modifier,
    stuveZoom: StuveAltitudeZoom,
    onOpenFoehn: () -> Unit,
    onOpenHelp: () -> Unit,
    isLow: Boolean,
    /** What the system draws over the top of the chart area; the chart starts below it. */
    topInsets: WindowInsets,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var mapPanelHeightPx by remember { mutableFloatStateOf(0f) }
    // The overlay lies on top, so Back closes it before the map panel; the order of the handlers
    // in the dispatcher would depend on which of them was composed last.
    var isChartOverlayOpen by remember { mutableStateOf(false) }
    val chartOverlayBackHandler = rememberTrackedBackHandler(platform.overlayBackHandler) { isChartOverlayOpen = it }

    BoxWithConstraints(
        modifier = modifier.windowInsetsPadding(topInsets).testTag(ForecastTestTags.FORECAST_CHART_AREA),
    ) {
        val contentModifier = Modifier
            .fillMaxWidth()
            .height((maxHeight - with(density) { mapPanelHeightPx.toDp() }).coerceAtLeast(0.dp))

        when (uiState) {
            is ForecastLoadingUiState, is ForecastNoPlaceUiState, is ForecastErrorUiState ->
                ForecastMessage(uiState, strings, onRetry = actions.onRefresh, modifier = contentModifier)
            is ForecastReadyUiState -> Box(modifier = contentModifier) {
                ForecastChart(
                    uiState = uiState,
                    description = strings.chartDescription(uiState.forecastText),
                    strings = strings,
                    overlayBackHandler = chartOverlayBackHandler,
                    actions = actions,
                    altitudeChartModifier = altitudeChartModifier,
                    stuveZoom = stuveZoom,
                    onOpenFoehn = onOpenFoehn,
                    onOpenHelp = onOpenHelp,
                    isLow = isLow,
                )
            }
        }

        if (mapPanel == null) {
            mapPanelHeightPx = 0f
        } else {
            mapPanel({ mapPanelHeightPx = it }, isChartOverlayOpen)
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = with(density) { mapPanelHeightPx.toDp() }),
        ) { messages() }
    }
}

/** What stands in place of the chart while there is none. */
@Composable
private fun ForecastMessage(
    uiState: ForecastUiState,
    strings: ForecastScreenStrings,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (uiState is ForecastErrorUiState) {
        ForecastErrorContent(
            message = strings.loadError(uiState.error),
            retryLabel = strings.retry,
            onRetry = onRetry,
            modifier = modifier,
        )
    } else {
        ForecastLoadingContent(text = strings.loading(uiState.selectedPlace?.name), modifier = modifier)
    }
}

@Composable
private fun ForecastDialogs(
    openDialog: ForecastDialog?,
    uiState: ForecastUiState,
    dayChips: List<ForecastDayChipUiModel>,
    strings: ForecastScreenStrings,
    actions: ForecastScreenActions,
    platform: ForecastScreenPlatform,
    isHelpInModelList: Boolean,
    placesOverview: ForecastPlacesOverview?,
    onOpen: (ForecastDialog?) -> Unit,
    shareFavoritesDialog: (@Composable (onDismiss: () -> Unit) -> Unit)?,
) {
    val onDismiss = { onOpen(null) }
    when (openDialog) {
        ForecastDialog.PLACE -> {
            val place = uiState.selectedPlace
            PlaceDialog(
                strings = strings,
                platform = platform,
                placeId = place?.id,
                currentName = favoriteDialogInitialName(place),
                isFavorite = place?.isFavorite == true,
                onSave = actions.onSaveFavorite,
                onDelete = actions.onDeleteFavorite,
                onShareLink = actions.onShareLink,
                onDismiss = onDismiss,
            )
        }
        ForecastDialog.PLACES -> placesOverview?.let {
            platform.Sheet(onDismiss = onDismiss) {
                ForecastPlaces(uiState, dayChips, strings, actions, platform, it, shareFavoritesDialog, onDismiss)
            }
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
                onOpenHelp = if (isHelpInModelList && uiState is ForecastReadyUiState) {
                    { onOpen(ForecastDialog.HELP) }
                } else {
                    null
                },
            )
        }
        ForecastDialog.HELP -> if (uiState is ForecastReadyUiState) {
            ForecastHelpDialog(uiState, strings, platform, onDismiss)
        }
        ForecastDialog.DAYS -> platform.Sheet(onDismiss = onDismiss) {
            ForecastDayList(
                uiState = uiState,
                dayChips = dayChips,
                strings = strings,
                onOpenPlaceDialog = { onOpen(ForecastDialog.PLACE) },
                onOpenPlaces = { onOpen(ForecastDialog.PLACES) },
                onDateSelected = { date ->
                    actions.onDateSelected(date)
                    onDismiss()
                },
            )
        }
        ForecastDialog.FOEHN -> if (uiState is ForecastReadyUiState) {
            ForecastFoehnDialog(uiState, strings.foehn, platform, onDismiss)
        }
        null -> Unit
    }
}

internal val ForecastUiState.canRefresh: Boolean
    get() = selectedPlace != null && (this is ForecastReadyUiState || this is ForecastErrorUiState)

internal val ForecastUiState.isRefreshing: Boolean
    get() = (this as? ForecastReadyUiState)?.isRefreshing == true

@Preview(name = "Forecast", showBackground = true, widthDp = 360, heightDp = 740)
@Composable
private fun ForecastScaffoldPreview() {
    CloudbasePredictorTheme {
        ForecastScaffold(
            uiState = ForecastPreviewData.readyState,
            strings = PreviewForecastScreenStrings,
            actions = previewForecastScreenActions,
            platform = PreviewForecastScreenPlatform,
            mapPanel = { _, _ -> },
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
            mapPanel = { _, _ -> },
            controls = ForecastControls.BESIDE_CHART,
        )
    }
}

@Preview(name = "Forecast beside the map on a phone", showBackground = true, widthDp = 400, heightDp = 360)
@Composable
private fun ForecastScaffoldOneRowPreview() {
    CloudbasePredictorTheme {
        ForecastScaffold(
            uiState = ForecastPreviewData.readyState,
            strings = PreviewForecastScreenStrings,
            actions = previewForecastScreenActions,
            platform = PreviewForecastScreenPlatform,
            mapPanel = null,
            controls = ForecastControls.ONE_ROW,
        )
    }
}

@Preview(name = "Forecast with foehn on a phone", showBackground = true, widthDp = 400, heightDp = 800)
@Composable
private fun ForecastScaffoldFoehnPreview() {
    CloudbasePredictorTheme {
        ForecastScaffold(
            uiState = ForecastFoehnPreviewData.readyState(ForecastMode.THERMIC),
            strings = PreviewForecastScreenStrings,
            actions = previewForecastScreenActions,
            platform = PreviewForecastScreenPlatform,
            mapPanel = null,
            controls = ForecastControls.AROUND_CHART,
        )
    }
}
