package com.cloudbasepredictor.web.launch

import com.cloudbasepredictor.data.launch.LAUNCH_TRANSLATION_PATH_PATTERN
import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotDownload
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotDownload.Companion.MANIFEST_PATH
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotFile
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotManifest
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotSource
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotTile
import com.cloudbasepredictor.data.launch.LaunchSiteTileFile
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

/** Reads authenticated launch-site data from either address, with files kept in the browser's HTTP cache. */
class KtorLaunchSiteSnapshotSource(
    private val download: LaunchSiteSnapshotDownload,
    private val json: Json,
) : LaunchSiteSnapshotSource {
    override suspend fun loadManifest(): LaunchSiteSnapshotManifest = download.loadManifest { previous ->
        download.fromAvailableAddress { attempt ->
            val bytes = attempt.get(MANIFEST_PATH).snapshotBytes()
            attempt.readManifest(bytes, json).also {
                require(previous == null || it.publishedAt >= previous.publishedAt) {
                    "The launch-site manifest is older than the local copy."
                }
            }
        }
    }

    override suspend fun isManifestCurrent(manifest: LaunchSiteSnapshotManifest): Boolean =
        download.isManifestCurrent(manifest)

    override suspend fun loadTile(tile: LaunchSiteSnapshotTile): LaunchSiteTileFile =
        json.decodeFromString(
            download.loadFile(tile.path, LaunchSiteSnapshotTile.PATH_PATTERN, tile.sha256).decodeToString(),
        )

    override suspend fun <T : Any> loadTranslationFile(
        file: LaunchSiteSnapshotFile,
        localOnly: Boolean,
        parse: (ByteArray) -> T,
    ): T? = if (localOnly) null else parse(download.loadFile(file.path, LAUNCH_TRANSLATION_PATH_PATTERN, file.sha256))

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
