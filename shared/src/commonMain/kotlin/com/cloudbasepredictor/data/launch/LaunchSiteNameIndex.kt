package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.search.foldForSearch
import kotlinx.coroutines.delay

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

/** A further name of a launch site, with its form for search ([foldForSearch]). */
internal class LaunchSiteOtherName(val name: String, val folded: String)

/**
 * The name index `names.tsv` of the launch-site snapshot, built in the repository launch-sites:
 * every named site of the snapshot with its coordinates. The file names its source and licence in its header,
 * as the manifest does; they are kept in [attribution] for the screens that credit the data.
 *
 * The names are cleaned like those of the tiles and folded for search ([foldForSearch]) once, while parsing. The
 * folded ones are kept in [foldedNames] in the order of [entries]. [otherNames] has the further names of a site by
 * its place in [entries].
 */
class LaunchSiteNameIndex private constructor(
    val attribution: LaunchSiteSnapshotAttribution,
    val entries: List<LaunchSiteName>,
    internal val foldedNames: List<String>,
    internal val otherNames: Map<Int, List<LaunchSiteOtherName>> = emptyMap(),
) {
    /**
     * This index with the names of [text], the file `other-names.tsv`: one row of a site id and a name for each. A
     * row of an unknown site is skipped. Another text, such as an error page, throws [IllegalArgumentException].
     */
    fun withOtherNames(text: String): LaunchSiteNameIndex {
        val lines = text.lineSequence().iterator()
        require(lines.hasNext() && lines.next() == OTHER_NAMES_HEADER) { "Not a list of other launch-site names." }
        val positions = HashMap<String, Int>(entries.size * 2)
        entries.forEachIndexed { position, site -> positions[site.id] = position }
        val names = HashMap<Int, List<LaunchSiteOtherName>>()
        for (line in lines) {
            val position = positions[line.substringBefore(SEPARATOR)]
            val name = line.substringAfter(SEPARATOR, missingDelimiterValue = "").cleanLine()
            if (position != null && name.isNotEmpty()) {
                names[position] = names[position].orEmpty() + LaunchSiteOtherName(name, name.foldForSearch())
            }
        }
        return LaunchSiteNameIndex(attribution, entries, foldedNames, names)
    }

    companion object {
        const val FORMAT = "launch-site-names"
        const val VERSION = 1

        /** Rows parsed between two pauses of the parse: a few milliseconds of work, even on a slow phone. */
        const val ROWS_PER_PAUSE = 500

        /**
         * Parses the index. Every [ROWS_PER_PAUSE] rows it pauses for 1 ms, a timer that hands a browser back
         * its only thread to draw and take input; a coroutine `yield()` alone may resume in the same browser task.
         * Unreadable rows and repeated ids are skipped. A text that is not an
         * index of this version, or that does not name its source and licence, throws [IllegalArgumentException]:
         * a captive-portal page or an error page answered with HTTP 200 is no index.
         */
        suspend fun parse(text: String): LaunchSiteNameIndex {
            val lines = text.lineSequence().iterator()
            require(lines.hasNext() && lines.next() == "#$FORMAT$SEPARATOR$VERSION") {
                "Not a launch-site name index of version $VERSION."
            }
            val sites = ArrayList<LaunchSiteName>()
            val folded = ArrayList<String>()
            val ids = HashSet<String>()
            var source = ""
            var license = ""
            for ((row, line) in lines.withIndex()) {
                if (row > 0 && row % ROWS_PER_PAUSE == 0) delay(1)
                when {
                    line.startsWith(SOURCE_PREFIX) -> source = line.removePrefix(SOURCE_PREFIX).trim()
                    line.startsWith(LICENSE_PREFIX) -> license = line.removePrefix(LICENSE_PREFIX).trim()
                    line.isEmpty() || line.startsWith('#') -> Unit
                    else -> parseRow(line)?.takeIf { ids.add(it.id) }?.let { site ->
                        sites += site
                        folded += site.name.foldForSearch()
                    }
                }
            }
            require(source.isNotEmpty() && license.isNotEmpty()) {
                "The launch-site name index does not name its source and licence."
            }
            return LaunchSiteNameIndex(LaunchSiteSnapshotAttribution(name = source, license = license), sites, folded)
        }

        /** An index of the given sites, as the parser would build it. */
        fun of(sites: List<LaunchSiteName>, attribution: LaunchSiteSnapshotAttribution) =
            LaunchSiteNameIndex(attribution, sites, sites.map { it.name.foldForSearch() })

        private fun parseRow(line: String): LaunchSiteName? {
            val fields = line.split(SEPARATOR).takeIf { it.size == COLUMN_COUNT } ?: return null
            val latitude = fields[LATITUDE_COLUMN].toDoubleOrNull()
                ?.takeIf { it.isFinite() && it in MINIMUM_LATITUDE..MAXIMUM_LATITUDE }
            val longitude = fields[LONGITUDE_COLUMN].toDoubleOrNull()
                ?.takeIf { it.isFinite() && it in MINIMUM_LONGITUDE..MAXIMUM_LONGITUDE }
            val id = fields[ID_COLUMN].trim()
            val name = fields[NAME_COLUMN].cleanLine()
            val country = fields[COUNTRY_COLUMN].trim().lowercase().ifEmpty { null }
            return if (latitude == null || longitude == null || "" in listOf(id, name)) {
                null
            } else {
                LaunchSiteName(id, name, latitude, longitude, country)
            }
        }

        private const val SEPARATOR = '\t'
        private const val OTHER_NAMES_HEADER = "id\tname"
        private const val SOURCE_PREFIX = "#source\t"
        private const val LICENSE_PREFIX = "#license\t"
        private const val COLUMN_COUNT = 5
        private const val ID_COLUMN = 0
        private const val LATITUDE_COLUMN = 1
        private const val LONGITUDE_COLUMN = 2
        private const val COUNTRY_COLUMN = 3
        private const val NAME_COLUMN = 4
        private const val MINIMUM_LATITUDE = -90.0
        private const val MAXIMUM_LATITUDE = 90.0
        private const val MINIMUM_LONGITUDE = -180.0
        private const val MAXIMUM_LONGITUDE = 180.0
    }
}
