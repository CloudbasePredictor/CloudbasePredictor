package com.cloudbasepredictor.di

import android.content.Context
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.datasource.DataSourceRepository
import com.cloudbasepredictor.data.datasource.SimulatedFoehnPressure
import com.cloudbasepredictor.data.foehn.FoehnRepository
import com.cloudbasepredictor.data.foehn.FoehnStateSource
import com.cloudbasepredictor.data.forecast.ForecastCacheStore
import com.cloudbasepredictor.data.forecast.InMemoryForecastCacheStore
import com.cloudbasepredictor.data.forecast.ModelRunLookup
import com.cloudbasepredictor.data.forecast.ModelRunRepository
import com.cloudbasepredictor.data.launch.AndroidLaunchSiteSignatureVerifier
import com.cloudbasepredictor.data.launch.BundledLaunchSiteSnapshot
import com.cloudbasepredictor.data.launch.CachingLaunchSiteSnapshotSource
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotDownload
import com.cloudbasepredictor.data.launch.PUBLISHED_LAUNCH_SITES_URLS
import com.cloudbasepredictor.data.launch.StaticLaunchSiteRepository
import com.cloudbasepredictor.data.launch.sha256
import com.cloudbasepredictor.data.local.DatabaseErrorManager
import com.cloudbasepredictor.data.local.DatabaseGuardedForecastCacheStore
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.remote.KtorModelRunApi
import com.cloudbasepredictor.data.remote.KtorOpenMeteoApi
import com.cloudbasepredictor.data.remote.OpenMeteoApi
import com.cloudbasepredictor.data.remote.OpenMeteoCallBudget
import com.cloudbasepredictor.data.remote.OpenMeteoGeocodingDataSource
import com.cloudbasepredictor.data.remote.OpenMeteoRemoteDataSource
import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import com.cloudbasepredictor.data.search.DefaultPlaceSearch
import com.cloudbasepredictor.data.search.PlaceSearch
import com.cloudbasepredictor.data.storage.SharedPreferencesKeyValueStorage
import com.cloudbasepredictor.data.terrain.CachingTerrainCellSource
import com.cloudbasepredictor.data.terrain.KtorTerrainCellSource
import com.cloudbasepredictor.data.terrain.TerrainGrid
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.data.time.AppClock
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

@Suppress("TooManyFunctions")
@BindingContainer
object NetworkModule {
    @Provides
    @SingleIn(AppScope::class)
    fun provideJson(): Json {
        return Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }
    }

    @Provides
    @SingleIn(AppScope::class)
    fun provideOpenMeteoCallBudget(context: Context, clock: AppClock): OpenMeteoCallBudget = OpenMeteoCallBudget(
        storage = SharedPreferencesKeyValueStorage(
            context.getSharedPreferences("open_meteo_calls", Context.MODE_PRIVATE),
        ),
        nowMillis = clock::nowMillis,
    )

    @Provides
    @SingleIn(AppScope::class)
    fun provideHttpClient(json: Json, openMeteoBudget: OpenMeteoCallBudget): HttpClient {
        return createCloudbaseHttpClient(
            jsonConfiguration = json,
            userAgent = cloudbasePredictorUserAgent(),
            openMeteoBudget = openMeteoBudget,
        )
    }

    @Provides
    @SingleIn(AppScope::class)
    fun provideOpenMeteoApi(
        httpClient: HttpClient,
    ): OpenMeteoApi = KtorOpenMeteoApi(httpClient)

    @Provides
    @SingleIn(AppScope::class)
    fun provideModelRunLookup(
        httpClient: HttpClient,
        clock: AppClock,
    ): ModelRunLookup = ModelRunRepository(fetch = KtorModelRunApi(httpClient)::latestRun, nowMillis = clock::nowMillis)

    @Provides
    @SingleIn(AppScope::class)
    fun provideLaunchSiteSnapshotRepository(
        context: Context,
        httpClient: HttpClient,
        json: Json,
        @ApplicationScope scope: CoroutineScope,
    ): StaticLaunchSiteRepository {
        val assets = context.applicationContext.assets
        val bundled = BundledLaunchSiteSnapshot { relativePath ->
            try {
                assets.open("${CachingLaunchSiteSnapshotSource.BUNDLED_ASSET_DIRECTORY}/$relativePath")
                    .use { it.readBytes() }
            } catch (_: IOException) {
                null
            }
        }
        return StaticLaunchSiteRepository(
            CachingLaunchSiteSnapshotSource(
                download = LaunchSiteSnapshotDownload(
                    httpClient, PUBLISHED_LAUNCH_SITES_URLS, AndroidLaunchSiteSignatureVerifier(), ::sha256,
                ),
                json = json,
                cacheDir = File(context.cacheDir, CachingLaunchSiteSnapshotSource.CACHE_DIRECTORY),
                bundled = bundled,
                refreshScope = scope,
                retiredCacheDir = File(context.cacheDir, CachingLaunchSiteSnapshotSource.RETIRED_CACHE_DIRECTORY),
            ),
        )
    }

    @Provides
    @SingleIn(AppScope::class)
    fun provideOpenMeteoGeocodingDataSource(
        httpClient: HttpClient,
    ): OpenMeteoGeocodingDataSource = OpenMeteoGeocodingDataSource(httpClient)

    /**
     * Search by name: favourites, launch sites of the snapshot's name index, and towns from the Open-Meteo
     * geocoder with real data only, so the simulated and fake sources send no typed text anywhere.
     */
    @Provides
    @SingleIn(AppScope::class)
    fun providePlaceSearch(
        placeRepository: PlaceRepository,
        launchSiteSnapshotRepository: StaticLaunchSiteRepository,
        geocoding: OpenMeteoGeocodingDataSource,
        dataSourceRepository: DataSourceRepository,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): PlaceSearch = DefaultPlaceSearch(
        favorites = { placeRepository.observeFavoritePlaces().first() },
        launchSiteNames = launchSiteSnapshotRepository::getNameIndex,
        towns = geocoding::searchPlaces,
        townsEnabled = { dataSourceRepository.preference.value == DataSourcePreference.REAL },
        dispatcher = ioDispatcher,
    )

    @Provides
    @SingleIn(AppScope::class)
    fun provideOpenMeteoRemoteDataSource(
        openMeteoApi: OpenMeteoApi,
    ): OpenMeteoRemoteDataSource = OpenMeteoRemoteDataSource(openMeteoApi)

    @Provides
    @SingleIn(AppScope::class)
    fun provideTerrainHeightsRepository(
        context: Context,
        httpClient: HttpClient,
        placeRepository: PlaceRepository,
        @ApplicationScope scope: CoroutineScope,
        clock: AppClock,
    ): TerrainHeightsRepository = TerrainHeightsRepository(
        storage = SharedPreferencesKeyValueStorage(
            context.getSharedPreferences("terrain_heights", Context.MODE_PRIVATE),
        ),
        fetch = TerrainGrid(
            source = CachingTerrainCellSource(
                published = KtorTerrainCellSource(httpClient),
                directory = File(context.cacheDir, CachingTerrainCellSource.DIRECTORY),
            ),
            scope = scope,
        )::heightsAround,
        favoritePlaces = { placeRepository.observeFavoritePlaces().first() },
        scope = scope,
        nowMillis = clock::nowMillis,
        timeSource = clock.timeSource,
    )

    /**
     * Foehn is asked for only with the setting on and real data: the simulated and fake sources have no pressure
     * of the fixed points. Its answers share the forecast table and its database health.
     */
    @Provides
    @SingleIn(AppScope::class)
    fun provideFoehnRepository(
        forecastCacheStore: ForecastCacheStore,
        databaseErrorManager: DatabaseErrorManager,
        remoteDataSource: OpenMeteoRemoteDataSource,
        preferences: UserPreferences,
        dataSourceRepository: DataSourceRepository,
        clock: AppClock,
        json: Json,
    ): FoehnRepository = FoehnRepository(
        store = DatabaseGuardedForecastCacheStore(forecastCacheStore, databaseErrorManager),
        fetch = remoteDataSource::getFoehnPressure,
        enabled = combine(preferences.showFoehn, dataSourceRepository.preference) { showFoehn, source ->
            showFoehn && source == DataSourcePreference.REAL
        },
        nowMillis = clock::nowMillis,
        json = json,
    )

    /**
     * The real foehn with real data. The simulated and fake sources get the pressure recorded for the showcase days
     * instead ([SimulatedFoehnPressure]), kept in memory only, so screenshots and tests show foehn without a request.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Provides
    @SingleIn(AppScope::class)
    fun provideFoehnStateSource(
        foehnRepository: FoehnRepository,
        preferences: UserPreferences,
        dataSourceRepository: DataSourceRepository,
        clock: AppClock,
        json: Json,
        simulatedFoehnPressure: SimulatedFoehnPressure,
    ): FoehnStateSource {
        val isReal = dataSourceRepository.preference.map { it == DataSourcePreference.REAL }.distinctUntilChanged()
        val simulated = FoehnRepository(
            store = InMemoryForecastCacheStore(),
            fetch = { sector -> simulatedFoehnPressure.series(sector, clock.nowMillis()) },
            enabled = combine(preferences.showFoehn, isReal) { showFoehn, real -> showFoehn && !real },
            nowMillis = clock::nowMillis,
            json = json,
        )
        return object : FoehnStateSource {
            override fun observe(latitude: Double, longitude: Double) = isReal.flatMapLatest { real ->
                (if (real) foehnRepository else simulated).observe(latitude, longitude)
            }

            // The built-in series never fails.
            override fun retryFailed() = foehnRepository.retryFailed()
            override fun retryAfterOffline() = foehnRepository.retryAfterOffline()
        }
    }
}
