package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotDownload.Companion.MANIFEST_PATH
import com.cloudbasepredictor.data.storage.readOrNull
import com.cloudbasepredictor.data.storage.rethrowError
import com.cloudbasepredictor.data.storage.writeAtomically
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import java.security.MessageDigest

/** Launch-site snapshot shipped in the APK, read by path relative to the snapshot root. */
fun interface BundledLaunchSiteSnapshot {
    fun read(relativePath: String): ByteArray?
}

/**
 * Android [LaunchSiteSnapshotSource]: reads the published launch-site database and keeps a copy on disk, so
 * launch sites stay available offline.
 *
 * - The manifest is fetched with per-address validators and checked before it is stored. The newer
 *   of the stored and bundled copies is used when neither address has a usable manifest.
 * - A tile is stored under its path and is current when its SHA-256 matches the manifest, so a new
 *   dataset invalidates exactly the tiles that changed. The APK has every tile or, after a build
 *   without the launch sites, none; its copy is used while the bundled manifest lists the same hash,
 *   which spares the download.
 * - Without network, a stored tile of an older dataset, then the bundled tile, is used instead.
 * - If neither address has a file matching the current manifest, a hash mismatch schedules a manifest refresh
 *   at least five minutes after the last request.
 * - The name index answers from a local copy at once, before any request. See [loadLocalNameIndex].
 *
 * Callers run this on an IO dispatcher. [refreshScope] outlives a screen (the application scope).
 * [retiredCacheDir] is the cache of an earlier format, which is deleted.
 */
class CachingLaunchSiteSnapshotSource(
    private val download: LaunchSiteSnapshotDownload,
    private val json: Json,
    private val cacheDir: File,
    private val bundled: BundledLaunchSiteSnapshot,
    refreshScope: CoroutineScope,
    private val retiredCacheDir: File? = null,
) : LaunchSiteSnapshotSource {
    private val manifestFile = File(cacheDir, MANIFEST_PATH)
    private val validatorsFile = File(cacheDir, VALIDATORS_PATH)

    private val nameIndexCache = LaunchSiteNameIndexCache(
        download = download,
        cacheDir = cacheDir,
        bundled = bundled,
        bundledManifest = ::loadBundledManifest,
        publishedManifest = ::loadManifest,
        refreshScope = refreshScope,
    )
    private val tileWriteMutex = Mutex()
    private val bundledManifestMutex = Mutex()
    private var bundledManifestLoaded = false
    private var bundledManifest: LaunchSiteSnapshotManifest? = null

    override suspend fun loadManifest(): LaunchSiteSnapshotManifest = download.loadManifest { previous ->
        retiredCacheDir?.deleteRecursively()
        runCatching { fetchManifest(previous) }.rethrowError().getOrElse { error ->
            if (error is CancellationException || previous != null) throw error
            val stored = readOrNull(manifestFile)?.let { json.decodeManifestOrNull(it) }
            val fallback = listOfNotNull(stored, loadBundledManifest()).maxByOrNull { it.publishedAt }
                ?: throw error
            Timber.w(error, "Using the local launch-site manifest")
            fallback
        }
    }

    override suspend fun isManifestCurrent(manifest: LaunchSiteSnapshotManifest): Boolean =
        download.isManifestCurrent(manifest)

    override suspend fun loadTile(tile: LaunchSiteSnapshotTile): LaunchSiteTileFile {
        require(LaunchSiteSnapshotTile.PATH_PATTERN.matches(tile.path)) { "Unexpected launch-site tile path." }
        return loadSnapshotFile(
            path = tile.path,
            sha256 = tile.sha256,
            bundledSha256 = { loadBundledManifest()?.launches?.tiles?.firstOrNull { it.path == tile.path }?.sha256 },
            parse = { json.decodeOrNull(LaunchSiteTileFile.serializer(), it) },
        )
    }

    /** See [LaunchSiteNameIndexCache.load]. */
    override suspend fun loadNameIndex(manifest: LaunchSiteSnapshotManifest?): LaunchSiteNameIndex? =
        nameIndexCache.load(manifest)

    /** See [LaunchSiteNameIndexCache.loadLocal]. */
    override suspend fun loadLocalNameIndex(): LaunchSiteNameIndex? = nameIndexCache.loadLocal()

    private suspend fun <T : Any> loadSnapshotFile(
        path: String,
        sha256: String,
        bundledSha256: suspend () -> String?,
        parse: (ByteArray) -> T?,
    ): T {
        val storedFile = File(cacheDir, path)
        val stored = readOrNull(storedFile)
        val current = stored?.takeIf { sha256(it) == sha256 }?.let(parse)
            ?: if (bundledSha256() == sha256) bundled.read(path)?.let(parse) else null
        return current ?: downloadFile(path, sha256, storedFile, stored, parse)
    }

    private suspend fun <T : Any> downloadFile(
        path: String,
        sha256: String,
        storedFile: File,
        stored: ByteArray?,
        parse: (ByteArray) -> T?,
    ): T = runCatching {
        val bytes = download.loadFile(path, LaunchSiteSnapshotTile.PATH_PATTERN, sha256)
        val parsed = requireNotNull(parse(bytes)) { "Launch-site snapshot file $path is unreadable." }
        tileWriteMutex.withLock { writeAtomically(storedFile, bytes) }
        parsed
    }.rethrowError().getOrElse { error ->
        if (error is CancellationException) throw error
        val fallback = stored?.let(parse) ?: bundled.read(path)?.let(parse) ?: throw error
        Timber.w(error, "Using a local launch-site snapshot file")
        fallback
    }

    private suspend fun fetchManifest(previous: LaunchSiteSnapshotManifest?): LaunchSiteSnapshotManifest {
        val storedBytes = readOrNull(manifestFile)
        val stored = storedBytes?.let { json.decodeManifestOrNull(it) }
        val newest = listOfNotNull(previous, stored, loadBundledManifest()).maxByOrNull { it.publishedAt }
        val validators = storedBytes?.takeIf { stored != null }?.let(::readValidators)
        return download.fromAvailableAddress { attempt ->
            val address = attempt.address
            val conditional = validators?.takeIf { it.address == address }
            val response = attempt.get(MANIFEST_PATH) {
                conditional?.etag?.let { header(HttpHeaders.IfNoneMatch, it) }
                conditional?.lastModified?.let { header(HttpHeaders.IfModifiedSince, it) }
            }
            if (response.status == HttpStatusCode.NotModified && stored != null && conditional != null) {
                return@fromAvailableAddress stored.requireAtLeastAsNewAs(newest)
            }
            val bytes = response.snapshotBytes()
            val manifest = attempt.readManifest(bytes, json).requireAtLeastAsNewAs(newest)
            if (writeAtomically(manifestFile, bytes)) {
                val validatorsText = listOf(
                    address,
                    sha256(bytes),
                    response.headers[HttpHeaders.ETag].orEmpty(),
                    response.headers[HttpHeaders.LastModified].orEmpty(),
                ).joinToString("\n")
                writeAtomically(validatorsFile, validatorsText.encodeToByteArray())
            }
            manifest
        }
    }

    private fun readValidators(bytes: ByteArray): ManifestValidators? {
        val lines = readOrNull(validatorsFile)?.decodeToString()?.lines()
            ?.takeIf { it.size == VALIDATOR_LINES && it[HASH_LINE] == sha256(bytes) } ?: return null
        val etag = lines[ETAG_LINE].takeIf(String::isNotBlank)
        val lastModified = lines[LAST_MODIFIED_LINE].takeIf(String::isNotBlank)
        return if (etag == null && lastModified == null) null else ManifestValidators(lines.first(), etag, lastModified)
    }

    private data class ManifestValidators(val address: String, val etag: String?, val lastModified: String?)

    private fun LaunchSiteSnapshotManifest.requireAtLeastAsNewAs(local: LaunchSiteSnapshotManifest?) = apply {
        require(local == null || publishedAt >= local.publishedAt) {
            "The launch-site manifest is older than the local copy."
        }
    }

    private suspend fun loadBundledManifest(): LaunchSiteSnapshotManifest? = bundledManifestMutex.withLock {
        if (!bundledManifestLoaded) {
            bundledManifest = bundled.read(MANIFEST_PATH)?.let { json.decodeManifestOrNull(it) }
            bundledManifestLoaded = true
        }
        bundledManifest
    }

    companion object {
        const val BUNDLED_ASSET_DIRECTORY = "launch-sites"
        const val CACHE_DIRECTORY = "launch-sites-v2"

        /** The cache of the versions that read format 1. */
        const val RETIRED_CACHE_DIRECTORY = "launch-sites"

        private const val VALIDATORS_PATH = "manifest.validators"
        private const val VALIDATOR_LINES = 4
        private const val HASH_LINE = 1
        private const val ETAG_LINE = 2
        private const val LAST_MODIFIED_LINE = 3
    }
}

private fun Json.decodeManifestOrNull(bytes: ByteArray): LaunchSiteSnapshotManifest? =
    runCatching { decodeFromString(LaunchSiteSnapshotManifest.serializer(), bytes.decodeToString()).requireUsable() }
        .rethrowError()
        .getOrNull()

private fun <T : Any> Json.decodeOrNull(serializer: KSerializer<T>, bytes: ByteArray): T? =
    runCatching { decodeFromString(serializer, bytes.decodeToString()) }
        .rethrowError()
        .getOrNull()

internal fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
