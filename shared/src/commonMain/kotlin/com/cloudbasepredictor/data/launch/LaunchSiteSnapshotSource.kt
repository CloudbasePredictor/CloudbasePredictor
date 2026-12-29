package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.remote.ParaglidingEarthFeatureCollection

/**
 * Reads the launch-site snapshot that the web deploy builds from the repository launch-sites and publishes with
 * the web app under `data/launch-sites/`. Implementations read only that published copy (or a local copy
 * of it); the apps never contact ParaglidingEarth directly.
 */
interface LaunchSiteSnapshotSource {
    suspend fun loadManifest(): LaunchSiteSnapshotManifest

    suspend fun loadTile(tile: LaunchSiteSnapshotTile): ParaglidingEarthFeatureCollection

    /**
     * The name index for the manifest's entry [file], parsed and checked by [LaunchSiteNameIndex.parse]; null
     * when there is none. [file] is null for a manifest without an index, such as one stored by an older app
     * version, where a source with a local copy still answers from it.
     */
    suspend fun loadNameIndex(file: LaunchSiteNameIndexFile?): LaunchSiteNameIndex?

    /**
     * A name index this device already holds, without any request, or null when it has none. A source that keeps
     * copies answers from them at once and looks for a newer published index in the background; search then never
     * waits for the network, not even for the manifest.
     */
    suspend fun loadLocalNameIndex(): LaunchSiteNameIndex? = null
}
