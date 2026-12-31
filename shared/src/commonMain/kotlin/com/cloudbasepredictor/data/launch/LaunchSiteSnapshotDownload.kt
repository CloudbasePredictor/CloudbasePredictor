package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.forecast.isFatalRuntimeError
import com.cloudbasepredictor.data.remote.RemoteApiException
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

/** Public keys from the launch-sites repository, in SPKI format. */
val LAUNCH_SITE_PUBLIC_KEYS = listOf(
    "MCowBQYDK2VwAyEAO475iolHazDYUb6oIqd5yo4XnenKw2ZPzQdD1ADeDEs=",
    "MCowBQYDK2VwAyEAp3YMEB8K6hcoctFSjxZPMbMvrIrfx1NRFlyRk3/OuoA=",
)

fun interface LaunchSiteSignatureVerifier {
    suspend fun verify(baseUrl: String, manifest: ByteArray, signature: ByteArray): Boolean
}

/** One attempt per address, with the last working address first on subsequent requests. */
class LaunchSiteSnapshotDownload(
    httpClient: HttpClient,
    baseUrls: List<String>,
    private val verifier: LaunchSiteSignatureVerifier,
    private val sha256: suspend (ByteArray) -> String,
    private val configureRequest: HttpRequestBuilder.() -> Unit = {},
) {
    // Following redirects can split a manifest and its signature between hosts, or leak a host's validators.
    private val client = httpClient.config { followRedirects = false }
    private val addresses = baseUrls.map { it.trimEnd('/') + "/" }.distinct().also { require(it.isNotEmpty()) }
    private val addressMutex = Mutex()
    private var preferredAddress = addresses.first()
    private val manifestMutex = Mutex()
    private var cachedManifest: LaunchSiteSnapshotManifest? = null
    private var refreshRequested = false

    suspend fun <T> fromAvailableAddress(load: suspend (String) -> T): T {
        val first = addressMutex.withLock { preferredAddress }
        val ordered = listOf(first) + addresses.filterNot { it == first }
        var failure: Throwable? = null
        for (address in ordered) {
            val result = runCatching { load(address) }
            result.onSuccess {
                addressMutex.withLock { preferredAddress = address }
                return it
            }.onFailure {
                if (it is CancellationException || it.isFatalRuntimeError()) throw it
                failure = it
            }
        }
        throw checkNotNull(failure)
    }

    suspend fun loadManifest(fetch: suspend () -> LaunchSiteSnapshotManifest): LaunchSiteSnapshotManifest =
        manifestMutex.withLock {
            if (!refreshRequested) cachedManifest?.let { return@withLock it }
            cachedManifest = null
            refreshRequested = false
            fetch().also { cachedManifest = it }
        }

    suspend fun isManifestCurrent(manifest: LaunchSiteSnapshotManifest): Boolean = manifestMutex.withLock {
        !refreshRequested && (cachedManifest == null || cachedManifest === manifest)
    }

    suspend fun get(
        baseUrl: String,
        path: String,
        configure: HttpRequestBuilder.() -> Unit = {},
    ): HttpResponse = client.get(baseUrl + path) {
        configureRequest()
        configure()
    }

    /** Authenticate the exact response bytes before decoding any fields. */
    suspend fun readManifest(baseUrl: String, bytes: ByteArray, json: Json): LaunchSiteSnapshotManifest {
        val signature = get(baseUrl, MANIFEST_SIGNATURE_PATH).snapshotBytes()
        require(signature.size == SIGNATURE_BYTES && verifier.verify(baseUrl, bytes, signature)) {
            "The launch-site manifest signature is invalid."
        }
        return json.decodeFromString<LaunchSiteSnapshotManifest>(bytes.decodeToString()).requireUsable()
    }

    /** Refuse mismatched bytes. If neither host has this version, the next manifest load checks for a publication. */
    suspend fun loadFile(path: String, pattern: Regex, hash: String): ByteArray {
        require(pattern.matches(path)) { "Unexpected launch-site snapshot path." }
        var mismatch = false
        return runCatching {
            fromAvailableAddress { address ->
                get(address, path).snapshotBytes().also {
                    if (sha256(it) != hash) {
                        mismatch = true
                        throw IllegalArgumentException("The launch-site file $path does not match the manifest.")
                    }
                }
            }
        }.onFailure {
            if (mismatch && it !is CancellationException && !it.isFatalRuntimeError()) {
                manifestMutex.withLock {
                    val launches = cachedManifest?.launches
                    val listedTile = launches?.tiles?.any { it.path == path && it.sha256 == hash } == true
                    val listedName = listOfNotNull(launches?.names, launches?.otherNames)
                        .any { it.path == path && it.sha256 == hash }
                    if (listedTile || listedName) refreshRequested = true
                }
            }
        }.getOrThrow()
    }

    companion object {
        const val MANIFEST_PATH = "manifest.json"
        private const val MANIFEST_SIGNATURE_PATH = "manifest.json.sig"
        private const val SIGNATURE_BYTES = 64
    }
}

suspend fun HttpResponse.snapshotBytes(): ByteArray {
    if (!status.isSuccess()) {
        throw RemoteApiException(status.value, "Launch-site snapshot request returned HTTP ${status.value}.")
    }
    return bodyAsBytes()
}
