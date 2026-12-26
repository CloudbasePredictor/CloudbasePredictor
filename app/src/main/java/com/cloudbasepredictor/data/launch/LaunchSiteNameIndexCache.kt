package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.data.storage.readOrNull
import com.cloudbasepredictor.data.storage.writeAtomically
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The name index part of [CachingLaunchSiteSnapshotSource]: a stored copy, the APK's copy and the published file
 * at [baseUrl], with the local copies first so search never waits for the network when one exists.
 *
 * The stored copy keeps the `generatedAt` of the manifest it was downloaded for next to it, so the newer of the
 * stored and the bundled copy wins: after an app update the APK's index can be newer than the stored one.
 */
internal class LaunchSiteNameIndexCache(
    private val httpClient: HttpClient,
    private val baseUrl: String,
    cacheDir: File,
    private val bundled: BundledLaunchSiteSnapshot,
    private val bundledManifest: suspend () -> LaunchSiteSnapshotManifest?,
    private val publishedManifest: suspend () -> LaunchSiteSnapshotManifest,
    private val refreshScope: CoroutineScope,
) {
    private val refreshRunning = AtomicBoolean(false)
    private val storedFile = File(cacheDir, NAME_INDEX_PATH)
    private val storedDateFile = File(cacheDir, NAME_INDEX_DATE_PATH)

    /**
     * The newer of the stored and the bundled index at once, without any request; null when there is neither.
     * With a local copy the published manifest is then asked for in [refreshScope], and a newer published index
     * is stored for the next start.
     */
    suspend fun loadLocal(): LaunchSiteNameIndex? = newestLocal()?.also { refreshLater() }

    private suspend fun newestLocal(): LaunchSiteNameIndex? {
        val bundledManifest = bundledManifest()
        val bundledPath = bundledManifest?.nameIndex?.path
        val storedDate = readOrNull(storedDateFile)?.decodeToString().orEmpty()
        val storedFirst = storedDate > bundledManifest?.generatedAt.orEmpty()
        val stored = suspend { readOrNull(storedFile)?.let { parseIndexOrNull(it) } }
        val bundledIndex = suspend { bundledPath?.let { bundledIndex(it) } }
        return if (storedFirst) stored() ?: bundledIndex() else bundledIndex() ?: stored()
    }

    /**
     * Downloads the index [manifest] names when no local copy is that file, for the next start; stores it with
     * the manifest's date. Throws on a failed or unusable download.
     */
    private suspend fun refresh(manifest: LaunchSiteSnapshotManifest) {
        val file = manifest.nameIndex?.takeIf { LaunchSiteNameIndexFile.PATH_PATTERN.matches(it.path) } ?: return
        val storedSha = readOrNull(storedFile)?.let(::sha256)
        val bundledSha = bundledManifest()?.nameIndex?.sha256
        if (file.sha256 == storedSha || file.sha256 == bundledSha) return
        download(file, manifest.generatedAt)
    }

    /**
     * The index the manifest entry [file] names: a local copy of exactly that file, else the newest local copy,
     * else a download. Used only when [loadLocal] found nothing.
     */
    suspend fun load(file: LaunchSiteNameIndexFile?): LaunchSiteNameIndex? {
        require(file == null || LaunchSiteNameIndexFile.PATH_PATTERN.matches(file.path)) {
            "Unexpected launch-site name index path."
        }
        return newestLocal() ?: file?.let { download(it, generatedAt = "") }
    }

    private fun refreshLater() {
        if (!refreshRunning.compareAndSet(false, true)) return
        refreshScope.launch {
            try {
                refresh(publishedManifest())
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: IOException) {
                Timber.w(error, "Could not refresh the launch-site name index")
            } catch (error: RemoteApiException) {
                Timber.w(error, "Could not refresh the launch-site name index")
            } catch (error: IllegalArgumentException) {
                Timber.w(error, "Could not refresh the launch-site name index")
            } finally {
                refreshRunning.set(false)
            }
        }
    }

    /** Downloads and checks the index; stores it when it is the file the manifest names. Throws on failure. */
    private suspend fun download(file: LaunchSiteNameIndexFile, generatedAt: String): LaunchSiteNameIndex {
        val response = httpClient.get("$baseUrl${file.path}")
        ensureSuccess(response)
        val bytes = response.bodyAsBytes()
        // A captive portal or an error page answered with HTTP 200 fails here and is never stored.
        val index = LaunchSiteNameIndex.parse(bytes.decodeToString())
        if (sha256(bytes) == file.sha256) {
            // No date is better than the date of another file: without one the stored copy counts as oldest.
            storedDateFile.delete()
            if (!writeAtomically(storedFile, bytes)) return index
            writeAtomically(storedDateFile, generatedAt.encodeToByteArray())
        }
        return index
    }

    private suspend fun bundledIndex(path: String): LaunchSiteNameIndex? =
        bundled.read(path)?.let { parseIndexOrNull(it) }

    private suspend fun parseIndexOrNull(bytes: ByteArray): LaunchSiteNameIndex? = try {
        LaunchSiteNameIndex.parse(bytes.decodeToString())
    } catch (error: IllegalArgumentException) {
        Timber.w(error, "Ignoring an unreadable launch-site name index")
        null
    }

    private companion object {
        const val NAME_INDEX_PATH = "names.tsv"
        const val NAME_INDEX_DATE_PATH = "names.generatedAt"
    }
}
