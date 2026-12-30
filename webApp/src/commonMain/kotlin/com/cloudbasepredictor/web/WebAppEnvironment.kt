package com.cloudbasepredictor.web

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
import com.cloudbasepredictor.data.places.PlacesOverviewSource
import com.cloudbasepredictor.data.foehn.FoehnRepository
import com.cloudbasepredictor.data.forecast.ForecastChartViewportStore
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.forecast.StuveHourStore
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.launch.LaunchTextTranslationStore
import com.cloudbasepredictor.data.map.MapCameraStore
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.remote.OpenMeteoUsage
import com.cloudbasepredictor.data.search.PlaceSearch
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.ui.places.LocalTimeFormat
import com.cloudbasepredictor.ui.places.recordOpened
import com.cloudbasepredictor.ui.panes.ForecastMapPace
import com.cloudbasepredictor.ui.panes.PanePreferences
import com.cloudbasepredictor.web.favorites.FavoritesStorageNotice
import com.cloudbasepredictor.web.favorites.WebFavoritePlaceStore
import com.cloudbasepredictor.ui.screens.forecast.TerrainMessages

@Suppress("LongParameterList")
class WebAppEnvironment(
    val forecastRepository: ForecastRepository,
    /** The clock of the browser. */
    val nowMillis: () -> Long,
    val openMeteoUsage: suspend () -> OpenMeteoUsage,
    val terrainHeightsRepository: TerrainHeightsRepository,
    val foehnRepository: FoehnRepository,
    val preferences: UserPreferences,
    val favoritePlaceStore: WebFavoritePlaceStore,
    val favoritesStorageNotice: FavoritesStorageNotice,
    val mapCameraStore: MapCameraStore,
    val launchSiteRepository: LaunchSiteRepository,
    /** Search by name; the launch-site name index is fetched on the first search, not at start. */
    val placeSearch: PlaceSearch,
    val chartViewportStore: ForecastChartViewportStore,
    /** The hours chosen on the Stüve charts. */
    val stuveHours: StuveHourStore,
    /** Which texts of launch sites are shown translated. */
    val launchTextTranslations: LaunchTextTranslationStore,
    /** Which places had the message about missing terrain, until the page is loaded again. */
    val terrainMessages: TerrainMessages = TerrainMessages(),
    val panePreferences: PanePreferences,
    /** The places whose forecast was opened, for the Recent sheet of the map. */
    val recentPlaces: RecentPlacesStore,
    /** Local days and times for the Recent sheet, in the language of this BCP-47 tag. */
    val localTimeFormat: (languageTag: String) -> LocalTimeFormat,
    val systemLanguageTag: String? = null,
    /** The places of the link of shared favorites that opened the page, if one did. */
    val incomingFavorites: List<SharedFavorite>? = null,
    /** On an Android phone a received link can go on to the app. */
    val offersAndroidAppForLinks: Boolean = false,
    private val closeAction: () -> Unit = {},
    /** The forecasts of the list of places. */
    val placesOverviewSource: PlacesOverviewSource = NoPlacesOverviewSource,
    /** True while the page is seen, not in a hidden tab: only then the list of places loads. */
    val isPageVisible: StateFlow<Boolean> = MutableStateFlow(true),
    /** Counts how often the browser has got its network back. */
    val networkReturns: StateFlow<Int> = MutableStateFlow(0),
    /** The pace of all maps that load forecasts, until the page is loaded again. */
    val forecastMapPace: ForecastMapPace = ForecastMapPace(),
) {
    fun close() = closeAction()

    /** The forecast of a link, a bookmark or an address typed in: its place counts as recent. */
    suspend fun recordAddressed(route: WebRouteState) {
        val location = route.location?.takeIf { route.destination == WebDestination.Forecast } ?: return
        recentPlaces.recordOpened(location, favoritePlaceStore.readAll())
    }
}

expect fun createWebAppEnvironment(): WebAppEnvironment
