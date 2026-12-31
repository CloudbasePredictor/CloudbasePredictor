package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.forecast.isFatalRuntimeError
import com.cloudbasepredictor.data.remote.RemoteApiException
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.Headers
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json
import kotlin.time.TimeSource

/** Public keys from the launch-sites repository, in SPKI format. */
val LAUNCH_SITE_PUBLIC_KEYS = listOf(
    "MCowBQYDK2VwAyEAO475iolHazDYUb6oIqd5yo4XnenKw2ZPzQdD1ADeDEs=",
    "MCowBQYDK2VwAyEAp3YMEB8K6hcoctFSjxZPMbMvrIrfx1NRFlyRk3/OuoA=",
)

fun interface LaunchSiteSignatureVerifier {
    suspend fun verify(baseUrl: String, manifest: ByteArray, signature: ByteArray): Boolean
}

private val clockStart = TimeSource.Monotonic.markNow()

/** One attempt per address, temporarily favoring the working mirror after the first address fails. */
class LaunchSiteSnapshotDownload(
    httpClient: HttpClient,
    baseUrls: List<String>,
    private val verifier: LaunchSiteSignatureVerifier,
    private val sha256: suspend (ByteArray) -> String,
    private val nowMillis: () -> Long = { clockStart.elapsedNow().inWholeMilliseconds },
    private val revalidate: HttpRequestBuilder.() -> Unit = {},
) {
    // Following redirects can split a manifest and its signature between hosts, or leak a host's validators.
    private val client = httpClient.config { followRedirects = false }
    private val addresses = baseUrls.map { it.trimEnd('/') + "/" }.distinct().also { require(it.isNotEmpty()) }
    private val addressMutex = Mutex()
    private var preferredAddress = addresses.first()
    private var leftFirstAt = 0L
    private val manifestStateMutex = Mutex()
    private val manifestRequestMutex = Mutex()
    private var cachedManifest: LaunchSiteSnapshotManifest? = null
    private var refreshRequested = false
    private var lastManifestRequest = 0L
    private val mismatchedFiles = HashSet<Pair<String, String>>()

    suspend fun <T> fromAvailableAddress(load: suspend (AddressAttempt) -> T): T {
        val primary = addresses.first()
        val first = addressMutex.withLock {
            if (nowMillis() - leftFirstAt < MIRROR_PREFERENCE_MILLIS) preferredAddress else primary
        }
        val ordered = listOf(first) + addresses.filterNot { it == first }
        var failure: Throwable? = null
        for ((index, address) in ordered.withIndex()) {
            val result = runCatching { load(AddressAttempt(address, index != ordered.lastIndex)) }
            result.onSuccess {
                addressMutex.withLock {
                    if (first == primary && address != primary) {
                        val now = nowMillis()
                        if (preferredAddress == primary || now - leftFirstAt >= MIRROR_PREFERENCE_MILLIS) {
                            leftFirstAt = now
                        }
                    }
                    preferredAddress = address
                }
                return it
            }.onFailure {
                if (it is CancellationException || it.isFatalRuntimeError()) throw it
                failure = it
            }
        }
        throw checkNotNull(failure)
    }

    suspend fun loadManifest(
        fetch: suspend (LaunchSiteSnapshotManifest?) -> LaunchSiteSnapshotManifest,
    ): LaunchSiteSnapshotManifest {
        if (!manifestRequestMutex.tryLock()) {
            return manifestStateMutex.withLock { cachedManifest }
                ?: manifestRequestMutex.withLock { requestManifest(fetch) }
        }
        return try {
            requestManifest(fetch)
        } finally {
            manifestRequestMutex.unlock()
        }
    }

    private suspend fun requestManifest(
        fetch: suspend (LaunchSiteSnapshotManifest?) -> LaunchSiteSnapshotManifest,
    ): LaunchSiteSnapshotManifest {
        val previous = manifestStateMutex.withLock {
            cachedManifest?.takeUnless { refreshDue() }?.let { return it }
            refreshRequested = false
            mismatchedFiles.clear()
            cachedManifest
        }
        val result = runCatching { fetch(previous) }
        return withContext(NonCancellable) {
            manifestStateMutex.withLock {
                val fresh = result.getOrElse {
                    refreshRequested = true
                    if (it is CancellationException || it.isFatalRuntimeError() || previous == null) throw it
                    return@withLock previous
                }
                (previous?.takeIf { it.publishedAt == fresh.publishedAt } ?: fresh).also { cachedManifest = it }
            }
        }
    }

    suspend fun isManifestCurrent(manifest: LaunchSiteSnapshotManifest): Boolean = manifestStateMutex.withLock {
        cachedManifest === manifest && (manifestRequestMutex.isLocked || !refreshDue())
    }

    private fun refreshDue(): Boolean =
        refreshRequested && nowMillis() - lastManifestRequest >= MANIFEST_REFRESH_MILLIS

    inner class AddressAttempt internal constructor(val address: String, private val shortTimeout: Boolean) {
        suspend fun get(
            path: String,
            afterMismatch: Boolean = false,
            configure: HttpRequestBuilder.() -> Unit = {},
        ): SnapshotResponse {
            if (path == MANIFEST_PATH) manifestStateMutex.withLock { lastManifestRequest = nowMillis() }
            val url = if (LAUNCH_TRANSLATION_PATH_PATTERN.matches(path)) {
                address.trimEnd('/').substringBeforeLast('/') + "/" + path.removePrefix("../")
            } else {
                address + path
            }
            val request = client.prepareGet(url) {
                if (path == MANIFEST_PATH || path == MANIFEST_SIGNATURE_PATH || afterMismatch) revalidate()
                configure()
            }
            val read = suspend {
                request.execute { response ->
                    val bytes = if (response.status.isSuccess()) {
                        val channel = response.bodyAsChannel()
                        val body = channel.readBuffer(MAX_RESPONSE_BYTES).readByteArray()
                        require(!channel.awaitContent()) { "Launch-site response exceeds $MAX_RESPONSE_BYTES bytes." }
                        body
                    } else {
                        ByteArray(0)
                    }
                    SnapshotResponse(response.status, response.headers, bytes)
                }
            }
            return if (shortTimeout) {
                withTimeoutOrNull(FIRST_REQUEST_TIMEOUT_MILLIS) { read() }
                    ?: throw HttpRequestTimeoutException(url, FIRST_REQUEST_TIMEOUT_MILLIS)
            } else {
                read()
            }
        }

        /** Authenticate the exact response bytes before decoding any fields. */
        suspend fun readManifest(bytes: ByteArray, json: Json): LaunchSiteSnapshotManifest {
            val signature = get(MANIFEST_SIGNATURE_PATH).snapshotBytes()
            require(signature.size == SIGNATURE_BYTES && verifier.verify(address, bytes, signature)) {
                "The launch-site manifest signature is invalid."
            }
            return json.decodeFromString<LaunchSiteSnapshotManifest>(bytes.decodeToString()).requireUsable()
        }
    }

    /** Refuse mismatched bytes and recheck the manifest after the publication has had time to settle. */
    suspend fun loadFile(path: String, pattern: Regex, hash: String): ByteArray {
        require(pattern.matches(path)) { "Unexpected launch-site snapshot path." }
        val key = path to hash
        manifestStateMutex.withLock {
            require(refreshDue() || key !in mismatchedFiles) {
                "Waiting to recheck the launch-site manifest for $path."
            }
        }
        var mismatches = 0
        return runCatching {
            fromAvailableAddress { attempt ->
                attempt.get(path, afterMismatch = mismatches > 0).snapshotBytes().also {
                    if (sha256(it) != hash) {
                        mismatches++
                        throw IllegalArgumentException("The launch-site file $path does not match the manifest.")
                    }
                }
            }
        }.onFailure {
            if (mismatches > 0 && it !is CancellationException && !it.isFatalRuntimeError()) {
                manifestStateMutex.withLock {
                    if (LAUNCH_TRANSLATION_PATH_PATTERN.matches(path)) {
                        refreshRequested = true
                    } else if (cachedManifest.listsFile(path, hash)) {
                        refreshRequested = true
                        if (mismatches == addresses.size && addresses.size > 1) mismatchedFiles += key
                    }
                }
            }
        }.getOrThrow()
    }

    companion object {
        const val MANIFEST_PATH = "manifest.json"
        private const val MANIFEST_SIGNATURE_PATH = "manifest.json.sig"
        private const val SIGNATURE_BYTES = 64
        private const val MAX_RESPONSE_BYTES = 10_000_000L
        private const val FIRST_REQUEST_TIMEOUT_MILLIS = 20_000L
        private const val MANIFEST_REFRESH_MILLIS = 300_000L
        private const val MIRROR_PREFERENCE_MILLIS = 600_000L
    }
}

private fun LaunchSiteSnapshotManifest?.listsFile(path: String, hash: String): Boolean {
    val launches = this?.launches ?: return true
    return launches.tiles.any { it.path == path && it.sha256 == hash } ||
        listOfNotNull(launches.names, launches.otherNames).any { it.path == path && it.sha256 == hash }
}

class SnapshotResponse(val status: HttpStatusCode, val headers: Headers, private val bytes: ByteArray) {
    fun snapshotBytes(): ByteArray {
        if (!status.isSuccess()) {
            throw RemoteApiException(status.value, "Launch-site snapshot request returned HTTP ${status.value}.")
        }
        return bytes
    }
}
