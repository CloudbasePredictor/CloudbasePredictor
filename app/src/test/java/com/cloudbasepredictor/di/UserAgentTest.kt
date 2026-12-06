package com.cloudbasepredictor.di

import com.cloudbasepredictor.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class UserAgentTest {
    @Test
    fun cloudbasePredictorUserAgent_identifiesAppBuildAndPublicProjectUrl() {
        val platform = if (BuildConfig.DEBUG) "Android-debug" else "Android"

        assertEquals(
            "CloudbasePredictor/${BuildConfig.VERSION_NAME} " +
                "($platform; +https://github.com/CloudbasePredictor/CloudbasePredictor)",
            cloudbasePredictorUserAgent(),
        )
    }

    @Test
    fun cloudbasePredictorUserAgentInterceptor_replacesExistingUserAgentHeader() {
        val originalRequest = Request.Builder()
            .url("https://example.com/tiles/0/0/0.png")
            .header("User-Agent", "MapLibre/12.0.1")
            .build()
        val client = OkHttpClient.Builder()
            .addInterceptor(cloudbasePredictorUserAgentInterceptor())
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(204)
                    .message("No Content")
                    .body("".toResponseBody())
                    .build()
            }
            .build()

        client.newCall(originalRequest).execute().use { response ->
            assertEquals(
                listOf(cloudbasePredictorUserAgent()),
                response.request.headers("User-Agent"),
            )
        }
    }
}
