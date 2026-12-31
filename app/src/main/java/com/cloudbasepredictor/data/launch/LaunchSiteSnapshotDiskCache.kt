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
    private var translationIndexHash: String? = null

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
        index: LaunchSiteSnapshotFile?,
        file: LaunchSiteSnapshotFile,
        parse: (ByteArray) -> T,
    ): LaunchSiteTranslationRead<T> {
        require(LAUNCH_TRANSLATION_PATH_PATTERN.matches(file.path)) { "Unexpected launch-site translation path." }
        val stored = readOrNull(File(cacheDir, file.path.removePrefix("../")))
        fun parseStored() = stored?.let { runCatching { parse(it) }.rethrowError().getOrNull() }
        return if (index == null) {
            val local = requireNotNull(parseStored()) { "No stored area file for the local index." }
            LaunchSiteTranslationRead(local, isCurrent = false)
        } else {
            val verified = stored?.takeIf { sha256(it) == file.sha256 }?.let { parseStored() }
            verified?.let { LaunchSiteTranslationRead(it) } ?: runCatching {
                val value = loadVerified(file, LAUNCH_TRANSLATION_PATH_PATTERN, parse) {
                    translationIndexHash == index.sha256
                }
                LaunchSiteTranslationRead(value)
            }.rethrowError().getOrElse { error ->
                if (error is CancellationException) throw error
                LaunchSiteTranslationRead(parseStored() ?: throw error, isCurrent = false)
            }
        }
    }

    suspend fun setTranslationIndex(index: LaunchSiteSnapshotFile?) = writeMutex.withLock {
        translationIndexHash = index?.sha256
        if (index == null) File(cacheDir, TRANSLATION_DIRECTORY).deleteRecursively()
    }

    suspend fun retainTranslations(index: LaunchSiteSnapshotFile, paths: Set<String>) = writeMutex.withLock {
        if (translationIndexHash == index.sha256) {
            val keep = paths.map { it.removePrefix("../") }.toSet()
            File(cacheDir, TRANSLATION_DIRECTORY).walkTopDown().filter(File::isFile).forEach { file ->
                if (file.relativeTo(cacheDir).invariantSeparatorsPath !in keep) file.delete()
            }
        }
    }

    private suspend fun <T : Any> loadVerified(
        file: LaunchSiteSnapshotFile,
        pattern: Regex,
        parse: (ByteArray) -> T?,
        shouldStore: () -> Boolean = { true },
    ): T {
        val bytes = download.loadFile(file.path, pattern, file.sha256)
        val parsed = requireNotNull(parse(bytes)) { "Launch-site snapshot file ${file.path} is unreadable." }
        writeMutex.withLock {
            if (shouldStore()) writeAtomically(File(cacheDir, file.path.removePrefix("../")), bytes)
        }
        return parsed
    }

    private companion object {
        const val TRANSLATION_DIRECTORY = "translations/en"
    }
}
