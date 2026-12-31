@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.cloudbasepredictor.ui.screens.forecast.rememberStuveAltitudeZoom
import com.cloudbasepredictor.ui.places.FavoritesPlacesEffects
import com.cloudbasepredictor.ui.places.FavoritesPlacesState
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
import com.cloudbasepredictor.ui.preview.PlacesOverviewPreviewData
import com.cloudbasepredictor.ui.places.LocalTimeFormat
import com.cloudbasepredictor.ui.places.placesSheetDays
import com.cloudbasepredictor.ui.places.recordOpened
import com.cloudbasepredictor.ui.places.rememberFavoritesPlacesState
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.ui.panes.ClosedMapEffect
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import com.cloudbasepredictor.ui.panes.ForecastMapPanes
import com.cloudbasepredictor.ui.panes.MainNavigationItem
import com.cloudbasepredictor.ui.panes.MainNavigationRail
import com.cloudbasepredictor.ui.panes.PaneBorder
import com.cloudbasepredictor.ui.panes.RestingMapLoader
import com.cloudbasepredictor.ui.panes.windowLayout
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.about.WebAboutDestination
import com.cloudbasepredictor.web.favorites.FavoritesStorageNoticeDialog
import com.cloudbasepredictor.web.favorites.IncomingFavoritesDialog
import com.cloudbasepredictor.web.favorites.IncomingFavoritesState
import com.cloudbasepredictor.web.favorites.addShared
import com.cloudbasepredictor.web.favorites.WebFavoriteEdits
import com.cloudbasepredictor.web.favorites.WebFavoritesDialog
import com.cloudbasepredictor.web.favorites.WebShareFavoritesDialog
import com.cloudbasepredictor.web.forecast.resolveWebForecastPlace
import com.cloudbasepredictor.web.forecast.WebForecastDestination
import com.cloudbasepredictor.web.forecast.WebPlaceListActions
import com.cloudbasepredictor.web.forecast.LocalWebTimeFormat
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.i18n.resolve
import com.cloudbasepredictor.web.i18n.webStringsFor
import com.cloudbasepredictor.web.map.WebMapDestination
import com.cloudbasepredictor.web.map.WebMapPane
import com.cloudbasepredictor.web.map.WebMapPlaces
import com.cloudbasepredictor.web.map.rememberWebRestingMapLoader
import com.cloudbasepredictor.web.presentation.LocalWindowLayout
import com.cloudbasepredictor.web.preferences.WebPreferencesState
import com.cloudbasepredictor.web.preferences.collectAsWebState
import com.cloudbasepredictor.web.preview.WebDestinationPreviewData
import com.cloudbasepredictor.web.settings.WebSettingsDestination
import kotlinx.coroutines.launch
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.data.forecast.hasCurrentForecast

/**
 * [onMapMove] is [onNavigate] for a forecast that follows the map. [onBack] leaves a page that has a Back
 * button; it gets the page to show when there is none to go back to. [addressOpens] counts the pages opened by
 * the address: an edited one, Back and Forward, not what the user chooses in the app nor a forecast that follows
 * the map.
 */
@Suppress("LongMethod")
@Composable
fun CloudbaseWebApp(
    environment: WebAppEnvironment,
    routeState: WebRouteState,
    onNavigate: (WebRouteState) -> Unit,
    onMapMove: (WebRouteState) -> Unit,
    onBack: (parent: WebRouteState) -> Unit,
    modifier: Modifier = Modifier,
    addressOpens: Int = 0,
) {
    val preferences = environment.preferences.collectAsWebState()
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
    // The dialogs belong to the page they opened over: another page by the address closes them.
    var showFavorites by remember(addressOpens) { mutableStateOf(false) }
    var showShareFavorites by remember(addressOpens) { mutableStateOf(false) }
    val incoming = remember { IncomingFavoritesState(environment.incomingFavorites) }
    // A link of favorites opened the page for its places, not for the list.
    var autoOpenHandled by remember { mutableStateOf(incoming.places != null) }
    val addSharedFavorites: (List<SharedFavorite>) -> Unit = { places ->
        incoming.close()
        scope.launch {
            environment.favoritePlaceStore.addShared(places)
            storageNotice.onFavoriteSaved(isDurable = environment.favoritePlaceStore.isDurable)
        }
    }

    LaunchedEffect(routeState) { incoming.onRoute(routeState) }

    // Auto-open the favorites dialog on the map when the user opted in and has at least two saved
    // locations, once per app load — matching the Android app's startup behavior.
    LaunchedEffect(favoritePlaces, routeState.destination, preferences.startWithFavorites) {
        // The start page; in a wide window it also has room for the forecast, still without a place.
        val isAtStart = routeState.destination == WebDestination.Map ||
            routeState.destination == WebDestination.Forecast && routeState.location == null
        val shouldAutoOpen = isAtStart &&
            preferences.startWithFavorites &&
            favoritePlaces.size >= AUTO_OPEN_FAVORITE_THRESHOLD
        if (!autoOpenHandled && shouldAutoOpen) {
            autoOpenHandled = true
            showFavorites = true
        }
    }

    val language = preferences.language.resolve(environment.systemLanguageTag)
    val strings = webStringsFor(language)
    val messages = remember { SnackbarHostState() }
    val copyLink = linkCopy(scope, messages, strings)
    val mapPlaces = rememberMapPlaces(environment, language)
    val mapLoads = rememberForecastMapLoads(environment, routeState.model)
    CloudbasePredictorTheme(darkTheme = darkTheme) {
        CompositionLocalProvider(
            LocalWebStrings provides strings,
            LocalWebTimeFormat provides mapPlaces.timeFormat,
            LocalWebOverlayState provides overlayState,
        ) {
        Surface(modifier = modifier.fillMaxSize()) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val layout = windowLayout(maxWidth.value, maxHeight.value)
                CompositionLocalProvider(LocalWindowLayout provides layout) {
                    val navigation = WebPaneNavigation(
                        layout, environment.panePreferences, routeState, onNavigate, onMapMove, mapLoads::placeOpened,
                    )
                    RememberForecastPane(navigation)
                    val content = WebAppContent(
                        environment = environment,
                        preferences = preferences,
                        favoritePlaces = favoritePlaces,
                        navigation = navigation,
                        onBack = onBack,
                        onFavoritesClick = { showFavorites = true },
                        onCopyLink = copyLink,
                        onForecastClosed = { autoOpenHandled = true },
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
                        onAddFavorite = saveFavorite,
                        onDeleteFavoritePlace = deleteFavorite,
                        mapPlaces = mapPlaces,
                        mapLoads = mapLoads,
                        addressOpens = addressOpens,
                    )
                    RailAndContent(content)
                    // The list of favorites can open by itself after a save; it waits for the notice.
                    val storageNoticeToShow = openStorageNotice
                    if (storageNoticeToShow != null) {
                        FavoritesStorageNoticeDialog(
                            notice = storageNoticeToShow,
                            offersAndroidApp = storageNotice.offersAndroidApp,
                            onDismiss = storageNotice::dismiss,
                        )
                    } else if (incoming.isAsking) {
                        IncomingFavoritesDialog(
                            state = incoming,
                            store = environment.favoritePlaceStore,
                            favoritePlaces = favoritePlaces,
                            offersAndroidApp = environment.offersAndroidAppForLinks,
                            onAdd = addSharedFavorites,
                            // Once, without saving it: Back to this page brings the list back.
                            onOpenPlace = { place ->
                                incoming.openPlace(routeState)
                                environment.recentPlaces.recordOpened(place, favoritePlaces)
                                navigation.openForecast(place)
                            },
                        )
                    } else if (showShareFavorites) {
                        WebShareFavoritesDialog(
                            favorites = favoritePlaces,
                            onDismiss = { showShareFavorites = false },
                        )
                    } else if (showFavorites) {
                        FavoritesList(
                            environment = environment,
                            mapPlaces = mapPlaces,
                            favoritePlaces = favoritePlaces,
                            preferences = preferences,
                            timeFormat = mapPlaces.timeFormat,
                            onPlaceSelected = { place, day ->
                                showFavorites = false
                                navigation.openForecast(place.toLocation(), day)
                            },
                            onDismiss = { showFavorites = false },
                            onShareClick = {
                                showFavorites = false
                                showShareFavorites = true
                            },
                            edits = WebFavoriteEdits(
                                onRename = { place, name -> saveFavorite(place.copy(name = name, isFavorite = true)) },
                                onDelete = deleteFavorite,
                                onShareLink = { place ->
                                    val location = PlaceLocation(place.latitude, place.longitude, place.name)
                                    copyLink(routeState.movedTo(location).copy(dayIndex = 0, selectedDate = null))
                                },
                            ),
                        )
                    }
                    WebOverlayHost(overlayState)
                    WebMessageHost(messages, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
        }
    }
}

@Composable
private fun rememberMapPlaces(
    environment: WebAppEnvironment,
    language: AppLanguage,
): WebMapPlaces {
    val languageTag = language.languageTag ?: AppLanguage.ENGLISH.languageTag.orEmpty()
    return remember(environment, languageTag) {
        WebMapPlaces(
            recent = environment.recentPlaces,
            timeFormat = environment.localTimeFormat(languageTag),
            nowMillis = environment.nowMillis,
            placeSearch = environment.placeSearch,
            launchTextTranslations = environment.launchTextTranslations,
        )
    }
}

/**
 * The favorites as the list of places of the forecast screen, the one list of favorites in the app. It reads
 * the saved forecasts while it is open and the page is seen; a tap on a place or a day opens its forecast.
 */
@Composable
private fun FavoritesList(
    environment: WebAppEnvironment,
    mapPlaces: WebMapPlaces,
    favoritePlaces: List<SavedPlace>,
    preferences: WebPreferencesState,
    timeFormat: LocalTimeFormat,
    /** Opens the forecast of a place, on a day of the list when there is one. */
    onPlaceSelected: (SavedPlace, WebForecastDay?) -> Unit,
    onDismiss: () -> Unit,
    onShareClick: () -> Unit,
    edits: WebFavoriteEdits,
) {
    val scope = rememberCoroutineScope()
    val state = rememberFavoritesPlacesState(environment.placesOverviewSource, environment.nowMillis)
    val isVisible by environment.isPageVisible.collectAsState()
    val deviceLocation by mapPlaces.deviceLocation.collectAsState()
    val model = preferences.forecastModel
    FavoritesPlacesEffects(state, favoritePlaces, model, isVisible)
    val forecastTexts = LocalWebStrings.current.forecast
    val days = remember(forecastTexts, timeFormat) {
        placesSheetDays(environment.nowMillis(), timeFormat, forecastTexts)
    }
    val openForecast: (SavedPlace, WebForecastDay?) -> Unit = { place, day ->
        environment.recentPlaces.recordOpened(place.toLocation(), listOf(place))
        onPlaceSelected(place, day)
    }
    WebFavoritesDialog(
        state = state,
        savedPlaces = favoritePlaces,
        model = model,
        days = days,
        units = preferences.unitPreset.resolveDisplayUnits(),
        nowMillis = environment.nowMillis(),
        onPlaceSelected = { place -> openForecast(place, null) },
        onDaySelected = { place, date ->
            val index = days.indexOfFirst { it.date == date }
            openForecast(place, WebForecastDay(index, date).takeIf { index >= 0 })
        },
        onLoad = { place -> state.load(scope, place, model) },
        onDismiss = onDismiss,
        onShareClick = onShareClick,
        edits = edits,
        deviceLocation = deviceLocation,
    )
}

/** What the screens show and what they can do. */
private class WebAppContent(
    val environment: WebAppEnvironment,
    val preferences: WebPreferencesState,
    val favoritePlaces: List<SavedPlace>,
    val navigation: WebPaneNavigation,
    val onBack: (parent: WebRouteState) -> Unit,
    val onFavoritesClick: () -> Unit,
    /** Copies the link to a page of the app and tells how it went. */
    val onCopyLink: (WebRouteState) -> Unit,
    /** The map that stays is not the start of the app, so the favorites do not open over it. */
    val onForecastClosed: () -> Unit,
    val onSaveFavorite: (PlaceLocation, String) -> Unit,
    val onDeleteFavorite: (PlaceLocation) -> Unit,
    val onAddFavorite: (SavedPlace) -> Unit,
    val onDeleteFavoritePlace: (SavedPlace) -> Unit,
    val mapPlaces: WebMapPlaces,
    val mapLoads: ForecastMapLoads,
    val addressOpens: Int,
)

/** What a link or the browser's Back opened counts like what the user opened here. */
@Composable
private fun RememberForecastPane(navigation: WebPaneNavigation) {
    LaunchedEffect(navigation.route.destination, navigation.layout) { navigation.rememberForecastPane() }
}

/** The rail where the window is wide enough; a phone in portrait gets the whole screen for the content. */
@Composable
private fun RailAndContent(content: WebAppContent) {
    val strings = LocalWebStrings.current
    val navigation = content.navigation
    // One arrangement for all windows: turning a phone must not close a dialog or reload the forecast.
    Row(modifier = Modifier.fillMaxSize()) {
        if (navigation.layout.hasNavigationRail) {
            MainNavigationRail(
                label = { item ->
                    when (item) {
                        MainNavigationItem.FAVORITES -> strings.navFavorites
                        MainNavigationItem.MAP -> strings.navMap
                        MainNavigationItem.FORECAST -> strings.navForecast
                        MainNavigationItem.SETTINGS -> strings.navSettings
                    }
                },
                selected = navigation.selectedItems,
                // The web hears of no selected state: the name carries it, as on the other choices here.
                accessibleName = { label, selected -> if (selected) "$label ${strings.stateSelected}" else label },
                onClick = { item ->
                    when (item) {
                        MainNavigationItem.FAVORITES -> content.onFavoritesClick()
                        MainNavigationItem.MAP -> navigation.openMap()
                        MainNavigationItem.FORECAST -> navigation.openForecast()
                        MainNavigationItem.SETTINGS -> navigation.open(WebDestination.Settings)
                    }
                },
            )
        }
        Box(modifier = Modifier.weight(1f)) { DestinationContent(content) }
    }
}

@Composable
private fun DestinationContent(content: WebAppContent) {
    val navigation = content.navigation
    val route = navigation.route
    val preferences = content.preferences
    val environment = content.environment
    when (route.destination) {
        WebDestination.Map, WebDestination.Forecast -> WebPanes(content)
        WebDestination.Settings -> WebSettingsDestination(
            state = preferences,
            onUnitPresetSelected = environment.preferences::selectUnitPreset,
            onThemePreferenceSelected = environment.preferences::selectTheme,
            onMapLayerSelected = environment.preferences::selectMapLayer,
            onStartWithFavoritesChanged = environment.preferences::setStartWithFavorites,
            onForecastModelSelected = { model ->
                environment.preferences.selectForecastModel(model)
                navigation.onNavigate(route.copy(model = model))
            },
            onShowLaunchSitesChanged = environment.preferences::setShowLaunchSites,
            onShowFoehnChanged = environment.preferences::setShowFoehn,
            onLanguageSelected = environment.preferences::selectLanguage,
            onOpenAbout = { navigation.open(WebDestination.About) },
            onBack = { content.onBack(route.copy(destination = WebDestination.Map)) }
                .takeUnless { navigation.layout.hasNavigationRail },
        )
        WebDestination.About -> WebAboutDestination(
            readOpenMeteoUsage = environment.openMeteoUsage,
            onBack = { content.onBack(route.copy(destination = WebDestination.Settings)) },
        )
    }
}

/** The forecast and the map: both where they fit, otherwise the one in the address. */
@Suppress("LongMethod")
@Composable
private fun WebPanes(content: WebAppContent) {
    val strings = LocalWebStrings.current
    val overlayState = LocalWebOverlayState.current
    val navigation = content.navigation
    val route = navigation.route
    val environment = content.environment
    val arrangement = navigation.layout.arrangement
    val visible = navigation.visiblePanes
    val mapLoader = rememberForecastMapLoader(content)
    ForecastMapPanes(
        arrangement = arrangement,
        visible = visible,
        border = PaneBorder(
            label = strings.resizePanes,
            share = arrangement?.let(environment.panePreferences::share) ?: 0f,
            onShareChanged = { share -> arrangement?.let { environment.panePreferences.setShare(it, share) } },
            onDraggedChanged = { overlayState.isPaneBorderDragged = it },
        ),
        forecast = {
            WebForecastDestination(
                routeState = route,
                repository = environment.forecastRepository,
                nowMillis = environment.nowMillis,
                terrainHeightsRepository = environment.terrainHeightsRepository,
                placesOverviewSource = environment.placesOverviewSource,
                deviceLocation = content.mapPlaces.deviceLocation,
                isPageVisible = environment.isPageVisible,
                networkReturns = environment.networkReturns,
                preferences = content.preferences,
                favoritePlaces = content.favoritePlaces,
                onRouteChanged = navigation.onNavigate,
                onForecastModelSelected = environment.preferences::selectForecastModel,
                onSaveFavorite = content.onSaveFavorite,
                onDeleteFavorite = content.onDeleteFavorite,
                onShareRequested = { date, hour -> content.onCopyLink(route.copy(selectedDate = date, hour = hour)) },
                onFavoriteLocationsClick = content.onFavoritesClick,
                initialTopAltitudeKm = environment.chartViewportStore.readTopAltitudeKm(),
                onTopAltitudeChanged = environment.chartViewportStore::writeTopAltitudeKm,
                stuveZoom = rememberStuveAltitudeZoom(
                    environment.chartViewportStore::readStuveTopAltitudeKm,
                    environment.chartViewportStore::writeStuveTopAltitudeKm,
                ),
                stuveHours = environment.stuveHours,
                terrainMessages = environment.terrainMessages,
                onOpenMap = navigation::openMap,
                onClose = {
                    content.onForecastClosed()
                    navigation.closeForecast()
                }.takeIf { navigation.canClose(MainNavigationItem.FORECAST) },
                isBesideMap = visible.areBoth,
                foehnStates = environment.foehnRepository,
                placeListActions = WebPlaceListActions(
                    onOpened = { place ->
                        environment.recentPlaces.recordOpened(place.toLocation(), content.favoritePlaces)
                    },
                    onRename = { place, name -> content.onAddFavorite(place.copy(name = name, isFavorite = true)) },
                    onDelete = content.onDeleteFavoritePlace,
                    onShareLink = { place ->
                        val other = PlaceLocation(place.latitude, place.longitude, place.name)
                        content.onCopyLink(route.movedTo(other).copy(dayIndex = 0, selectedDate = null))
                    },
                ),
                mapLoader = mapLoader,
            )
        },
        map = {
            WebMapDestination(
                routeState = route,
                preferences = content.preferences,
                favoritePlaces = content.favoritePlaces,
                savedCamera = environment.mapCameraStore.read(),
                launchSiteRepository = environment.launchSiteRepository,
                onMapLayerSelected = environment.preferences::selectMapLayer,
                onCameraChanged = environment.mapCameraStore::write,
                onAddFavorite = content.onAddFavorite,
                onLocationConfirmed = navigation::openForecast,
                onFavoritesClick = content.onFavoritesClick,
                onSettingsClick = { navigation.open(WebDestination.Settings) },
                places = content.mapPlaces,
                modifier = Modifier.fillMaxSize(),
                pane = arrangement?.let {
                    WebMapPane(
                        forecastPlace = route.location.takeIf { visible.forecast },
                        canClose = navigation.canClose(MainNavigationItem.MAP),
                        openings = content.mapLoads.openings,
                    )
                },
                onClose = navigation::closeMap,
                forecastLoader = mapLoader,
                addressOpens = content.addressOpens,
                networkReturns = environment.networkReturns,
            )
        },
        modifier = Modifier.fillMaxSize(),
    )
}

/**
 * For the map pane and for the map panel of the forecast, which a turn of the phone swaps: a stop of one also loads
 * without it, until the forecast leaves the screen.
 */
@Composable
private fun rememberForecastMapLoader(content: WebAppContent): RestingMapLoader {
    val navigation = content.navigation
    val visible = navigation.visiblePanes
    val place = navigation.route.location.takeIf { visible.forecast }
    val hasPanel = !navigation.layout.hasNavigationRail
    val loader = rememberWebRestingMapLoader(content.mapLoads, forecastKey = place == null) { location ->
        // On a phone each place is a step for the Back button of the browser.
        if (hasPanel) {
            navigation.onNavigate(navigation.route.movedTo(location))
        } else {
            navigation.followMap(location)
        }
    }
    ClosedMapEffect(
        loader = loader,
        openings = content.mapLoads.openings,
        place = place?.let { ForecastMapLocation(it.latitude, it.longitude) },
        // The panel is there also closed, and listens itself.
        isMapShown = visible.map || hasPanel,
    )
    return loader
}

/** What both maps load with; whether a forecast is saved depends on the [model] of the address. */
@Composable
private fun rememberForecastMapLoads(environment: WebAppEnvironment, model: ForecastModel): ForecastMapLoads {
    val currentModel by rememberUpdatedState(model)
    return remember(environment) {
        ForecastMapLoads(
            pace = environment.forecastMapPace,
            isSaved = { location ->
                val place = SavedPlace.fromCoordinates(location.latitude, location.longitude)
                environment.forecastRepository.hasCurrentForecast(place, currentModel, environment.nowMillis())
            },
        )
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
            state = remember { FavoritesPlacesState(NoPlacesOverviewSource) { PlacesOverviewPreviewData.nowMillis } },
            savedPlaces = WebDestinationPreviewData.favoritePlaces,
            model = ForecastModel.ICON_SEAMLESS,
            days = PlacesOverviewPreviewData.dayChips,
            units = UnitPreset.METRIC_KMH.resolveDisplayUnits(),
            nowMillis = PlacesOverviewPreviewData.nowMillis,
            onPlaceSelected = {},
            onDaySelected = { _, _ -> },
            onLoad = {},
            onDismiss = {},
        )
    }
}
