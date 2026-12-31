package com.cloudbasepredictor.web.launch

import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotDownload
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotDownload.Companion.MANIFEST_PATH
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotFile
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotManifest
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotSource
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotTile
import com.cloudbasepredictor.data.launch.LaunchSiteTileFile
import com.cloudbasepredictor.data.launch.snapshotBytes
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

/** Reads authenticated launch-site data from either address, with files kept in the browser's HTTP cache. */
class KtorLaunchSiteSnapshotSource(
    private val download: LaunchSiteSnapshotDownload,
    private val json: Json,
) : LaunchSiteSnapshotSource {
    // Accessed only under the download's manifest lock, including during a refresh.
    private var latest: LaunchSiteSnapshotManifest? = null

    override suspend fun loadManifest(): LaunchSiteSnapshotManifest = download.loadManifest {
        val previous = latest
        var sawOlderManifest = false
        runCatching {
            download.fromAvailableAddress { address ->
                val bytes = download.get(address, MANIFEST_PATH).snapshotBytes()
                download.readManifest(address, bytes, json).also {
                    if (previous != null && it.publishedAt < previous.publishedAt) {
                        sawOlderManifest = true
                        throw IllegalArgumentException("The launch-site manifest is older than the local copy.")
                    }
                }
            }
        }.getOrElse {
            if (it is CancellationException || !sawOlderManifest || previous == null) throw it
            previous
        }.also { latest = it }
    }

    override suspend fun isManifestCurrent(manifest: LaunchSiteSnapshotManifest): Boolean =
        download.isManifestCurrent(manifest)

    override suspend fun loadTile(tile: LaunchSiteSnapshotTile): LaunchSiteTileFile =
        json.decodeFromString(
            download.loadFile(tile.path, LaunchSiteSnapshotTile.PATH_PATTERN, tile.sha256).decodeToString(),
        )

    /** Only the first search needs the name files; a missing other-names file leaves verified primary names usable. */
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

    private suspend fun loadText(file: LaunchSiteSnapshotFile): String =
        download.loadFile(file.path, LaunchSiteSnapshotFile.PATH_PATTERN, file.sha256).decodeToString()
}
