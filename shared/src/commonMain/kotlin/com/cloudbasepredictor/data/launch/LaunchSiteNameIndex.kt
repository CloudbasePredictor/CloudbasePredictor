package com.cloudbasepredictor.data.launch

/** One row of the launch-site name index: enough to find a site by name and move the map to it. */
data class LaunchSiteName(
    /** The site id of [com.cloudbasepredictor.model.ParaglidingLaunchSite.id], to find the full site in its tile. */
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    /** ISO 3166 alpha-2 code in lower case, or null when the source has none. */
    val countryCode: String?,
)

/**
 * The name index `names.tsv` of the launch-site snapshot, written by `scripts/launch-sites/name-index.mjs`:
 * every named site of the snapshot with its coordinates. The file names its source and licence in its header,
 * as the manifest does; they are kept in [attribution] for the screens that credit the data.
 */
class LaunchSiteNameIndex(
    val entries: List<LaunchSiteName>,
    val attribution: LaunchSiteSnapshotAttribution,
) {
    companion object {
        const val FORMAT = "launch-site-names"
        const val VERSION = 1

        /**
         * Parses the index. A row that cannot be read is skipped, so one bad row does not cost the search;
         * a file of another format or version throws [IllegalArgumentException].
         */
        fun parse(text: String): LaunchSiteNameIndex {
            val lines = text.lineSequence().iterator()
            val formatLine = if (lines.hasNext()) lines.next() else ""
            require(formatLine == "#$FORMAT$SEPARATOR$VERSION") {
                "Not a launch-site name index of version $VERSION."
            }
            var source = ""
            var license = ""
            val entries = ArrayList<LaunchSiteName>(ESTIMATED_ENTRIES)
            for (line in lines) {
                when {
                    line.startsWith(SOURCE_PREFIX) -> source = line.removePrefix(SOURCE_PREFIX)
                    line.startsWith(LICENSE_PREFIX) -> license = line.removePrefix(LICENSE_PREFIX)
                    line.isEmpty() || line.startsWith('#') -> Unit
                    else -> parseRow(line)?.let(entries::add)
                }
            }
            return LaunchSiteNameIndex(entries, LaunchSiteSnapshotAttribution(name = source, license = license))
        }

        private fun parseRow(line: String): LaunchSiteName? {
            val fields = line.split(SEPARATOR).takeIf { it.size == COLUMN_COUNT } ?: return null
            val latitude = fields[LATITUDE_COLUMN].toDoubleOrNull()
                ?.takeIf { it.isFinite() && it in MINIMUM_LATITUDE..MAXIMUM_LATITUDE }
            val longitude = fields[LONGITUDE_COLUMN].toDoubleOrNull()
                ?.takeIf { it.isFinite() && it in MINIMUM_LONGITUDE..MAXIMUM_LONGITUDE }
            val id = fields[ID_COLUMN].trim()
            val name = fields[NAME_COLUMN].trim()
            return if (latitude != null && longitude != null && "" !in listOf(id, name)) {
                LaunchSiteName(
                    id = id,
                    name = name,
                    latitude = latitude,
                    longitude = longitude,
                    countryCode = fields[COUNTRY_COLUMN].trim().lowercase().ifEmpty { null },
                )
            } else {
                null
            }
        }

        private const val SEPARATOR = '\t'
        private const val SOURCE_PREFIX = "#source\t"
        private const val LICENSE_PREFIX = "#license\t"
        private const val COLUMN_COUNT = 5
        private const val ID_COLUMN = 0
        private const val LATITUDE_COLUMN = 1
        private const val LONGITUDE_COLUMN = 2
        private const val COUNTRY_COLUMN = 3
        private const val NAME_COLUMN = 4
        private const val ESTIMATED_ENTRIES = 12_000
        private const val MINIMUM_LATITUDE = -90.0
        private const val MAXIMUM_LATITUDE = 90.0
        private const val MINIMUM_LONGITUDE = -180.0
        private const val MAXIMUM_LONGITUDE = 180.0
    }
}
