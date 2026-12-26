package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.remote.ParaglidingEarthFeatureCollection

/**
 * Reads the launch-site snapshot that CI builds weekly from ParaglidingEarth and publishes with the
 * web app under `data/launch-sites/`. Implementations read only that published copy (or a local copy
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
}
