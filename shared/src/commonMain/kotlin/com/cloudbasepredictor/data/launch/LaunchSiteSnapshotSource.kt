package com.cloudbasepredictor.data.launch

/**
 * Reads the combined launch-site database that the repository launch-sites publishes ([PUBLISHED_LAUNCH_SITES_URL]).
 * Implementations read only that published copy (or a local copy of it); the apps never contact the sources of the
 * data directly.
 */
interface LaunchSiteSnapshotSource {
    /** The manifest, checked by [LaunchSiteSnapshotManifest.requireUsable]. */
    suspend fun loadManifest(): LaunchSiteSnapshotManifest

    suspend fun loadTile(tile: LaunchSiteSnapshotTile): LaunchSiteTileFile

    /**
     * The name index that [launches] of the manifest names, parsed and checked by [LaunchSiteNameIndex.parse],
     * with the other names of the sites; null when there is none. [launches] is null when no manifest could be
     * read, where a source with a local copy still answers from it.
     */
    suspend fun loadNameIndex(launches: LaunchSiteSnapshotSection?): LaunchSiteNameIndex?

    /**
     * A name index this device already holds, without any request, or null when it has none. A source that keeps
     * copies answers from them at once and looks for a newer published index in the background; search then never
     * waits for the network, not even for the manifest.
     */
    suspend fun loadLocalNameIndex(): LaunchSiteNameIndex? = null
}
