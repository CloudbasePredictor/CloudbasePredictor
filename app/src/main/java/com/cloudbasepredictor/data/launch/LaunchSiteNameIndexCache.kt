package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.data.storage.readOrNull
import com.cloudbasepredictor.data.storage.rethrowError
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
        val stored = listOf(storedNames, storedOtherNames).map(::readOrNull)
        if (wanted == stored.map { it?.let(::sha256) }) {
            // Older versions could download a pair without its date.
            val date = manifest.generatedAt.encodeToByteArray()
            if (!date.contentEquals(readOrNull(storedDateFile))) {
                val (names, otherNames) = stored
                val primary = names?.let { LaunchSiteNameIndex.parse(it.decodeToString()) }
                if (primary != null) {
                    otherNames?.let { primary.withOtherNames(it.decodeToString()) }
                    writeAtomically(storedDateFile, date)
                }
            }
            return
        }
        if (wanted == bundledManifest()?.launches?.hashes()) return
        download(manifest.launches, manifest.generatedAt)
    }

    private fun LaunchSiteSnapshotSection.hashes(): List<String?> = listOf(names?.sha256, otherNames?.sha256)

    /** The newest local copy, else a download of the index of [manifest]. */
    suspend fun load(manifest: LaunchSiteSnapshotManifest?): LaunchSiteNameIndex? =
        newestLocal() ?: manifest?.let { download(it.launches, it.generatedAt) }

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
     * Downloads and checks the index. Stores it when every named file is usable and matches the manifest.
     * With only the primary file, search can still use the main names for this session.
     */
    private suspend fun download(launches: LaunchSiteSnapshotSection, generatedAt: String): LaunchSiteNameIndex? {
        val names = launches.names?.let { fetch(it) } ?: return null
        val primary = LaunchSiteNameIndex.parse(names.decodeToString())
        val otherNames = launches.otherNames?.let { file ->
            runCatching { fetch(file) }
                .rethrowError()
                .onFailure {
                    if (it is CancellationException) throw it
                    Timber.w(it, "Could not load the other launch-site names")
                }
                .getOrNull()
        }
        val withOtherNames = otherNames?.let { primary.readOtherNames(it) }
        val isComplete = launches.otherNames == null || withOtherNames != null
        if (isComplete && listOf(names, otherNames).map { bytes -> bytes?.let(::sha256) } == launches.hashes()) {
            // No date is better than the date of another file: without one the stored copy counts as oldest.
            storedDateFile.delete()
            storedOtherNames.delete()
            val isStored = writeAtomically(storedNames, names) &&
                (otherNames == null || writeAtomically(storedOtherNames, otherNames))
            if (isStored) writeAtomically(storedDateFile, generatedAt.encodeToByteArray())
        }
        return withOtherNames ?: primary
    }

    private suspend fun fetch(file: LaunchSiteSnapshotFile): ByteArray {
        require(LaunchSiteSnapshotFile.PATH_PATTERN.matches(file.path)) { "Unexpected launch-site name index path." }
        val response = httpClient.get("$baseUrl${file.path}")
        ensureSuccess(response)
        return response.bodyAsBytes()
    }

    private fun LaunchSiteNameIndex.readOtherNames(bytes: ByteArray): LaunchSiteNameIndex? = try {
        withOtherNames(bytes.decodeToString())
    } catch (error: IllegalArgumentException) {
        Timber.w(error, "Ignoring unreadable other launch-site names")
        null
    }

    private suspend fun parseOrNull(names: ByteArray?, otherNames: ByteArray?): LaunchSiteNameIndex? = try {
        names?.let {
            val primary = LaunchSiteNameIndex.parse(it.decodeToString())
            otherNames?.let { primary.readOtherNames(it) } ?: primary
        }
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
