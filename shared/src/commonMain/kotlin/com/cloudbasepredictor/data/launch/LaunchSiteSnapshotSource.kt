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

    /** The text of the name index the manifest lists, for [LaunchSiteNameIndex.parse]. */
    suspend fun loadNameIndex(file: LaunchSiteNameIndexFile): String
}
