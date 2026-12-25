package com.cloudbasepredictor.di

import android.content.Context
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.datasource.DataSourceRepository
import com.cloudbasepredictor.data.foehn.FoehnRepository
import com.cloudbasepredictor.data.forecast.ForecastCacheStore
import com.cloudbasepredictor.data.forecast.ModelRunLookup
import com.cloudbasepredictor.data.forecast.ModelRunRepository
import com.cloudbasepredictor.data.launch.BundledLaunchSiteSnapshot
import com.cloudbasepredictor.data.launch.CachingLaunchSiteSnapshotSource
import com.cloudbasepredictor.data.launch.StaticLaunchSiteRepository
import com.cloudbasepredictor.data.local.DatabaseErrorManager
import com.cloudbasepredictor.data.local.DatabaseGuardedForecastCacheStore
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.remote.KtorModelRunApi
import com.cloudbasepredictor.data.remote.KtorOpenMeteoApi
import com.cloudbasepredictor.data.remote.OpenMeteoApi
import com.cloudbasepredictor.data.remote.OpenMeteoRemoteDataSource
import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import com.cloudbasepredictor.data.storage.SharedPreferencesKeyValueStorage
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.data.time.AppClock
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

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
    fun provideHttpClient(json: Json): HttpClient {
        return createCloudbaseHttpClient(
            jsonConfiguration = json,
            userAgent = cloudbasePredictorUserAgent(),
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
                httpClient = httpClient,
                json = json,
                baseUrl = CachingLaunchSiteSnapshotSource.PUBLISHED_SNAPSHOT_URL,
                cacheDir = File(context.cacheDir, CachingLaunchSiteSnapshotSource.BUNDLED_ASSET_DIRECTORY),
                bundled = bundled,
            ),
        )
    }

    @Provides
    @SingleIn(AppScope::class)
    fun provideOpenMeteoRemoteDataSource(
        openMeteoApi: OpenMeteoApi,
    ): OpenMeteoRemoteDataSource = OpenMeteoRemoteDataSource(openMeteoApi)

    @Provides
    @SingleIn(AppScope::class)
    fun provideTerrainHeightsRepository(
        context: Context,
        remoteDataSource: OpenMeteoRemoteDataSource,
        placeRepository: PlaceRepository,
        @ApplicationScope scope: CoroutineScope,
    ): TerrainHeightsRepository = TerrainHeightsRepository(
        storage = SharedPreferencesKeyValueStorage(
            context.getSharedPreferences("terrain_heights", Context.MODE_PRIVATE),
        ),
        fetch = remoteDataSource::getTerrainHeights,
        favoritePlaces = { placeRepository.observeFavoritePlaces().first() },
        scope = scope,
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
}
