package com.cloudbasepredictor.data.launch

import kotlinx.serialization.Serializable

/** Where the repository launch-sites publishes the combined database of launches; both apps read it from there. */
const val PUBLISHED_LAUNCH_SITES_URL = "https://cloudbasepredictor.github.io/launch-sites/v2/combined-by-sa/"

/**
 * Parsed `manifest.json` of the combined launch-site database, format 2. The apps read this file and the tiles of
 * the visible area. The SHA-256 of each published file is in it, so a client can tell whether a local copy is
 * current. The landing places of the format are left unread.
 */
@Serializable
class LaunchSiteSnapshotManifest(
    val schemaVersion: Int = 0,
    val generatedAt: String = "",
    val sources: List<LaunchSiteSnapshotSourceInfo> = emptyList(),
    val launches: LaunchSiteSnapshotSection = LaunchSiteSnapshotSection(),
) {
    /** Keeps the first usable tile at each path. Refuses an unsupported format or a map with no usable tiles. */
    fun requireUsable(): LaunchSiteSnapshotManifest {
        require(schemaVersion == SCHEMA_VERSION) { "The launch-site manifest has format $schemaVersion." }
        val paths = HashSet<String>()
        val tiles = launches.tiles.filter { it.isUsable() && paths.add(it.path) }
        require(tiles.isNotEmpty()) { "The launch-site manifest lists no usable tiles." }
        return if (tiles.size == launches.tiles.size) this else LaunchSiteSnapshotManifest(
            schemaVersion = schemaVersion,
            generatedAt = generatedAt,
            sources = sources,
            launches = LaunchSiteSnapshotSection(
                datasetId = launches.datasetId,
                count = launches.count,
                names = launches.names,
                otherNames = launches.otherNames,
                tiles = tiles,
            ),
        )
    }

    companion object {
        const val SCHEMA_VERSION = 2
    }
}

@Serializable
class LaunchSiteSnapshotSection(
    val datasetId: String = "",
    val count: Int = 0,
    /** The name index ([LaunchSiteNameIndex]). */
    val names: LaunchSiteSnapshotFile? = null,
    /** Further names of the launches of the index. */
    val otherNames: LaunchSiteSnapshotFile? = null,
    val tiles: List<LaunchSiteSnapshotTile> = emptyList(),
)

@Serializable
class LaunchSiteSnapshotFile(
    val path: String = "",
    val sha256: String = "",
) {
    companion object {
        /** The paths a client accepts for the lists of names. */
        val PATH_PATTERN = Regex("""launches/[a-z-]+\.tsv""")
    }
}

@Serializable
class LaunchSiteSnapshotSourceInfo(
    val key: String = "",
    val name: String = "",
    val url: String = "",
    /** The credit line that the source asks for. */
    val attributionShort: String = "",
)

/** The source and the licence of a name index. */
data class LaunchSiteSnapshotAttribution(
    val name: String,
    val license: String,
)

@Serializable
class LaunchSiteSnapshotTile(
    val path: String = "",
    val south: Double = 0.0,
    val west: Double = 0.0,
    val north: Double = 0.0,
    val east: Double = 0.0,
    val sha256: String = "",
) {
    internal fun isUsable(): Boolean =
        PATH_PATTERN.matches(path) && sha256.isNotBlank() && bounds().isValid() && east <= MAX_TILE_LONGITUDE

    fun bounds(): LaunchSiteBounds =
        LaunchSiteBounds(north = north, south = south, west = west, east = east)

    companion object {
        private const val MAX_TILE_LONGITUDE = 180.0

        /** The paths a client accepts for a tile. */
        val PATH_PATTERN = Regex("""launches/\d{1,3}/\d{1,3}\.json""")
    }
}
