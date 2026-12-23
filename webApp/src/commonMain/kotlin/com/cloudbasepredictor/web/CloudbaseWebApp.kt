@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.WbCloudy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.about.WebAboutDestination
import com.cloudbasepredictor.web.favorites.FavoritesStorageNoticeDialog
import com.cloudbasepredictor.web.favorites.WebFavoritesDialog
import com.cloudbasepredictor.web.forecast.resolveWebForecastPlace
import com.cloudbasepredictor.web.forecast.WebForecastDestination
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.i18n.webStringsFor
import com.cloudbasepredictor.web.map.WebMapDestination
import com.cloudbasepredictor.web.preferences.WebPreferencesState
import com.cloudbasepredictor.web.preview.WebDestinationPreviewData
import com.cloudbasepredictor.web.settings.WebSettingsDestination
import com.cloudbasepredictor.web.presentation.LocalNavigationRail
import com.cloudbasepredictor.web.presentation.LocalPhoneLandscape
import com.cloudbasepredictor.web.presentation.isPhoneLandscape
import com.cloudbasepredictor.web.presentation.usesNavigationRail
import kotlinx.coroutines.launch
import androidx.compose.ui.tooling.preview.Preview

/** [onBack] leaves a page that has a Back button; it gets the page to show when there is none to go back to. */
@Suppress("LongMethod")
@Composable
fun CloudbaseWebApp(
    environment: WebAppEnvironment,
    routeState: WebRouteState,
    onNavigate: (WebRouteState) -> Unit,
    onBack: (parent: WebRouteState) -> Unit,
    modifier: Modifier = Modifier,
) {
    val preferences by environment.preferences.state.collectAsState()
    val favoritePlaces by environment.favoritePlaceStore
        .observeAll()
        .collectAsState(initial = emptyList())
    val storageNotice = environment.favoritesStorageNotice
    val openStorageNotice by storageNotice.openNotice.collectAsState()
    val scope = rememberCoroutineScope()
    val saveFavorite: (SavedPlace) -> Unit = { place ->
        scope.launch {
            environment.favoritePlaceStore.upsert(place)
            storageNotice.onFavoriteSaved(isDurable = environment.favoritePlaceStore.isDurable)
        }
    }
    val deleteFavorite: (SavedPlace) -> Unit = { place ->
        scope.launch {
            environment.favoritePlaceStore.delete(place.id)
            storageNotice.onFavoriteDeleted(isDurable = environment.favoritePlaceStore.isDurable)
        }
    }
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (preferences.themePreference) {
        ThemePreference.AUTO -> systemDark
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }
    val overlayState = remember { WebOverlayState() }
    var showFavorites by remember { mutableStateOf(false) }
    var autoOpenHandled by remember { mutableStateOf(false) }

    // Auto-open the favorites dialog on the map when the user opted in and has at least two saved
    // locations, once per app load — matching the Android app's startup behavior.
    LaunchedEffect(favoritePlaces, routeState.destination, preferences.startWithFavorites) {
        val shouldAutoOpen = routeState.destination == WebDestination.Map &&
            preferences.startWithFavorites &&
            favoritePlaces.size >= AUTO_OPEN_FAVORITE_THRESHOLD
        if (!autoOpenHandled && shouldAutoOpen) {
            autoOpenHandled = true
            showFavorites = true
        }
    }

    val strings = webStringsFor(preferences.language.resolve(environment.systemLanguageTag))
    CloudbasePredictorTheme(darkTheme = darkTheme) {
        CompositionLocalProvider(
            LocalWebStrings provides strings,
            LocalWebOverlayState provides overlayState,
        ) {
        Surface(modifier = modifier.fillMaxSize()) {
            ResponsiveWebScaffold(
                selectedDestination = routeState.destination,
                onDestinationSelected = { destination ->
                    onNavigate(routeState.copy(destination = destination))
                },
                onFavoriteLocationsClick = { showFavorites = true },
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    DestinationContent(
                        environment = environment,
                        routeState = routeState,
                        preferences = preferences,
                        favoritePlaces = favoritePlaces,
                        onNavigate = onNavigate,
                        onBack = onBack,
                        onSaveFavorite = { location, name ->
                            // Near a favorite this renames it instead of adding a second one beside it.
                            val place = location.resolveWebForecastPlace(favoritePlaces)
                            saveFavorite(place.copy(name = name, isFavorite = true))
                            // The route carries the name into the address bar and the shared link.
                            onNavigate(routeState.copy(location = location.copy(name = name)))
                        },
                        onDeleteFavorite = { location ->
                            deleteFavorite(location.resolveWebForecastPlace(favoritePlaces))
                        },
                        onShareRequested = { date -> copyWebShareUrl(routeState.copy(selectedDate = date)) },
                        onFavoriteLocationsClick = { showFavorites = true },
                        onAddFavorite = saveFavorite,
                    )

                    // The list of favorites can open by itself after a save; it waits for the notice.
                    val storageNoticeToShow = openStorageNotice
                    if (storageNoticeToShow != null) {
                        FavoritesStorageNoticeDialog(
                            notice = storageNoticeToShow,
                            offersAndroidApp = storageNotice.offersAndroidApp,
                            onDismiss = storageNotice::dismiss,
                        )
                    } else if (showFavorites) {
                        WebFavoritesDialog(
                            savedPlaces = favoritePlaces,
                            onPlaceSelected = { place ->
                                showFavorites = false
                                onNavigate(
                                    routeState.copy(
                                        destination = WebDestination.Forecast,
                                        location = place.toLocation(),
                                    ),
                                )
                            },
                            onPlaceDeleted = deleteFavorite,
                            onDismiss = { showFavorites = false },
                        )
                    }
                }
            }
        }
        }
    }
}

/** The rail where the screen is wide enough; a phone in portrait gets the whole screen for the content. */
@Composable
private fun ResponsiveWebScaffold(
    selectedDestination: WebDestination,
    onDestinationSelected: (WebDestination) -> Unit,
    onFavoriteLocationsClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isPhoneLandscape = isPhoneLandscape(maxWidth.value, maxHeight.value)
        val usesRail = usesNavigationRail(maxWidth.value, isPhoneLandscape)
        // One arrangement for both layouts: turning the phone must not close a dialog or reload the forecast.
        CompositionLocalProvider(
            LocalPhoneLandscape provides isPhoneLandscape,
            LocalNavigationRail provides usesRail,
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (usesRail) {
                    WebNavigationRail(
                        selectedDestination = selectedDestination,
                        onDestinationSelected = onDestinationSelected,
                        onFavoriteLocationsClick = onFavoriteLocationsClick,
                    )
                }
                Box(modifier = Modifier.weight(1f)) { content() }
            }
        }
    }
}

@Composable
private fun WebNavigationRail(
    selectedDestination: WebDestination,
    onDestinationSelected: (WebDestination) -> Unit,
    onFavoriteLocationsClick: () -> Unit,
) {
    val strings = LocalWebStrings.current
    NavigationRail(modifier = Modifier.fillMaxHeight(), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        // With the browser's own bars a phone can be too short even for this, so the rail scrolls.
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            WebNavigationRailItem(
                icon = Icons.Outlined.Star,
                label = strings.navFavorites,
                selected = false,
                onClick = onFavoriteLocationsClick,
            )
            WebNavigationRailItem(
                icon = Icons.Outlined.Map,
                label = strings.navMap,
                selected = selectedDestination == WebDestination.Map,
                onClick = { onDestinationSelected(WebDestination.Map) },
            )
            WebNavigationRailItem(
                icon = Icons.Outlined.WbCloudy,
                label = strings.navForecast,
                selected = selectedDestination == WebDestination.Forecast,
                onClick = { onDestinationSelected(WebDestination.Forecast) },
            )
            WebNavigationRailItem(
                icon = Icons.Outlined.Settings,
                label = strings.navSettings,
                // About is a part of the settings.
                selected = selectedDestination == WebDestination.Settings ||
                    selectedDestination == WebDestination.About,
                onClick = { onDestinationSelected(WebDestination.Settings) },
            )
        }
    }
}

@Composable
private fun WebNavigationRailItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    NavigationRailItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(imageVector = icon, contentDescription = null) },
        label = { Text(label) },
        colors = NavigationRailItemDefaults.colors(selectedTextColor = MaterialTheme.colorScheme.onSurface),
        alwaysShowLabel = true,
    )
}

@Suppress("LongMethod", "LongParameterList")
@Composable
private fun DestinationContent(
    environment: WebAppEnvironment,
    routeState: WebRouteState,
    preferences: WebPreferencesState,
    favoritePlaces: List<SavedPlace>,
    onNavigate: (WebRouteState) -> Unit,
    onBack: (parent: WebRouteState) -> Unit,
    onSaveFavorite: (PlaceLocation, String) -> Unit,
    onDeleteFavorite: (PlaceLocation) -> Unit,
    onShareRequested: (date: String?) -> Unit,
    onFavoriteLocationsClick: () -> Unit,
    onAddFavorite: (SavedPlace) -> Unit,
) {
    val hasRail = LocalNavigationRail.current
    val open = { destination: WebDestination -> onNavigate(routeState.copy(destination = destination)) }
    val backTo = { destination: WebDestination -> onBack(routeState.copy(destination = destination)) }
    when (routeState.destination) {
        WebDestination.Forecast -> WebForecastDestination(
            routeState = routeState,
            repository = environment.forecastRepository,
            preferences = preferences,
            favoritePlaces = favoritePlaces,
            onRouteChanged = onNavigate,
            onForecastModelSelected = environment.preferences::selectForecastModel,
            onSaveFavorite = onSaveFavorite,
            onDeleteFavorite = onDeleteFavorite,
            onShareRequested = onShareRequested,
            onFavoriteLocationsClick = onFavoriteLocationsClick,
            initialTopAltitudeKm = environment.chartViewportStore.readTopAltitudeKm(),
            onTopAltitudeChanged = environment.chartViewportStore::writeTopAltitudeKm,
        )
        WebDestination.Map -> WebMapDestination(
            routeState = routeState,
            preferences = preferences,
            favoritePlaces = favoritePlaces,
            savedCamera = environment.mapCameraStore.read(),
            launchSiteRepository = environment.launchSiteRepository,
            onMapLayerSelected = environment.preferences::selectMapLayer,
            onCameraChanged = environment.mapCameraStore::write,
            onAddFavorite = onAddFavorite,
            onLocationConfirmed = { location ->
                onNavigate(
                    routeState.copy(
                        destination = WebDestination.Forecast,
                        location = location,
                    ),
                )
            },
            onFavoritesClick = onFavoriteLocationsClick,
            onSettingsClick = { open(WebDestination.Settings) },
            modifier = Modifier.fillMaxSize(),
        )
        WebDestination.Settings -> WebSettingsDestination(
            state = preferences,
            onUnitPresetSelected = environment.preferences::selectUnitPreset,
            onThemePreferenceSelected = environment.preferences::selectTheme,
            onMapLayerSelected = environment.preferences::selectMapLayer,
            onStartWithFavoritesChanged = environment.preferences::setStartWithFavorites,
            onForecastModelSelected = { model ->
                environment.preferences.selectForecastModel(model)
                onNavigate(routeState.copy(model = model, dayIndex = 0, selectedDate = null))
            },
            onShowLaunchSitesChanged = environment.preferences::setShowLaunchSites,
            onLanguageSelected = environment.preferences::selectLanguage,
            onOpenAbout = { open(WebDestination.About) },
            onBack = { backTo(WebDestination.Map) }.takeUnless { hasRail },
        )
        WebDestination.About -> WebAboutDestination(onBack = { backTo(WebDestination.Settings) })
    }
}

private fun SavedPlace.toLocation(): PlaceLocation {
    return PlaceLocation(latitude = latitude, longitude = longitude, name = name)
}

private const val AUTO_OPEN_FAVORITE_THRESHOLD = 2

@Preview(name = "Web about shell content", showBackground = true, widthDp = 1024, heightDp = 760)
@Composable
private fun CloudbaseWebAppPreview() {
    CloudbasePredictorTheme {
        WebFavoritesDialog(
            savedPlaces = WebDestinationPreviewData.favoritePlaces,
            onPlaceSelected = {},
            onPlaceDeleted = {},
            onDismiss = {},
        )
    }
}
