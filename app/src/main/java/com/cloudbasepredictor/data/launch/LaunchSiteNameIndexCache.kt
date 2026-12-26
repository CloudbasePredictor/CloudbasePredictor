package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.remote.RemoteApiException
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
 */
internal class LaunchSiteNameIndexCache(
    private val httpClient: HttpClient,
    private val baseUrl: String,
    private val cacheDir: File,
    private val bundled: BundledLaunchSiteSnapshot,
    private val bundledEntry: suspend () -> LaunchSiteNameIndexFile?,
    private val refreshScope: CoroutineScope,
) {
    private val nameIndexRefreshRunning = AtomicBoolean(false)

    /**
     * Local first: the stored or bundled index the manifest names; else any stored or bundled index at once,
     * while the published one is downloaded in [refreshScope] for the next load; a download only when no local
     * index exists. A manifest without an index (stored by an older app version) gets the bundled one.
     */
    suspend fun load(file: LaunchSiteNameIndexFile?): LaunchSiteNameIndex? {
        require(file == null || LaunchSiteNameIndexFile.PATH_PATTERN.matches(file.path)) {
            "Unexpected launch-site name index path."
        }
        val storedFile = File(cacheDir, file?.path ?: NAME_INDEX_PATH)
        val stored = readOrNull(storedFile)
        val bundledFile = bundledEntry()
        currentIndex(file, stored, bundledFile)?.let { return it }
        val local = stored?.let { parseIndexOrNull(it) } ?: bundledFile?.let { bundledIndex(it.path) }
        return when {
            local != null -> local.also { if (file != null) refreshNameIndexLater(file, storedFile) }
            file != null -> downloadNameIndex(file, storedFile)
            else -> null
        }
    }

    /** The stored or bundled copy of exactly the file the manifest names. */
    private suspend fun currentIndex(
        file: LaunchSiteNameIndexFile?,
        stored: ByteArray?,
        bundledFile: LaunchSiteNameIndexFile?,
    ): LaunchSiteNameIndex? {
        file ?: return null
        return stored?.takeIf { sha256(it) == file.sha256 }?.let { parseIndexOrNull(it) }
            ?: bundledFile?.takeIf { it.sha256 == file.sha256 }?.let { bundledIndex(it.path) }
    }

    private fun refreshNameIndexLater(file: LaunchSiteNameIndexFile, storedFile: File) {
        if (!nameIndexRefreshRunning.compareAndSet(false, true)) return
        refreshScope.launch {
            try {
                downloadNameIndex(file, storedFile)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: IOException) {
                Timber.w(error, "Could not refresh the launch-site name index")
            } catch (error: RemoteApiException) {
                Timber.w(error, "Could not refresh the launch-site name index")
            } catch (error: IllegalArgumentException) {
                Timber.w(error, "Could not refresh the launch-site name index")
            } finally {
                nameIndexRefreshRunning.set(false)
            }
        }
    }

    /** Downloads and checks the index; stores it when it is the file the manifest names. Throws on failure. */
    private suspend fun downloadNameIndex(file: LaunchSiteNameIndexFile, storedFile: File): LaunchSiteNameIndex {
        val response = httpClient.get("$baseUrl${file.path}")
        ensureSuccess(response)
        val bytes = response.bodyAsBytes()
        // A captive portal or an error page answered with HTTP 200 fails here and is never stored.
        val index = LaunchSiteNameIndex.parse(bytes.decodeToString())
        if (sha256(bytes) == file.sha256) writeAtomically(storedFile, bytes)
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
    }
}
