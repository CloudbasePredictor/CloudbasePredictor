package com.cloudbasepredictor.web.launch

import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotFile
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotManifest
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotSource
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotTile
import com.cloudbasepredictor.data.launch.LaunchSiteTileFile
import com.cloudbasepredictor.data.remote.RemoteApiException
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException

/**
 * Fetches the published launch-site database at [baseUrl] with the shared Cloudbase [HttpClient]; the browser
 * keeps the files in its HTTP cache.
 * The name index is requested only when [loadNameIndex] is called, on the first search.
 */
class KtorLaunchSiteSnapshotSource(
    private val httpClient: HttpClient,
    baseUrl: String,
) : LaunchSiteSnapshotSource {
    private val normalizedBaseUrl: String = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"

    override suspend fun loadManifest(): LaunchSiteSnapshotManifest {
        val response = httpClient.get("${normalizedBaseUrl}manifest.json")
        ensureSuccess(response)
        return response.body<LaunchSiteSnapshotManifest>().requireUsable()
    }

    override suspend fun loadTile(tile: LaunchSiteSnapshotTile): LaunchSiteTileFile {
        require(LaunchSiteSnapshotTile.PATH_PATTERN.matches(tile.path)) { "Unexpected launch-site tile path." }
        val response = httpClient.get("$normalizedBaseUrl${tile.path}")
        ensureSuccess(response)
        return response.body()
    }

    override suspend fun loadNameIndex(manifest: LaunchSiteSnapshotManifest?): LaunchSiteNameIndex? {
        val launches = manifest?.launches
        val index = LaunchSiteNameIndex.parse(loadText(launches?.names ?: return null))
        return launches.otherNames?.let {
            runCatching { index.withOtherNames(loadText(it)) }
                // Browser fetch failures can arrive as plain Errors.
                .onFailure { if (it is CancellationException) throw it }
                .getOrDefault(index)
        } ?: index
    }

    private suspend fun loadText(file: LaunchSiteSnapshotFile): String {
        require(LaunchSiteSnapshotFile.PATH_PATTERN.matches(file.path)) { "Unexpected launch-site name index path." }
        val response = httpClient.get("$normalizedBaseUrl${file.path}")
        ensureSuccess(response)
        return response.bodyAsText()
    }

    private fun ensureSuccess(response: HttpResponse) {
        if (!response.status.isSuccess()) {
            throw RemoteApiException(
                statusCode = response.status.value,
                message = "Launch-site snapshot request returned HTTP ${response.status.value}.",
            )
        }
    }
}
