package com.cloudbasepredictor.data.launch

/**
 * Reads the combined launch-site database that the repository launch-sites publishes ([PUBLISHED_LAUNCH_SITES_URLS]).
 * The apps use authenticated snapshots of that database.
 */
interface LaunchSiteSnapshotSource {
    /**
     * The manifest, checked by [LaunchSiteSnapshotManifest.requireUsable]. Calls may overlap: one of them asks the
     * network, and while it refreshes a manifest the others get the current one.
     */
    suspend fun loadManifest(): LaunchSiteSnapshotManifest

    /** Whether the repository can reuse this manifest on its next load. */
    suspend fun isManifestCurrent(manifest: LaunchSiteSnapshotManifest): Boolean = true

    suspend fun loadTile(tile: LaunchSiteSnapshotTile): LaunchSiteTileFile

    /** Reads an English index or area file. A null [index] restricts the read to the stored area file. */
    suspend fun <T : Any> loadTranslationFile(
        index: LaunchSiteSnapshotFile?,
        file: LaunchSiteSnapshotFile,
        parse: (ByteArray) -> T,
    ): LaunchSiteTranslationRead<T> = error("This launch-site source has no translation files.")

    /** Keeps only files listed by the verified English index, including the index itself. */
    suspend fun retainTranslationFiles(index: LaunchSiteSnapshotFile, paths: Set<String>) = Unit

    /**
     * The name index that [manifest] names, parsed and checked by [LaunchSiteNameIndex.parse],
     * with the other names when available, or null when there is no index. [manifest] is null when it could not be
     * read, where a source with a local copy still answers from it.
     */
    suspend fun loadNameIndex(manifest: LaunchSiteSnapshotManifest?): LaunchSiteNameIndex?

    /**
     * A name index this device already holds, without any request, or null when it has none. A source that keeps
     * copies answers from them at once and looks for a newer published index in the background; search then never
     * waits for the network, not even for the manifest.
     */
    suspend fun loadLocalNameIndex(): LaunchSiteNameIndex? = null
}

/** A translation document read from the current publication or a locally stored fallback. */
class LaunchSiteTranslationRead<T : Any>(val value: T, val isCurrent: Boolean = true)
