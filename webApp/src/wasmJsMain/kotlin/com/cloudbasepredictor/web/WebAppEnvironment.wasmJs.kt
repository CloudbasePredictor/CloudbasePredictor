@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.cloudbasepredictor.web

import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.foehn.FoehnRepository
import com.cloudbasepredictor.data.forecast.DefaultForecastRepository
import com.cloudbasepredictor.data.forecast.ForecastCacheStore
import com.cloudbasepredictor.data.forecast.ForecastChartViewportStore
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.forecast.StuveHourStore
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotDownload
import com.cloudbasepredictor.data.launch.LaunchTextTranslationStore
import com.cloudbasepredictor.data.launch.PUBLISHED_LAUNCH_SITES_URLS
import com.cloudbasepredictor.data.launch.StaticLaunchSiteRepository
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.places.AppPlacesOverviewSource
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.forecast.ModelRunRepository
import com.cloudbasepredictor.data.remote.KtorModelRunApi
import com.cloudbasepredictor.data.remote.KtorOpenMeteoApi
import com.cloudbasepredictor.data.remote.OpenMeteoCallBudget
import com.cloudbasepredictor.data.remote.OpenMeteoGeocodingDataSource
import com.cloudbasepredictor.data.remote.OpenMeteoRemoteDataSource
import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import com.cloudbasepredictor.data.search.DefaultPlaceSearch
import com.cloudbasepredictor.data.terrain.KtorTerrainCellSource
import com.cloudbasepredictor.data.terrain.TerrainGrid
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.ui.panes.PanePreferences
import com.cloudbasepredictor.web.favorites.FavoritesStorageNotice
import com.cloudbasepredictor.web.favorites.isAndroidDevice
import com.cloudbasepredictor.web.favorites.isAppleDevice
import com.cloudbasepredictor.web.forecast.CachePlaceIdSource
import com.cloudbasepredictor.web.i18n.WebLanguages
import com.cloudbasepredictor.web.i18n.browserLanguageTag
import com.cloudbasepredictor.web.launch.KtorLaunchSiteSnapshotSource
import com.cloudbasepredictor.web.launch.browserLaunchSiteSha256
import com.cloudbasepredictor.web.launch.verifyBrowserLaunchSiteManifest
import com.cloudbasepredictor.web.map.WebMapCameraStore
import com.cloudbasepredictor.web.storage.BrowserIndexedDbForecastCacheStore
import com.cloudbasepredictor.web.storage.BrowserLocalStorageFavoritePlaceStore
import com.cloudbasepredictor.web.storage.BrowserLocalStorageKeyValueStorage
import io.ktor.client.HttpClient
import io.ktor.client.fetchOptions
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import org.w3c.dom.StorageEvent
import org.w3c.dom.events.Event

/** The composition root of the web app: every dependency is made here, once. */
@Suppress("LongMethod")
actual fun createWebAppEnvironment(): WebAppEnvironment {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    val openMeteoBudget = OpenMeteoCallBudget(
        storage = BrowserLocalStorageKeyValueStorage(OPEN_METEO_CALLS_STORAGE_KEY, legacySettingsKey = null),
        nowMillis = ::browserCurrentTimeMillis,
    )
    val httpClient = createCloudbaseHttpClient(jsonConfiguration = json, openMeteoBudget = openMeteoBudget)
    val remoteDataSource = OpenMeteoRemoteDataSource(KtorOpenMeteoApi(httpClient))
    val cacheStore = BrowserIndexedDbForecastCacheStore()
    val keyValueStorage = BrowserLocalStorageKeyValueStorage()
    val favoritesStorageNotice = FavoritesStorageNotice(
        storage = keyValueStorage,
        offersAndroidApp = !isAppleDevice(window.navigator.userAgent),
    )
    val favoritePlaceStore = BrowserLocalStorageFavoritePlaceStore(
        onUnreadable = favoritesStorageNotice::onFavoritesUnreadable,
    )
    val terrainScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val recentPlaces = RecentPlacesStore(
        storage = BrowserLocalStorageKeyValueStorage(RECENT_PLACES_STORAGE_KEY, legacySettingsKey = null),
        nowMillis = ::browserCurrentTimeMillis,
    )
    val launchTextTranslations = LaunchTextTranslationStore(
        BrowserLocalStorageKeyValueStorage(LAUNCH_TRANSLATIONS_STORAGE_KEY, legacySettingsKey = null),
    )
    // What another tab has changed; without a key it has cleared everything.
    val onStorageEvent: (Event) -> Unit = { event ->
        val key = (event as StorageEvent).key
        favoritePlaceStore.onStorageChanged(key)
        if (key == null || key == RECENT_PLACES_STORAGE_KEY) recentPlaces.onStorageChanged()
        if (key == null || key == LAUNCH_TRANSLATIONS_STORAGE_KEY) launchTextTranslations.onStorageChanged()
    }
    window.addEventListener("storage", onStorageEvent)
    val isPageVisible = MutableStateFlow(isDocumentVisible())
    val onVisibilityChange: (Event) -> Unit = { isPageVisible.value = isDocumentVisible() }
    document.addEventListener("visibilitychange", onVisibilityChange)
    val networkReturns = MutableStateFlow(0)
    val onOnline: (Event) -> Unit = { networkReturns.value++ }
    window.addEventListener("online", onOnline)
    val preferences = UserPreferences(keyValueStorage, offeredLanguages = WebLanguages.menuOptions)
    val terrainHeightsRepository = TerrainHeightsRepository(
        // A document of its own keeps the preferences small, which are read as a whole each time.
        storage = BrowserLocalStorageKeyValueStorage(TERRAIN_HEIGHTS_STORAGE_KEY, legacySettingsKey = null),
        fetch = TerrainGrid(KtorTerrainCellSource(httpClient), terrainScope)::heightsAround,
        favoritePlaces = favoritePlaceStore::readAll,
        scope = terrainScope,
        nowMillis = ::browserCurrentTimeMillis,
    )
    val forecastRepository =
        webForecastRepository(httpClient, remoteDataSource, cacheStore, json, terrainHeightsRepository)
    val launchSiteRepository = StaticLaunchSiteRepository(
        source = KtorLaunchSiteSnapshotSource(
            download = LaunchSiteSnapshotDownload(
                httpClient, PUBLISHED_LAUNCH_SITES_URLS, ::verifyBrowserLaunchSiteManifest, ::browserLaunchSiteSha256,
            ) {
                // Revalidate cached responses so a publication can recover on the next viewport load.
                fetchOptions { cache = "no-cache".toJsString() }
            },
            json = json,
        ),
    )
    return WebAppEnvironment(
        forecastRepository = forecastRepository,
        terrainHeightsRepository = terrainHeightsRepository,
        nowMillis = ::browserCurrentTimeMillis,
        openMeteoUsage = openMeteoBudget::usage,
        placesOverviewSource = CachePlaceIdSource(
            AppPlacesOverviewSource(
                forecastRepository = forecastRepository,
                isReal = { true },
                cacheStore = cacheStore,
                terrainHeightsRepository = terrainHeightsRepository,
                json = json,
                allowsBackgroundData = { !browserAsksToSaveData() },
            ),
        ),
        isPageVisible = isPageVisible,
        networkReturns = networkReturns,
        foehnRepository = foehnRepository(cacheStore, remoteDataSource, preferences, json),
        preferences = preferences,
        favoritePlaceStore = favoritePlaceStore,
        favoritesStorageNotice = favoritesStorageNotice,
        mapCameraStore = WebMapCameraStore(keyValueStorage),
        chartViewportStore = ForecastChartViewportStore(keyValueStorage),
        stuveHours = StuveHourStore(
            BrowserLocalStorageKeyValueStorage(STUVE_HOURS_STORAGE_KEY, legacySettingsKey = null),
        ),
        launchTextTranslations = launchTextTranslations,
        panePreferences = PanePreferences(keyValueStorage),
        recentPlaces = recentPlaces,
        localTimeFormat = ::BrowserLocalTimeFormat,
        launchSiteRepository = launchSiteRepository,
        placeSearch = DefaultPlaceSearch(
            favorites = favoritePlaceStore::readAll,
            launchSiteNames = launchSiteRepository::getNameIndex,
            towns = OpenMeteoGeocodingDataSource(httpClient)::searchPlaces,
        ),
        systemLanguageTag = browserLanguageTag(),
        incomingFavorites = SharedFavoritesRoute.decode(window.location.hash),
        offersAndroidAppForLinks = isAndroidDevice(window.navigator.userAgent),
        closeAction = {
            window.removeEventListener("storage", onStorageEvent)
            document.removeEventListener("visibilitychange", onVisibilityChange)
            window.removeEventListener("online", onOnline)
            terrainScope.cancel()
            httpClient.close()
        },
    )
}

private fun webForecastRepository(
    httpClient: HttpClient,
    remoteDataSource: OpenMeteoRemoteDataSource,
    cacheStore: BrowserIndexedDbForecastCacheStore,
    json: Json,
    terrainHeights: TerrainHeightsRepository,
): ForecastRepository = DefaultForecastRepository(
    source = MutableStateFlow(DataSourcePreference.REAL),
    fetch = remoteDataSource::getHourlyForecastWithFallback,
    madeUp = { _, _, _, _ -> error("The web shows real forecasts only.") },
    store = cacheStore,
    modelRuns = ModelRunRepository(
        fetch = KtorModelRunApi(httpClient, cacheBustingMillis = ::browserCurrentTimeMillis)::latestRun,
        nowMillis = ::browserCurrentTimeMillis,
    ),
    terrain = terrainHeights,
    json = json,
    nowMillis = ::browserCurrentTimeMillis,
    dispatcher = Dispatchers.Default,
)

/** Saved with the forecasts; asked for only while the setting is on. */
private fun foehnRepository(
    cacheStore: ForecastCacheStore,
    remoteDataSource: OpenMeteoRemoteDataSource,
    preferences: UserPreferences,
    json: Json,
) = FoehnRepository(
    store = cacheStore,
    fetch = remoteDataSource::getFoehnPressure,
    enabled = preferences.showFoehn,
    nowMillis = ::browserCurrentTimeMillis,
    json = json,
)

private const val OPEN_METEO_CALLS_STORAGE_KEY = "cbp.kmp.open-meteo-calls"
private const val TERRAIN_HEIGHTS_STORAGE_KEY = "cbp.kmp.terrain-heights"
private const val RECENT_PLACES_STORAGE_KEY = "cbp.kmp.recent-places"
private const val STUVE_HOURS_STORAGE_KEY = "cbp.kmp.stuve-hours"
private const val LAUNCH_TRANSLATIONS_STORAGE_KEY = "cbp.kmp.launch-text-translations"

private fun browserCurrentTimeMillis(): Long = browserCurrentTimeMillisAsDouble().toLong()

private fun browserCurrentTimeMillisAsDouble(): Double = js("Date.now()")

/** Data saver of the browser, where it tells it (Chromium); the near places then load only by a tap. */
private fun browserAsksToSaveData(): Boolean = js("globalThis.navigator?.connection?.saveData === true")

/** False in a hidden tab or a minimized window. */
private fun isDocumentVisible(): Boolean = js("globalThis.document?.visibilityState !== 'hidden'")
