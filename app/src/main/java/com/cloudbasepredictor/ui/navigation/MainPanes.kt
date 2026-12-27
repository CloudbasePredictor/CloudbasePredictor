@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.components.rememberRestingMapLoader
import com.cloudbasepredictor.ui.panes.ClosedMapEffect
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import com.cloudbasepredictor.ui.panes.ForecastMapPanes
import com.cloudbasepredictor.ui.panes.MainNavigationItem
import com.cloudbasepredictor.ui.panes.MainNavigationRail
import com.cloudbasepredictor.ui.panes.PaneArrangement
import com.cloudbasepredictor.ui.panes.PaneBorder
import com.cloudbasepredictor.ui.panes.RestingMapLoader
import com.cloudbasepredictor.ui.panes.VisiblePanes
import com.cloudbasepredictor.ui.screens.forecast.ForecastCloseButton
import com.cloudbasepredictor.ui.screens.map.MapPane
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** The rail where the window is wide enough; a phone in portrait gets the whole screen for the content. */
@Composable
internal fun RailAndContent(
    navigator: PaneNavigator,
    onFavoritesClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val hasRail = navigator.layout.hasNavigationRail
    val sides = if (hasRail) {
        Modifier
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
    } else {
        Modifier
    }
    Row(modifier = modifier.then(sides)) {
        if (hasRail) {
            MainNavigationRail(
                label = mainNavigationLabels(),
                selected = navigator.selectedItems,
                onClick = { item ->
                    when (item) {
                        MainNavigationItem.FAVORITES -> onFavoritesClick()
                        MainNavigationItem.MAP -> navigator.openMap()
                        MainNavigationItem.FORECAST -> navigator.openForecast()
                        MainNavigationItem.SETTINGS -> navigator.openSettings()
                    }
                },
            )
        }
        Surface(modifier = Modifier.weight(1f)) { Box(content = content) }
    }
}

@Composable
private fun mainNavigationLabels(): (MainNavigationItem) -> String {
    val favorites = stringResource(R.string.cd_favorites)
    val map = stringResource(R.string.settings_map)
    val forecast = stringResource(R.string.title_forecast)
    val settings = stringResource(R.string.cd_settings)
    return { item ->
        when (item) {
            MainNavigationItem.FAVORITES -> favorites
            MainNavigationItem.MAP -> map
            MainNavigationItem.FORECAST -> forecast
            MainNavigationItem.SETTINGS -> settings
        }
    }
}

/**
 * The map and the forecast of the back stack together, while neither the settings nor About covers them.
 * Where they do not fit together, the map alone, behind its page: so the map view stays in the window
 * when that changes. A map view that leaves the window loses its renderer, and MapLibre 12 crashes when
 * it is tapped before it has the next one (https://github.com/maplibre/maplibre-native/issues/4549).
 *
 * [isMapPageShown]: the page of the map is on the screen, also while a transition brings or takes it.
 */
@Composable
internal fun MapAndPanes(
    navigator: PaneNavigator,
    forecasts: ForecastPages,
    mapLoader: RestingMapLoader,
    map: @Composable (MapPane?) -> Unit,
    isMapPageShown: Boolean,
) {
    val arrangement = navigator.layout.arrangement
    val mapEntry = navigator.mapEntry ?: return
    // With the lifecycle of its page the map stops before it leaves the screen; the pane has no page of its own.
    val mapLifecycle = if (arrangement == null) mapEntry else LocalLifecycleOwner.current
    val savedMap = rememberSaveableStateHolder()
    // The transitions between the pages are those of the back stack.
    if (arrangement == null && !navigator.isMapOnTop && !isMapPageShown) return
    AnimatedVisibility(
        visible = arrangement == null || navigator.isPanePageOnTop,
        enter = fadeIn(tween(PANES_FADE_MILLIS)),
        exit = fadeOut(tween(PANES_FADE_MILLIS)),
    ) {
        val visible = if (arrangement == null) MapAlone else navigator.visiblePanes
        // Back brings a closed forecast back before it leaves it. This stands before the NavHost, but it is
        // composed after it, once the back stack is there, so it is registered later and gets Back first.
        BackHandler(enabled = navigator.isForecastOnTop && arrangement != null && !visible.forecast) {
            navigator.openForecast()
        }
        val isStacked = arrangement?.isSideBySide == false && visible.areBoth
        ForecastMapPanes(
            arrangement = arrangement,
            visible = visible,
            border = PaneBorder(
                label = stringResource(R.string.cd_resize_panes),
                share = arrangement?.let(navigator.panes::share) ?: 0f,
                onShareChanged = { share -> arrangement?.let { navigator.panes.setShare(it, share) } },
            ),
            forecast = {
                Box(Modifier.withoutInsets(WindowInsetsSides.Bottom, isStacked)) {
                    val canClose = navigator.canClose(MainNavigationItem.FORECAST)
                    ForecastPane(navigator, forecasts, mapLoader, canClose)
                }
            },
            map = {
                Box(Modifier.withoutInsets(WindowInsetsSides.Top, isStacked)) {
                    CompositionLocalProvider(
                        LocalViewModelStoreOwner provides mapEntry,
                        LocalLifecycleOwner provides mapLifecycle,
                    ) {
                        savedMap.SaveableStateProvider(mapEntry.id) {
                            map(arrangement?.let { navigator.mapPane(it, mapLoader) })
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * For the map pane and for the map panel of the forecast, which a turn of the phone swaps: a stop of one also loads
 * without it, until the forecast leaves the screen.
 */
@Composable
internal fun rememberForecastMapLoader(navigator: PaneNavigator, loads: ForecastMapLoads): RestingMapLoader {
    val isPane = navigator.layout.arrangement != null
    val isForecastShown = if (isPane) {
        navigator.isPanePageOnTop && navigator.visiblePanes.forecast
    } else {
        navigator.isForecastOnTop
    }
    val place = navigator.place.takeIf { isForecastShown }
    val loader = rememberRestingMapLoader(
        loads = loads,
        forecastKey = place == null,
        onLoad = { navigator.forecastEntry?.moveForecastTo(PlaceLocation(it.latitude, it.longitude)) },
    )
    ClosedMapEffect(
        loader = loader,
        openings = loads.openings,
        place = place?.let { ForecastMapLocation(it.latitude, it.longitude) },
        // Without the rail the panel is there, also closed, and listens itself.
        isMapShown = isPane && navigator.visiblePanes.map || !navigator.layout.hasNavigationRail,
    )
    return loader
}

private fun PaneNavigator.mapPane(arrangement: PaneArrangement, loader: RestingMapLoader) = MapPane(
    place = place,
    isForecastOpen = visiblePanes.forecast,
    isBelowForecast = visiblePanes.areBoth && !arrangement.isSideBySide,
    onClose = ::closeMap.takeIf { canClose(MainNavigationItem.MAP) },
    loader = loader,
)

/** That edge of the window belongs to the other pane. */
private fun Modifier.withoutInsets(side: WindowInsetsSides, isInner: Boolean): Modifier = composed {
    if (isInner) consumeWindowInsets(WindowInsets.safeDrawing.only(side)) else this
}

@Composable
private fun ForecastPane(
    navigator: PaneNavigator,
    forecasts: ForecastPages,
    mapLoader: RestingMapLoader,
    canClose: Boolean,
) {
    val entry = navigator.forecastEntry
    val place = navigator.place
    if (entry == null || place == null) {
        ForecastWithoutPlace(
            onOpenMap = navigator::openMap.takeUnless { navigator.visiblePanes.map },
            onClose = navigator::closeForecast.takeIf { canClose },
        )
        return
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides entry) {
        forecasts.Page(
            entry,
            ForecastDestinationState(
                placeLocation = place,
                onOpenMap = navigator::openMap,
                onPlaceLocationChanged = navigator::openForecast,
                mapLoader = mapLoader,
                layout = navigator.layout,
                onClose = navigator::closeForecast.takeIf { canClose },
                isBesideMap = navigator.visiblePanes.areBoth,
                requestedDate = entry.requestedForecastDate(),
                onRequestedDateShown = entry::forecastDateShown,
            ),
        )
    }
}

/** Stands beside the map until the user has chosen a place there. */
@Composable
private fun ForecastWithoutPlace(onOpenMap: (() -> Unit)?, onClose: (() -> Unit)?) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                Text(text = stringResource(R.string.forecast_choose_location), textAlign = TextAlign.Center)
                if (onOpenMap != null) {
                    Button(onClick = onOpenMap) { Text(text = stringResource(R.string.cd_open_map)) }
                }
            }
            if (onClose != null) {
                ForecastCloseButton(
                    label = stringResource(R.string.cd_close_forecast),
                    onClick = onClose,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                        .padding(4.dp),
                )
            }
        }
    }
}

private const val PANES_FADE_MILLIS = 300
private val MapAlone = VisiblePanes(forecast = false, map = true)

@Preview(showBackground = true, widthDp = 480, heightDp = 480)
@Composable
private fun ForecastWithoutPlacePreview() {
    CloudbasePredictorTheme { ForecastWithoutPlace(onOpenMap = null, onClose = {}) }
}
