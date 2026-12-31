package com.cloudbasepredictor

import android.app.Application
import androidx.annotation.VisibleForTesting
import com.cloudbasepredictor.di.AppGraph
import com.cloudbasepredictor.di.cloudbasePredictorUserAgentInterceptor
import dev.zacsweers.metro.createGraphFactory
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil
import timber.log.Timber

class CloudbasePredictorApplication : Application() {

    /** Tests replace it to start the app again on the stored data. */
    lateinit var appGraph: AppGraph
        @VisibleForTesting internal set

    override fun onCreate() {
        super.onCreate()
        appGraph = createGraphFactory<AppGraph.Factory>().create(applicationContext)

        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }

        // Enable MapLibre ambient tile cache (200 MB).
        MapLibre.getInstance(this)
        configureMapLibreHttpClient()

        org.maplibre.android.offline.OfflineManager.getInstance(this)
            .setMaximumAmbientCacheSize(
                200L * 1024 * 1024,
                object : org.maplibre.android.offline.OfflineManager.FileSourceCallback {
                    override fun onSuccess() {
                        Timber.d("Ambient tile cache set to 200 MB")
                    }
                    override fun onError(message: String) {
                        Timber.e("Failed to set ambient cache size: %s", message)
                    }
                },
            )

        // Back up stored chart heights even if no forecast is opened in this session.
        appGraph.forecastChartViewportStore
        appGraph.legacyDatabaseCleanup.schedule()
    }

    private fun configureMapLibreHttpClient() {
        HttpRequestUtil.setOkHttpClient(
            OkHttpClient.Builder()
                .dispatcher(mapLibreDispatcher())
                .addInterceptor(cloudbasePredictorUserAgentInterceptor())
                .build(),
        )
    }

    private fun mapLibreDispatcher(): Dispatcher {
        return Dispatcher().apply {
            maxRequestsPerHost = MAP_LIBRE_MAX_REQUESTS_PER_HOST
        }
    }

    private companion object {
        // Raise the per-host cap from OkHttp's default of 5 so MapLibre can fetch tiles in parallel.
        const val MAP_LIBRE_MAX_REQUESTS_PER_HOST = 20
    }
}
