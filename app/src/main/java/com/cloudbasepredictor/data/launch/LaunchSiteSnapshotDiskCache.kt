package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.storage.readOrNull
import com.cloudbasepredictor.data.storage.rethrowError
import com.cloudbasepredictor.data.storage.writeAtomically
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.io.File

/** The verified tiles and English translations held on disk by the Android source. */
internal class LaunchSiteSnapshotDiskCache(
    private val download: LaunchSiteSnapshotDownload,
    private val cacheDir: File,
    private val bundled: BundledLaunchSiteSnapshot,
) {
    private val writeMutex = Mutex()

    suspend fun loadTile(
        tile: LaunchSiteSnapshotTile,
        bundledSha256: suspend () -> String?,
        parse: (ByteArray) -> LaunchSiteTileFile?,
    ): LaunchSiteTileFile {
        val path = tile.path
        val pattern = LaunchSiteSnapshotTile.PATH_PATTERN
        require(pattern.matches(path)) { "Unexpected launch-site tile path." }
        val stored = readOrNull(File(cacheDir, path))
        val current = stored?.takeIf { sha256(it) == tile.sha256 }?.let(parse)
            ?: if (bundledSha256() == tile.sha256) bundled.read(path)?.let(parse) else null
        return current ?: runCatching {
            loadVerified(LaunchSiteSnapshotFile(path, tile.sha256), pattern, parse)
        }.rethrowError().getOrElse { error ->
            if (error is CancellationException) throw error
            val fallback = stored?.let(parse) ?: bundled.read(path)?.let(parse) ?: throw error
            Timber.w(error, "Using a local launch-site snapshot file")
            fallback
        }
    }

    suspend fun <T : Any> loadTranslationFile(
        file: LaunchSiteSnapshotFile,
        localOnly: Boolean,
        parse: (ByteArray) -> T,
    ): T? {
        require(LAUNCH_TRANSLATION_PATH_PATTERN.matches(file.path)) { "Unexpected launch-site translation path." }
        val path = file.path.removePrefix("../")
        val stored = readOrNull(File(cacheDir, path))
        val local = sequenceOf({ stored }, { bundled.read(path) }).firstNotNullOfOrNull { read ->
            read()?.takeIf { localOnly || sha256(it) == file.sha256 }?.let {
                runCatching { parse(it) }.rethrowError().getOrNull()
            }
        }
        return local ?: if (localOnly) null else loadVerified(file, LAUNCH_TRANSLATION_PATH_PATTERN, parse)
    }

    suspend fun pruneTranslations(directory: String, keep: Set<String>) = writeMutex.withLock {
        val root = File(cacheDir, directory)
        if (directory == "translations") {
            root.listFiles().orEmpty().filterNot { it.name in keep }.forEach { it.deleteRecursively() }
        } else {
            root.walkTopDown().filter(File::isFile).filterNot { it.relativeTo(root).invariantSeparatorsPath in keep }
                .forEach { it.delete() }
        }
        true
    }

    private suspend fun <T : Any> loadVerified(
        file: LaunchSiteSnapshotFile,
        pattern: Regex,
        parse: (ByteArray) -> T?,
    ): T {
        val bytes = download.loadFile(file.path, pattern, file.sha256)
        val parsed = requireNotNull(parse(bytes)) { "Launch-site snapshot file ${file.path} is unreadable." }
        writeMutex.withLock {
            writeAtomically(File(cacheDir, file.path.removePrefix("../")), bytes)
        }
        return parsed
    }
}
