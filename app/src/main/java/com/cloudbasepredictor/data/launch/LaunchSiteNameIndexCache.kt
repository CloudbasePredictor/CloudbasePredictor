package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.storage.readOrNull
import com.cloudbasepredictor.data.storage.rethrowError
import com.cloudbasepredictor.data.storage.writeAtomically
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Instant

/**
 * The name index part of [CachingLaunchSiteSnapshotSource]: a stored copy, the APK's copy and the published
 * files from either address, with local copies first so search never waits for the network
 * when one exists.
 *
 * The stored copy keeps the `generatedAt` of the manifest it was downloaded for next to it, so the newer of the
 * stored and the bundled copy wins: after an app update the APK's index can be newer than the stored one.
 */
internal class LaunchSiteNameIndexCache(
    private val download: LaunchSiteSnapshotDownload,
    cacheDir: File,
    private val bundled: BundledLaunchSiteSnapshot,
    private val bundledManifest: suspend () -> LaunchSiteSnapshotManifest?,
    private val publishedManifest: suspend () -> LaunchSiteSnapshotManifest,
    private val refreshScope: CoroutineScope,
) {
    private val storedIndexMutex = Mutex()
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

    private suspend fun newestLocal(): LaunchSiteNameIndex? = storedIndexMutex.withLock {
        val bundledManifest = bundledManifest()
        val storedDate = storedDate()
        val storedFirst = storedDate != null && (bundledManifest == null || storedDate > bundledManifest.publishedAt)
        val stored = suspend { parseOrNull(readOrNull(storedNames), readOrNull(storedOtherNames)) }
        val bundledIndex = suspend {
            bundledManifest?.launches?.let {
                parseOrNull(it.names?.path?.let(bundled::read), it.otherNames?.path?.let(bundled::read))
            }
        }
        if (storedFirst) stored() ?: bundledIndex() else bundledIndex() ?: stored()
    }

    /**
     * Downloads the index [manifest] names when no local copy is those files, for the next start; stores it with
     * the manifest's date. Throws on a failed or unusable download.
     */
    private suspend fun refresh(manifest: LaunchSiteSnapshotManifest) {
        val wanted = manifest.launches.hashes()
        if (wanted == bundledManifest()?.launches?.hashes()) return
        val matchesStored = storedIndexMutex.withLock {
            val stored = listOf(storedNames, storedOtherNames).map(::readOrNull)
            if (wanted != stored.map { it?.let(::sha256) }) return@withLock false
            val date = storedDate()
            if (stored.first() != null && (date == null || manifest.publishedAt > date)) {
                writeAtomically(storedDateFile, manifest.generatedAt.encodeToByteArray())
            }
            true
        }
        if (!matchesStored) download(manifest)
    }

    private fun LaunchSiteSnapshotSection.hashes(): List<String?> = listOf(names?.sha256, otherNames?.sha256)

    /** The newest local copy, else a download of the index of [manifest]. */
    suspend fun load(manifest: LaunchSiteSnapshotManifest?): LaunchSiteNameIndex? =
        newestLocal() ?: manifest?.let { download(it) }

    private fun refreshLater() {
        if (!refreshRunning.compareAndSet(false, true)) return
        refreshScope.launch {
            try {
                runCatching { refresh(publishedManifest()) }.rethrowError().onFailure { error ->
                    if (error is CancellationException) throw error
                    Timber.w(error, "Could not refresh the launch-site name index")
                }
            } finally {
                refreshRunning.set(false)
            }
        }
    }

    /**
     * Downloads and checks the index. Stores it when every named file is usable and matches the manifest.
     * With only the primary file, search can still use the main names for this session.
     */
    private suspend fun download(manifest: LaunchSiteSnapshotManifest): LaunchSiteNameIndex? {
        val launches = manifest.launches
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
        if (isComplete) storedIndexMutex.withLock {
            val current = storedDate()
            if (current == null || manifest.publishedAt >= current) {
                // A failed write must never leave the old date on a new file.
                storedDateFile.delete()
                storedOtherNames.delete()
                val isStored = writeAtomically(storedNames, names) &&
                    (otherNames == null || writeAtomically(storedOtherNames, otherNames))
                if (isStored) writeAtomically(storedDateFile, manifest.generatedAt.encodeToByteArray())
            }
        }
        return withOtherNames ?: primary
    }

    private fun storedDate(): Instant? = readOrNull(storedDateFile)?.decodeToString()?.let(Instant::parseOrNull)

    private suspend fun fetch(file: LaunchSiteSnapshotFile): ByteArray =
        download.loadFile(file.path, LaunchSiteSnapshotFile.PATH_PATTERN, file.sha256)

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
