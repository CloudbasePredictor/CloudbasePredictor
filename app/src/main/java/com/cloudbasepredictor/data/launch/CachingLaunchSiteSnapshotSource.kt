package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.remote.ParaglidingEarthFeatureCollection
import com.cloudbasepredictor.data.remote.RemoteApiException
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Launch-site snapshot shipped in the APK, read by path relative to the snapshot root. */
fun interface BundledLaunchSiteSnapshot {
    fun read(relativePath: String): ByteArray?
}

/**
 * Android [LaunchSiteSnapshotSource]: reads the snapshot that the web app publishes on GitHub Pages
 * and keeps a copy on disk, so launch sites stay available offline and without ParaglidingEarth.
 *
 * - The manifest is fetched once per repository with a conditional request; when that fails, the
 *   newer of the stored and the bundled manifest is used.
 * - A tile is stored under its path and is current when its SHA-256 matches the manifest, so a new
 *   dataset invalidates exactly the tiles that changed. The APK carries a compact copy of every tile;
 *   it is used while the bundled manifest lists the same hash, which spares the download.
 * - Without network, a stored tile of an older dataset, then the bundled tile, is used instead.
 * - The name index (`names.tsv`) answers from a local copy at once, before any request; see [loadLocalNameIndex].
 *
 * Callers run this on an IO dispatcher. [refreshScope] outlives a screen (the application scope).
 */
class CachingLaunchSiteSnapshotSource(
    private val httpClient: HttpClient,
    private val json: Json,
    baseUrl: String,
    private val cacheDir: File,
    private val bundled: BundledLaunchSiteSnapshot,
    refreshScope: CoroutineScope,
) : LaunchSiteSnapshotSource {
    private val normalizedBaseUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
    private val manifestFile = File(cacheDir, MANIFEST_PATH)
    private val validatorsFile = File(cacheDir, VALIDATORS_PATH)

    private val nameIndexCache = LaunchSiteNameIndexCache(
        httpClient = httpClient,
        baseUrl = normalizedBaseUrl,
        cacheDir = cacheDir,
        bundled = bundled,
        bundledManifest = ::loadBundledManifest,
        publishedManifest = ::loadManifest,
        refreshScope = refreshScope,
    )
    private val manifestMutex = Mutex()
    private var fetchedManifest: LaunchSiteSnapshotManifest? = null
    private val bundledManifestMutex = Mutex()
    private var bundledManifestLoaded = false
    private var bundledManifest: LaunchSiteSnapshotManifest? = null

    /**
     * The published manifest, fetched at most once per process: callers (the repository and the background check
     * of the name index) share one load under [manifestMutex], so the manifest and its validators files are
     * written by one request only. A local fallback is not kept, so the next call asks the network again.
     */
    override suspend fun loadManifest(): LaunchSiteSnapshotManifest = manifestMutex.withLock {
        fetchedManifest?.let { return@withLock it }
        val stored = readOrNull(manifestFile)?.let { json.decodeOrNull(LaunchSiteSnapshotManifest.serializer(), it) }
        try {
            fetchManifest(stored).also { fetchedManifest = it }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: IOException) {
            offlineManifest(stored, error)
        } catch (error: RemoteApiException) {
            offlineManifest(stored, error)
        } catch (error: IllegalArgumentException) {
            offlineManifest(stored, error)
        }
    }

    override suspend fun loadTile(tile: LaunchSiteSnapshotTile): ParaglidingEarthFeatureCollection {
        require(TILE_PATH_PATTERN.matches(tile.path)) { "Unexpected launch-site tile path." }
        return loadSnapshotFile(
            path = tile.path,
            sha256 = tile.sha256,
            bundledSha256 = { loadBundledManifest()?.tiles?.firstOrNull { it.path == tile.path }?.sha256 },
            parse = { json.decodeOrNull(ParaglidingEarthFeatureCollection.serializer(), it) },
        )
    }

    /** See [LaunchSiteNameIndexCache.load]. */
    override suspend fun loadNameIndex(file: LaunchSiteNameIndexFile?): LaunchSiteNameIndex? = nameIndexCache.load(file)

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
    ): T {
        return try {
            val response = httpClient.get("$normalizedBaseUrl$path")
            ensureSuccess(response)
            val bytes = response.bodyAsBytes()
            val parsed = requireNotNull(parse(bytes)) { "Launch-site snapshot file $path is unreadable." }
            // A file from another dataset (the site changed mid-session) serves this request only; storing
            // it would never match the manifest and force a download each time.
            if (sha256(bytes) == sha256) writeAtomically(storedFile, bytes)
            parsed
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: IOException) {
            offlineFile(path, stored, error, parse)
        } catch (error: RemoteApiException) {
            offlineFile(path, stored, error, parse)
        } catch (error: IllegalArgumentException) {
            offlineFile(path, stored, error, parse)
        }
    }

    private suspend fun fetchManifest(stored: LaunchSiteSnapshotManifest?): LaunchSiteSnapshotManifest {
        val validators = if (stored != null) readOrNull(validatorsFile)?.decodeToString()?.lines() else null
        val response = httpClient.get("${normalizedBaseUrl}$MANIFEST_PATH") {
            validators?.getOrNull(ETAG_LINE)?.takeIf(String::isNotBlank)?.let { header(HttpHeaders.IfNoneMatch, it) }
            validators?.getOrNull(LAST_MODIFIED_LINE)?.takeIf(String::isNotBlank)
                ?.let { header(HttpHeaders.IfModifiedSince, it) }
        }
        if (response.status == HttpStatusCode.NotModified && stored != null) return stored
        ensureSuccess(response)
        val bytes = response.bodyAsBytes()
        val manifest = json.decodeFromString(LaunchSiteSnapshotManifest.serializer(), bytes.decodeToString())
        require(manifest.tiles.isNotEmpty()) { "Launch-site manifest lists no tiles." }
        // Validators only describe a stored manifest: a failed write must not earn a 304 later.
        validatorsFile.delete()
        if (writeAtomically(manifestFile, bytes)) {
            val etag = response.headers[HttpHeaders.ETag].orEmpty()
            val lastModified = response.headers[HttpHeaders.LastModified].orEmpty()
            writeAtomically(validatorsFile, "$etag\n$lastModified".encodeToByteArray())
        }
        return manifest
    }

    private suspend fun offlineManifest(
        stored: LaunchSiteSnapshotManifest?,
        error: Exception,
    ): LaunchSiteSnapshotManifest {
        val fallback = listOfNotNull(stored, loadBundledManifest()).maxByOrNull { it.generatedAt }
        if (fallback == null) throw error
        Timber.w(error, "Using the local launch-site manifest")
        return fallback
    }

    private fun <T : Any> offlineFile(
        path: String,
        stored: ByteArray?,
        error: Exception,
        parse: (ByteArray) -> T?,
    ): T {
        val fallback = stored?.let(parse) ?: bundled.read(path)?.let(parse) ?: throw error
        Timber.w(error, "Using a local launch-site snapshot file")
        return fallback
    }

    private suspend fun loadBundledManifest(): LaunchSiteSnapshotManifest? = bundledManifestMutex.withLock {
        if (!bundledManifestLoaded) {
            bundledManifest = bundled.read(MANIFEST_PATH)
                ?.let { json.decodeOrNull(LaunchSiteSnapshotManifest.serializer(), it) }
            bundledManifestLoaded = true
        }
        bundledManifest
    }

    companion object {
        const val PUBLISHED_SNAPSHOT_URL =
            "https://cloudbasepredictor.github.io/CloudbasePredictor/data/launch-sites/"
        const val BUNDLED_ASSET_DIRECTORY = "launch-sites"

        private const val MANIFEST_PATH = "manifest.json"
        private const val VALIDATORS_PATH = "manifest.validators"
        private const val ETAG_LINE = 0
        private const val LAST_MODIFIED_LINE = 1
        private val TILE_PATH_PATTERN = Regex("""tiles/\d{1,3}/\d{1,3}\.json""")
    }
}

internal fun ensureSuccess(response: HttpResponse) {
    if (!response.status.isSuccess()) {
        throw RemoteApiException(
            statusCode = response.status.value,
            message = "Launch-site snapshot request returned HTTP ${response.status.value}.",
        )
    }
}

internal fun readOrNull(file: File): ByteArray? =
    runCatching { file.takeIf(File::isFile)?.readBytes() }.rethrowError().getOrNull()

/** Only exceptions mean an unusable file; an [Error] such as [OutOfMemoryError] must not be hidden. */
private fun <T : Any> Json.decodeOrNull(serializer: KSerializer<T>, bytes: ByteArray): T? =
    runCatching { decodeFromString(serializer, bytes.decodeToString()) }
        .rethrowError()
        .getOrNull()

private fun <T> Result<T>.rethrowError(): Result<T> = onFailure { if (it is Error) throw it }

/** Replaces [file] with [bytes]; returns false, leaving no partial file, when that fails. */
internal fun writeAtomically(file: File, bytes: ByteArray): Boolean {
    val stored = runCatching {
        file.parentFile?.mkdirs()
        val temporary = File(file.parentFile, "${file.name}.tmp")
        temporary.writeBytes(bytes)
        temporary.renameTo(file).also { renamed -> if (!renamed) temporary.delete() }
    }.rethrowError().onFailure { error -> Timber.w(error, "Could not store a launch-site snapshot file") }
    return stored.getOrDefault(false)
}

internal fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
