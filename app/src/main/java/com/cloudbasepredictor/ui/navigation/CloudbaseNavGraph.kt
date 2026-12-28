@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.navigation

import android.widget.Toast
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import com.cloudbasepredictor.ui.panes.PanePreferences
import com.cloudbasepredictor.ui.panes.RestingMapLoader
import com.cloudbasepredictor.ui.panes.WindowLayout
import com.cloudbasepredictor.ui.screens.about.AboutRoute
import com.cloudbasepredictor.ui.screens.forecast.ForecastRoute
import com.cloudbasepredictor.ui.screens.map.FavoritesDialogsRoute
import com.cloudbasepredictor.ui.screens.map.FavoritesDialogsState
import com.cloudbasepredictor.ui.screens.map.MapPane
import com.cloudbasepredictor.ui.screens.map.MapRoute
import com.cloudbasepredictor.ui.screens.map.SharedPlaceNavigation
import com.cloudbasepredictor.ui.screens.map.rememberFavoritesDialogsState
import com.cloudbasepredictor.ui.screens.settings.SettingsRoute
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import timber.log.Timber

private const val NAV_ANIM_DURATION = 300

/** What the map page or pane shows and leads to. */
class MapDestinationState internal constructor(
    val onOpenForecast: (PlaceLocation) -> Unit,
    val onOpenSettings: () -> Unit,
    val onFavoritesClick: () -> Unit,
    val hasNavigationRail: Boolean,
    /** Null where the map has the page to itself. */
    val pane: MapPane?,
    /** The place that the map is asked to go to and select, until [onPlaceShown]. */
    val placeToShow: PlaceLocation? = null,
    val onPlaceShown: () -> Unit = {},
)

/** What the forecast page or pane shows and leads to. */
class ForecastDestinationState internal constructor(
    val placeLocation: PlaceLocation,
    val onOpenMap: () -> Unit,
    /** Opens another place. */
    val onPlaceLocationChanged: (PlaceLocation) -> Unit,
    /** Moves the forecast that is open, with the map beside or under it. */
    val mapLoader: RestingMapLoader,
    val layout: WindowLayout,
    /** Closes the forecast; null where it is the page or the only pane. */
    val onClose: (() -> Unit)?,
    val isBesideMap: Boolean = false,
    /** The day (yyyy-MM-dd) that the forecast is asked to show, until [onRequestedDateShown]. */
    val requestedDate: String? = null,
    val onRequestedDateShown: () -> Unit = {},
)

/** The favorites over the pages. */
class FavoritesDialogsDestinationState internal constructor(
    val dialogs: FavoritesDialogsState,
    /** Opens the forecast of a place, on a day (yyyy-MM-dd) when there is one. */
    val onOpenForecast: (PlaceLocation, String?) -> Unit,
    val opensAddedFavorite: Boolean,
    /** Whether the map is the page on top: no forecast, settings or About over it. */
    val isMapOnTop: Boolean,
    /** The id of the back stack entry on top. */
    val topEntryId: String?,
    /** Opens a forecast over the page on top for Back; gives the id of the entry under it. */
    val onOpenForecastOnce: (PlaceLocation) -> String?,
)

@Composable
fun CloudbaseNavGraph(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    panePreferences: PanePreferences = remember { PanePreferences(InMemoryKeyValueStorage()) },
    forecastMapLoads: ForecastMapLoads = remember { ForecastMapLoads() },
    mapDestination: @Composable (MapDestinationState) -> Unit = { state ->
        MapRoute(
            onOpenForecast = state.onOpenForecast,
            onOpenSettings = state.onOpenSettings,
            onFavoritesClick = state.onFavoritesClick,
            hasNavigationRail = state.hasNavigationRail,
            pane = state.pane,
            placeToShow = state.placeToShow,
            onPlaceShown = state.onPlaceShown,
        )
    },
    forecastDestination: @Composable (ForecastDestinationState) -> Unit = { state ->
        ForecastRoute(
            placeLocation = state.placeLocation,
            onOpenMap = state.onOpenMap,
            onPlaceLocationChanged = state.onPlaceLocationChanged,
            layout = state.layout,
            onClose = state.onClose,
            isBesideMap = state.isBesideMap,
            requestedDate = state.requestedDate,
            onRequestedDateShown = state.onRequestedDateShown,
            mapLoader = state.mapLoader,
        )
    },
    favoritesDialogs: @Composable (FavoritesDialogsDestinationState) -> Unit = { state ->
        FavoritesDialogsRoute(
            state = state.dialogs,
            onOpenForecast = state.onOpenForecast,
            opensAddedFavorite = state.opensAddedFavorite,
            navigation = SharedPlaceNavigation(state.isMapOnTop, state.topEntryId, state.onOpenForecastOnce),
        )
    },
) {
    val navigator = rememberPaneNavigator(navController, panePreferences, forecastMapLoads::placeOpened)
    val layout = navigator.layout
    val dialogs = rememberFavoritesDialogsState()
    LaunchedEffect(navigator.isAtStart) { if (!navigator.isAtStart) dialogs.endStart() }
    val forecasts = rememberForecastPages(forecastDestination)
    val mapLoader = rememberForecastMapLoader(navigator, forecastMapLoads)
    var isMapPageShown by remember { mutableStateOf(false) }

    RailAndContent(navigator, onFavoritesClick = dialogs::open, modifier = modifier) {
        MapAndPanes(
            navigator = navigator,
            forecasts = forecasts,
            mapLoader = mapLoader,
            map = { pane ->
                mapDestination(
                    MapDestinationState(
                        onOpenForecast = navigator::openForecast,
                        onOpenSettings = navigator::openSettings,
                        onFavoritesClick = dialogs::open,
                        hasNavigationRail = layout.hasNavigationRail,
                        pane = pane,
                        placeToShow = navigator.mapEntry?.placeToShowOnMap(),
                        onPlaceShown = { navigator.mapEntry?.placeOnMapShown() },
                    ),
                )
            },
            isMapPageShown = isMapPageShown,
        )
        PageNavHost(navController, navigator, forecasts, mapLoader, onMapPageShown = { isMapPageShown = it })
    }
    navigator.mapEntry?.let { entry ->
        CompositionLocalProvider(LocalViewModelStoreOwner provides entry) {
            favoritesDialogs(
                FavoritesDialogsDestinationState(
                    dialogs = dialogs,
                    onOpenForecast = navigator::openForecast,
                    opensAddedFavorite = layout.hasNavigationRail,
                    // Also the map alone in a window with panes, as after closing the forecast pane.
                    isMapOnTop = navigator.isAtStart ||
                        navigator.hasPanes && navigator.isPanePageOnTop && !navigator.visiblePanes.forecast,
                    topEntryId = navigator.topEntryId,
                    onOpenForecastOnce = navigator::openForecastOnce,
                ),
            )
        }
    }
}

/**
 * The pages as they are in the back stack, in front of [MapAndPanes]. The page of the map is only a window
 * to the map there; the forecast is left to the panes where both fit.
 */
@Suppress("LongMethod")
@Composable
private fun PageNavHost(
    navController: NavHostController,
    currentNavigator: PaneNavigator,
    forecasts: ForecastPages,
    mapLoader: RestingMapLoader,
    onMapPageShown: (Boolean) -> Unit,
) {
    // Behind a state: the graph must not be built again for every new navigator.
    val navigator by rememberUpdatedState(currentNavigator)
    NavHost(
        navController = navController,
        startDestination = TopLevelDestination.Map.route,
        modifier = Modifier.fillMaxSize(),
    ) {
        composable(route = TopLevelDestination.Map.route) {
            DisposableEffect(Unit) {
                onMapPageShown(true)
                onDispose { onMapPageShown(false) }
            }
        }
        composable(
            route = TopLevelDestination.Forecast.route,
            arguments = listOf(
                navArgument(TopLevelDestination.FORECAST_PLACE_LOCATION_ARGUMENT) {
                    type = NavType.StringType
                },
                navArgument(TopLevelDestination.FORECAST_PLACE_NAME_ARGUMENT) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument(TopLevelDestination.FORECAST_DATE_ARGUMENT) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
            enterTransition = {
                if (initialState.destination.route == TopLevelDestination.Forecast.route) {
                    EnterTransition.None
                } else {
                    fadeIn(animationSpec = tween(NAV_ANIM_DURATION))
                }
            },
            exitTransition = {
                if (targetState.destination.route == TopLevelDestination.Forecast.route) {
                    ExitTransition.None
                } else {
                    fadeOut(animationSpec = tween(NAV_ANIM_DURATION))
                }
            },
        ) { backStackEntry ->
            val placeLocation = backStackEntry.forecastLocation()
            if (placeLocation == null) {
                InvalidForecastDestination(
                    reason = "Invalid forecast placeLocation route argument: ${
                        backStackEntry.arguments?.getString(TopLevelDestination.FORECAST_PLACE_LOCATION_ARGUMENT)
                    }",
                    onOpenCleanMap = { navController.openCleanMapDestination() },
                )
            } else if (!navigator.hasPanes) {
                forecasts.Page(
                    backStackEntry,
                    ForecastDestinationState(
                        placeLocation = placeLocation,
                        onOpenMap = navigator::openMap,
                        onPlaceLocationChanged = navigator::openForecast,
                        mapLoader = mapLoader,
                        layout = navigator.layout,
                        onClose = null,
                        requestedDate = backStackEntry.requestedForecastDate(),
                        onRequestedDateShown = backStackEntry::forecastDateShown,
                    ),
                )
            }
        }
        composable(
            route = TopLevelDestination.LEGACY_FORECAST_ROUTE,
            enterTransition = { fadeIn(animationSpec = tween(NAV_ANIM_DURATION)) },
            exitTransition = { fadeOut(animationSpec = tween(NAV_ANIM_DURATION)) },
        ) {
            InvalidForecastDestination(
                reason = "Legacy forecast route restored without placeLocation",
                onOpenCleanMap = { navController.openCleanMapDestination() },
            )
        }
        composable(
            route = TopLevelDestination.Settings.route,
            enterTransition = { fadeIn(animationSpec = tween(NAV_ANIM_DURATION)) },
            exitTransition = { fadeOut(animationSpec = tween(NAV_ANIM_DURATION)) },
        ) {
            SettingsRoute(
                onBack = { navController.popBackStack(); Unit }.takeUnless { navigator.layout.hasNavigationRail },
                onOpenAbout = {
                    navController.navigate(TopLevelDestination.About.route) {
                        launchSingleTop = true
                    }
                },
            )
        }
        composable(
            route = TopLevelDestination.About.route,
            enterTransition = { fadeIn(animationSpec = tween(NAV_ANIM_DURATION)) },
            exitTransition = { fadeOut(animationSpec = tween(NAV_ANIM_DURATION)) },
        ) {
            AboutRoute(
                onBack = { navController.popBackStack() },
            )
        }
    }
}

@Composable
private fun InvalidForecastDestination(
    reason: String,
    onOpenCleanMap: () -> Unit,
) {
    val context = LocalContext.current
    val message = stringResource(R.string.forecast_location_restore_failed)

    LaunchedEffect(reason) {
        Timber.w("Resetting invalid forecast destination. %s", reason)
        Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
        onOpenCleanMap()
    }
}

@Preview(showBackground = true)
@Composable
private fun CloudbaseNavGraphPreview() {
    CloudbasePredictorTheme {
        val navController = rememberNavController()
        CloudbaseNavGraph(
            navController = navController,
            mapDestination = {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "Map destination preview")
                }
            },
            forecastDestination = {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "Forecast destination preview")
                }
            },
            favoritesDialogs = {},
        )
    }
}
