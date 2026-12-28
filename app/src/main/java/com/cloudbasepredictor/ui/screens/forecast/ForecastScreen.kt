@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.forecast

import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.rememberRestingMapLoader
import com.cloudbasepredictor.ui.panes.RestingMapLoader
import com.cloudbasepredictor.ui.screens.map.AndroidShareFavoritesDialog
import com.cloudbasepredictor.ui.panes.VisiblePanes
import com.cloudbasepredictor.ui.places.ForecastPlacesOverview
import com.cloudbasepredictor.ui.panes.WindowLayout
import com.cloudbasepredictor.ui.panes.forecastControls
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

/**
 * The forecast of [placeLocation]. Its owner keeps the place, also for the map beside the forecast:
 * [mapLoader] asks to change it in place, so that only the forecast data reloads. Going
 * through navigation would recreate the screen and collapse the map panel on every move.
 */
@Suppress("LongParameterList", "LongMethod")
@Composable
fun ForecastRoute(
    placeLocation: PlaceLocation,
    onOpenMap: () -> Unit,
    onPlaceLocationChanged: (PlaceLocation) -> Unit,
    layout: WindowLayout = PhoneInPortrait,
    onClose: (() -> Unit)? = null,
    isBesideMap: Boolean = onClose != null,
    /** The day (yyyy-MM-dd) to show; [onRequestedDateShown] says that it is selected. */
    requestedDate: String? = null,
    onRequestedDateShown: () -> Unit = {},
    mapLoader: RestingMapLoader = rememberRestingMapLoader(),
    viewModel: ForecastViewModel = assistedMetroViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isMapPanelExpanded by viewModel.isMapPanelExpanded.collectAsStateWithLifecycle()
    val placesOverview by viewModel.placesOverview.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(viewModel, placeLocation) {
        viewModel.setPlaceLocation(placeLocation)
    }

    LaunchedEffect(viewModel, requestedDate) {
        if (requestedDate != null) {
            viewModel.selectDay(requestedDate)
            onRequestedDateShown()
        }
    }

    val loadedPlace = uiState.selectedPlace.takeUnless { uiState.isLoading }
    LaunchedEffect(mapLoader.loads, loadedPlace) {
        loadedPlace?.let { mapLoader.loads.forecastLoaded(ForecastMapLocation(it.latitude, it.longitude)) }
    }

    // The list of places loads only while it is seen: not with the app in the background.
    LifecycleStartEffect(viewModel) {
        viewModel.setScreenStarted(true)
        onStopOrDispose { viewModel.setScreenStarted(false) }
    }

    LaunchedEffect(viewModel) {
        viewModel.networkErrorEvent.collectLatest { error ->
            Toast.makeText(context, forecastRefreshErrorMessage(error), Toast.LENGTH_SHORT).show()
        }
    }

    val textLocales = LocalConfiguration.current.locales.toLanguageTags()
    LaunchedEffect(viewModel, textLocales) {
        viewModel.setTextLocales(textLocales)
    }

    LaunchedEffect(viewModel) {
        viewModel.favoriteUpdateFailedEvent.collectLatest {
            Toast.makeText(context, R.string.favorite_update_failed, Toast.LENGTH_SHORT).show()
        }
    }

    ForecastScreen(
        uiState = uiState,
        onDateSelected = viewModel::selectDay,
        onForecastModeSelected = viewModel::selectForecastMode,
        onForecastViewportTopChanged = viewModel::updateChartTopAltitude,
        stuveZoom = rememberStuveAltitudeZoom(viewModel::savedStuveTopAltitude, viewModel::saveStuveTopAltitude),
        onStuveHourChanged = viewModel::updateStuveHour,
        onSaveFavorite = viewModel::saveFavorite,
        onDeleteFavorite = viewModel::deleteFavorite,
        onRenameFavorite = viewModel::renameFavorite,
        onDeleteFavoritePlace = viewModel::deleteFavorite,
        onSharePlaceLink = { place ->
            val link = place.toForecastLink(uiState.selectedModel, uiState.selectedForecastMode)
            context.startActivity(link.toShareIntent())
        },
        onFavoriteSelected = { place ->
            viewModel.recordOpened(place)
            onPlaceLocationChanged(PlaceLocation.fromSavedPlace(place))
        },
        onShareLink = { uiState.toForecastLink()?.let { context.startActivity(it.toShareIntent()) } },
        onRetryLoad = viewModel::retryLoad,
        onModelSelected = viewModel::selectModel,
        onOpenMap = onOpenMap,
        mapLoader = mapLoader,
        initiallyExpandedMap = isMapPanelExpanded,
        onMapExpandedChanged = viewModel::setMapPanelExpanded,
        layout = layout,
        onClose = onClose,
        isBesideMap = isBesideMap,
        placesOverview = placesOverview,
        onPlacesShown = viewModel::setPlacesListShown,
        onPlaceDaySelected = { place, date ->
            viewModel.recordOpened(place)
            viewModel.selectDay(date)
            onPlaceLocationChanged(PlaceLocation.fromSavedPlace(place))
        },
        onLoadPlaceForecast = viewModel::loadPlaceForecast,
        terrainMessages = viewModel.terrainMessages,
        showTerrainMessage = rememberTerrainToast(),
    )
}

/** The toast comes with the app in front, and goes when it is cancelled or the app goes to the background. */
@Composable
private fun rememberTerrainToast(): suspend () -> Unit {
    val activity = LocalActivity.current
    val context = LocalContext.current.applicationContext
    val text = stringResource(R.string.chart_calculated_without_terrain)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return remember(activity, context, text, lifecycle) {
        {
            val toast = lifecycle.withResumed { Toast.makeText(context, text, Toast.LENGTH_LONG).apply { show() } }
            try {
                lifecycle.currentStateFlow.first { !it.isAtLeast(Lifecycle.State.STARTED) }
            } finally {
                // It stays over the screen that comes after a change of the language or the theme.
                if (activity?.isChangingConfigurations != true) toast.cancel()
            }
        }
    }
}

private val ForecastUiState.isLoading: Boolean
    get() = this is ForecastLoadingUiState || this is ForecastReadyUiState && isRefreshing

private val PhoneInPortrait = WindowLayout(hasNavigationRail = false, isShort = false, arrangement = null)

@Composable
fun ForecastScreen(
    uiState: ForecastUiState,
    onDateSelected: (String) -> Unit,
    onForecastModeSelected: (ForecastMode) -> Unit = {},
    onForecastViewportTopChanged: (Float) -> Unit = {},
    stuveZoom: StuveAltitudeZoom = rememberStuveAltitudeZoom(),
    onStuveHourChanged: (Int) -> Unit = {},
    onSaveFavorite: (String) -> Unit = {},
    onDeleteFavorite: () -> Unit = {},
    onFavoriteSelected: (SavedPlace) -> Unit = {},
    onShareLink: () -> Unit = {},
    onRetryLoad: () -> Unit = {},
    onModelSelected: (ForecastModel) -> Unit = {},
    onOpenMap: () -> Unit,
    mapLoader: RestingMapLoader = rememberRestingMapLoader(),
    initiallyExpandedMap: Boolean = false,
    onMapExpandedChanged: (Boolean) -> Unit = {},
    layout: WindowLayout = PhoneInPortrait,
    onClose: (() -> Unit)? = null,
    /** The map stands beside the forecast as a pane of its own. */
    isBesideMap: Boolean = onClose != null,
    modifier: Modifier = Modifier,
    /** The list of places that the place name opens; without it the name opens the place dialog. */
    placesOverview: ForecastPlacesOverview? = null,
    onPlacesShown: (Boolean) -> Unit = {},
    onPlaceDaySelected: (SavedPlace, String) -> Unit = { _, _ -> },
    onLoadPlaceForecast: (SavedPlace) -> Unit = {},
    onRenameFavorite: (SavedPlace, String) -> Unit = { _, _ -> },
    onDeleteFavoritePlace: (SavedPlace) -> Unit = {},
    onSharePlaceLink: (SavedPlace) -> Unit = {},
    terrainMessages: TerrainMessages = remember { TerrainMessages() },
    showTerrainMessage: suspend () -> Unit = {},
) {
    val screenStrings = forecastScreenStrings()
    CompositionLocalProvider(LocalForecastFoehnStrings provides screenStrings.foehn) {
        ForecastScaffold(
            uiState = uiState,
            strings = screenStrings,
            actions = ForecastScreenActions(
                onDateSelected = onDateSelected,
                onModeSelected = onForecastModeSelected,
                onVisibleTopAltitudeChanged = onForecastViewportTopChanged,
                onStuveHourChanged = onStuveHourChanged,
                onSaveFavorite = onSaveFavorite,
                onDeleteFavorite = onDeleteFavorite,
                onFavoriteSelected = onFavoriteSelected,
                onShareLink = onShareLink,
                onRefresh = onRetryLoad,
                onModelSelected = onModelSelected,
                onOpenMap = onOpenMap.takeUnless { layout.hasNavigationRail },
                onClose = onClose,
                onPlacesShown = onPlacesShown,
                onPlaceDaySelected = onPlaceDaySelected,
                onLoadPlaceForecast = onLoadPlaceForecast,
                onRenameFavorite = onRenameFavorite,
                onDeleteFavoritePlace = onDeleteFavoritePlace,
                onSharePlaceLink = onSharePlaceLink,
                terrainMessages = terrainMessages,
                showTerrainMessage = showTerrainMessage,
            ),
            platform = AndroidForecastScreenPlatform,
            stuveZoom = stuveZoom,
            // Beside the rail the map is a pane of its own.
            mapPanel = if (layout.hasNavigationRail) {
                null
            } else {
                { onHeightChanged, chartTakesBack ->
                    ForecastMapPanel(
                        currentPlace = uiState.selectedPlace,
                        favoritePlaces = uiState.favoritePlaces,
                        mapLayer = uiState.mapLayer,
                        loader = mapLoader,
                        initiallyExpanded = initiallyExpandedMap,
                        onExpandedChanged = onMapExpandedChanged,
                        onPanelHeightChanged = onHeightChanged,
                        chartTakesBack = chartTakesBack,
                        modifier = Modifier.fillMaxSize().testTag(ForecastTestTags.MAP_PANEL),
                    )
                }
            },
            controls = layout.forecastControls(VisiblePanes(forecast = true, map = isBesideMap)),
            modifier = modifier,
            placesOverview = placesOverview,
            shareFavoritesDialog = { onDismiss ->
                AndroidShareFavoritesDialog(favorites = uiState.favoritePlaces, onDismiss = onDismiss)
            },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ForecastScreenPreview() {
    CloudbasePredictorTheme {
        ForecastScreen(
            uiState = PreviewData.forecastReadyUiState,
            onDateSelected = {},
            onOpenMap = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ForecastScreenLoadingPreview() {
    CloudbasePredictorTheme {
        ForecastScreen(
            uiState = PreviewData.forecastLoadingUiState,
            onDateSelected = {},
            onOpenMap = {},
        )
    }
}

@Preview(
    name = "Forecast Loading Dark",
    showBackground = true,
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun ForecastScreenLoadingDarkPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        ForecastScreen(
            uiState = PreviewData.forecastLoadingUiState,
            onDateSelected = {},
            onOpenMap = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ForecastScreenErrorPreview() {
    CloudbasePredictorTheme {
        ForecastScreen(
            uiState = PreviewData.forecastErrorUiState,
            onDateSelected = {},
            onOpenMap = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ForecastScreenCloudPreview() {
    CloudbasePredictorTheme {
        ForecastScreen(
            uiState = PreviewData.forecastUiStateForMode(ForecastMode.CLOUD),
            onDateSelected = {},
            onOpenMap = {},
        )
    }
}

@Preview(showBackground = true)
@Suppress("FunctionNaming")
@Composable
private fun ForecastScreenOutdatedPreview() {
    CloudbasePredictorTheme {
        ForecastScreen(
            uiState = PreviewData.forecastOutdatedUiState,
            onDateSelected = {},
            onOpenMap = {},
        )
    }
}
