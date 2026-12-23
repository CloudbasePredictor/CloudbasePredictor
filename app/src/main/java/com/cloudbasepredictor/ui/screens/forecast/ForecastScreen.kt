package com.cloudbasepredictor.ui.screens.forecast

import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlinx.coroutines.flow.collectLatest

@Composable
fun ForecastRoute(
    placeLocation: PlaceLocation,
    onOpenMap: () -> Unit,
    onPlaceLocationChanged: (PlaceLocation) -> Unit,
    viewModel: ForecastViewModel = metroViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // The active forecast location is owned here, seeded from the navigation argument.
    // Moving the in-forecast map panel updates this in place so only the forecast data
    // reloads. Routing those moves back through navigation would replace the back stack
    // entry and recreate the whole screen, collapsing the map panel and resetting the
    // camera on every update. rememberSaveable keeps the moved location across
    // configuration changes and process death.
    var forecastLocation by rememberSaveable(stateSaver = PlaceLocationSaver) {
        mutableStateOf(placeLocation)
    }

    LaunchedEffect(viewModel, forecastLocation) {
        viewModel.setPlaceLocation(forecastLocation)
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
        onStuveHourChanged = viewModel::updateStuveHour,
        onSaveFavorite = viewModel::saveFavorite,
        onDeleteFavorite = viewModel::deleteFavorite,
        onFavoriteSelected = { place ->
            onPlaceLocationChanged(PlaceLocation.fromSavedPlace(place))
        },
        onShareLink = { uiState.toForecastLink()?.let { context.startActivity(it.toShareIntent()) } },
        onRetryLoad = viewModel::retryLoad,
        onModelSelected = viewModel::selectModel,
        onOpenMap = onOpenMap,
        onMapLocationChanged = { latitude, longitude ->
            forecastLocation = PlaceLocation(
                latitude = latitude,
                longitude = longitude,
            )
        },
    )
}

private val PlaceLocationSaver: Saver<PlaceLocation, Any> = listSaver(
    save = { listOf(it.latitude, it.longitude, it.name) },
    restore = {
        PlaceLocation(
            latitude = it[0] as Double,
            longitude = it[1] as Double,
            name = it[2] as String?,
        )
    },
)

@Composable
fun ForecastScreen(
    uiState: ForecastUiState,
    onDateSelected: (String) -> Unit,
    onForecastModeSelected: (ForecastMode) -> Unit = {},
    onForecastViewportTopChanged: (Float) -> Unit = {},
    onStuveHourChanged: (Int) -> Unit = {},
    onSaveFavorite: (String) -> Unit = {},
    onDeleteFavorite: () -> Unit = {},
    onFavoriteSelected: (SavedPlace) -> Unit = {},
    onShareLink: () -> Unit = {},
    onRetryLoad: () -> Unit = {},
    onModelSelected: (ForecastModel) -> Unit = {},
    onOpenMap: () -> Unit,
    onMapLocationChanged: (Double, Double) -> Unit = { _, _ -> },
    initiallyExpandedMap: Boolean = false,
    modifier: Modifier = Modifier,
) {
    ForecastScaffold(
        uiState = uiState,
        strings = forecastScreenStrings(),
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
            onOpenMap = onOpenMap,
        ),
        platform = AndroidForecastScreenPlatform,
        mapPanel = { onHeightChanged ->
            ForecastMapPanel(
                currentPlace = uiState.selectedPlace,
                favoritePlaces = uiState.favoritePlaces,
                mapLayer = uiState.mapLayer,
                onLocationChanged = onMapLocationChanged,
                initiallyExpanded = initiallyExpandedMap,
                onPanelHeightChanged = onHeightChanged,
                modifier = Modifier.fillMaxSize().testTag(ForecastTestTags.MAP_PANEL),
            )
        },
        modifier = modifier,
    )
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
