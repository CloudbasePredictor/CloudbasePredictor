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
 * The name index part of [CachingLaunchSiteSnapshotSource]: a stored copy, the APK's copy and the published
 * files at [baseUrl], the names and the other names, with the local copies first so search never waits for the network
 * when one exists.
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
    private val storedNames = File(cacheDir, NAMES_PATH)
    private val storedOtherNames = File(cacheDir, OTHER_NAMES_PATH)
    private val storedDateFile = File(cacheDir, NAMES_DATE_PATH)

    /**
     * The newer of the stored and the bundled index at once, without any request; null when there is neither.
     * With a local copy the published manifest is then asked for in [refreshScope], and a newer published index
     * is stored for the next start.
     */
    suspend fun loadLocal(): LaunchSiteNameIndex? = newestLocal()?.also { refreshLater() }

    private suspend fun newestLocal(): LaunchSiteNameIndex? {
        val bundledManifest = bundledManifest()
        val storedDate = readOrNull(storedDateFile)?.decodeToString().orEmpty()
        val storedFirst = storedDate > bundledManifest?.generatedAt.orEmpty()
        val stored = suspend { parseOrNull(readOrNull(storedNames), readOrNull(storedOtherNames)) }
        val bundledIndex = suspend {
            bundledManifest?.launches?.let { parseOrNull(bundledFile(it.names), bundledFile(it.otherNames)) }
        }
        return if (storedFirst) stored() ?: bundledIndex() else bundledIndex() ?: stored()
    }

    private fun bundledFile(file: LaunchSiteSnapshotFile?): ByteArray? = file?.let { bundled.read(it.path) }

    /**
     * Downloads the index [manifest] names when no local copy is those files, for the next start; stores it with
     * the manifest's date. Throws on a failed or unusable download.
     */
    private suspend fun refresh(manifest: LaunchSiteSnapshotManifest) {
        val wanted = manifest.launches.hashes()
        val stored = listOf(storedNames, storedOtherNames).map { file -> readOrNull(file)?.let(::sha256) }
        if (wanted == stored) {
            // A first download has no date, and an older bundled index would count as newer.
            val date = manifest.generatedAt.encodeToByteArray()
            if (!date.contentEquals(readOrNull(storedDateFile))) writeAtomically(storedDateFile, date)
            return
        }
        if (wanted == bundledManifest()?.launches?.hashes()) return
        download(manifest.launches, manifest.generatedAt)
    }

    private fun LaunchSiteSnapshotSection.hashes(): List<String?> = listOf(names?.sha256, otherNames?.sha256)

    /** The newest local copy, else a download of the index of [launches]. Used only when [loadLocal] found nothing. */
    suspend fun load(launches: LaunchSiteSnapshotSection?): LaunchSiteNameIndex? =
        newestLocal() ?: launches?.let { download(it, generatedAt = "") }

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

    /**
     * Downloads and checks both files; stores them when they are the ones the manifest names. Null when it names
     * no index; throws on failure.
     */
    private suspend fun download(launches: LaunchSiteSnapshotSection, generatedAt: String): LaunchSiteNameIndex? {
        val names = launches.names?.let { fetch(it) } ?: return null
        val otherNames = launches.otherNames?.let { fetch(it) }
        // A captive portal or an error page answered with HTTP 200 fails here and is never stored.
        val index = parse(names, otherNames)
        if (listOf(names, otherNames).map { bytes -> bytes?.let(::sha256) } == launches.hashes()) {
            // No date is better than the date of another file: without one the stored copy counts as oldest.
            storedDateFile.delete()
            storedOtherNames.delete()
            val isStored = writeAtomically(storedNames, names) &&
                (otherNames == null || writeAtomically(storedOtherNames, otherNames))
            if (isStored) writeAtomically(storedDateFile, generatedAt.encodeToByteArray())
        }
        return index
    }

    private suspend fun fetch(file: LaunchSiteSnapshotFile): ByteArray {
        require(LaunchSiteSnapshotFile.PATH_PATTERN.matches(file.path)) { "Unexpected launch-site name index path." }
        val response = httpClient.get("$baseUrl${file.path}")
        ensureSuccess(response)
        return response.bodyAsBytes()
    }

    private suspend fun parse(names: ByteArray, otherNames: ByteArray?): LaunchSiteNameIndex {
        val index = LaunchSiteNameIndex.parse(names.decodeToString())
        return if (otherNames == null) index else index.withOtherNames(otherNames.decodeToString())
    }

    private suspend fun parseOrNull(names: ByteArray?, otherNames: ByteArray?): LaunchSiteNameIndex? = try {
        names?.let { parse(it, otherNames) }
    } catch (error: IllegalArgumentException) {
        Timber.w(error, "Ignoring an unreadable launch-site name index")
        null
    }

    private companion object {
        const val NAMES_PATH = "names.tsv"
        const val OTHER_NAMES_PATH = "other-names.tsv"
        const val NAMES_DATE_PATH = "names.generatedAt"
    }
}
