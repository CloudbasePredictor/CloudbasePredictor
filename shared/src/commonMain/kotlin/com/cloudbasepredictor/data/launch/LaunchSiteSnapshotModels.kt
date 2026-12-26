package com.cloudbasepredictor.data.launch

import kotlinx.serialization.Serializable

/**
 * Parsed `manifest.json` describing the ParaglidingEarth snapshot published alongside the web app.
 * The apps read only this file plus the tiles intersecting the current viewport. [LaunchSiteSnapshotTile.sha256]
 * is the SHA-256 of the published tile file, so a client can tell whether a local copy is current.
 */
@Serializable
data class LaunchSiteSnapshotManifest(
    val schemaVersion: Int = 0,
    val datasetId: String = "",
    val generatedAt: String = "",
    val siteCount: Int = 0,
    val tileSizeDegrees: Int = 0,
    val source: LaunchSiteSnapshotAttribution? = null,
    /** The name index of the snapshot; null in a snapshot published before it existed. */
    val nameIndex: LaunchSiteNameIndexFile? = null,
    val tiles: List<LaunchSiteSnapshotTile> = emptyList(),
)

/** The manifest entry of the name index file ([LaunchSiteNameIndex]); [sha256] names the published file. */
@Serializable
data class LaunchSiteNameIndexFile(
    val path: String = "",
    val entryCount: Int = 0,
    val bytes: Long = 0,
    val sha256: String = "",
) {
    companion object {
        /** The paths a client accepts for the index: a plain file name next to the manifest. */
        val PATH_PATTERN = Regex("""[a-z-]+\.tsv""")
    }
}

@Serializable
data class LaunchSiteSnapshotAttribution(
    val name: String = "",
    val license: String = "",
)

@Serializable
data class LaunchSiteSnapshotTile(
    val key: String = "",
    val path: String = "",
    val south: Double = 0.0,
    val west: Double = 0.0,
    val north: Double = 0.0,
    val east: Double = 0.0,
    val siteCount: Int = 0,
    val bytes: Long = 0,
    val sha256: String = "",
) {
    fun bounds(): LaunchSiteBounds =
        LaunchSiteBounds(north = north, south = south, west = west, east = east)
}
