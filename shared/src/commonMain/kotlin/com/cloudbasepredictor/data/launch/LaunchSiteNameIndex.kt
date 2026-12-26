package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.search.foldForSearch
import kotlinx.coroutines.yield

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
 *
 * About 11,500 sites are held in a few flat arrays and strings rather than one object per site, which keeps
 * the loaded index near 1 MB. The names are folded for search ([foldForSearch]) once, while parsing.
 */
class LaunchSiteNameIndex private constructor(
    val attribution: LaunchSiteSnapshotAttribution,
    private val ids: String,
    private val idEnds: IntArray,
    private val names: String,
    private val nameEnds: IntArray,
    private val latitudes: DoubleArray,
    private val longitudes: DoubleArray,
    private val countryCodes: Array<String?>,
    /** Every folded name followed by [FOLDED_SEPARATOR]; name `i` starts at [foldedStarts]`[i]`. */
    internal val foldedNames: String,
    internal val foldedStarts: IntArray,
) {
    val size: Int get() = latitudes.size

    operator fun get(index: Int): LaunchSiteName = LaunchSiteName(
        id = ids.substring(if (index == 0) 0 else idEnds[index - 1], idEnds[index]),
        name = names.substring(if (index == 0) 0 else nameEnds[index - 1], nameEnds[index]),
        latitude = latitudes[index],
        longitude = longitudes[index],
        countryCode = countryCodes[index],
    )

    /** All sites, built on access; for tests and small lists, not for searching. */
    val entries: List<LaunchSiteName>
        get() = List(size, ::get)

    internal fun latitudeAt(index: Int): Double = latitudes[index]

    internal fun longitudeAt(index: Int): Double = longitudes[index]

    /** The end of folded name [index] in [foldedNames], before its separator. */
    internal fun foldedEnd(index: Int): Int =
        (if (index + 1 < foldedStarts.size) foldedStarts[index + 1] else foldedNames.length) - 1

    companion object {
        const val FORMAT = "launch-site-names"
        const val VERSION = 1
        internal const val FOLDED_SEPARATOR = '\n'

        /**
         * Parses the index, yielding every few hundred rows so a browser keeps drawing frames meanwhile.
         * A row that cannot be read is skipped, so one bad row does not cost the search. A text that is not an
         * index of this version, or that does not name its source and licence, throws [IllegalArgumentException]:
         * a captive-portal page or an error page answered with HTTP 200 is no index.
         */
        suspend fun parse(text: String): LaunchSiteNameIndex {
            val lines = text.lineSequence().iterator()
            require(lines.hasNext() && lines.next() == "#$FORMAT$SEPARATOR$VERSION") {
                "Not a launch-site name index of version $VERSION."
            }
            val builder = Builder()
            var source = ""
            var license = ""
            var rows = 0
            for (line in lines) {
                when {
                    line.startsWith(SOURCE_PREFIX) -> source = line.removePrefix(SOURCE_PREFIX).trim()
                    line.startsWith(LICENSE_PREFIX) -> license = line.removePrefix(LICENSE_PREFIX).trim()
                    line.isEmpty() || line.startsWith('#') -> Unit
                    else -> builder.addRow(line)
                }
                if (++rows % ROWS_PER_SLICE == 0) yield()
            }
            require(source.isNotEmpty() && license.isNotEmpty()) {
                "The launch-site name index does not name its source and licence."
            }
            return builder.build(LaunchSiteSnapshotAttribution(name = source, license = license))
        }

        /** An index of the given sites, as the parser would build it. */
        fun of(
            sites: List<LaunchSiteName>,
            attribution: LaunchSiteSnapshotAttribution,
        ): LaunchSiteNameIndex = Builder().apply { sites.forEach(::add) }.build(attribution)

        private class Builder {
            val ids = StringBuilder()
            val idEnds = IntList()
            val names = StringBuilder()
            val nameEnds = IntList()
            val latitudes = DoubleList()
            val longitudes = DoubleList()
            val countryCodes = ArrayList<String?>(ESTIMATED_ENTRIES)
            val knownCountryCodes = HashMap<String, String>()
            val folded = StringBuilder()
            val foldedStarts = IntList()

            fun addRow(line: String) {
                val fields = line.split(SEPARATOR).takeIf { it.size == COLUMN_COUNT } ?: return
                val latitude = fields[LATITUDE_COLUMN].toDoubleOrNull()
                    ?.takeIf { it.isFinite() && it in MINIMUM_LATITUDE..MAXIMUM_LATITUDE }
                val longitude = fields[LONGITUDE_COLUMN].toDoubleOrNull()
                    ?.takeIf { it.isFinite() && it in MINIMUM_LONGITUDE..MAXIMUM_LONGITUDE }
                val id = fields[ID_COLUMN].trim()
                val name = fields[NAME_COLUMN].trim()
                if (latitude == null || longitude == null || "" in listOf(id, name)) return
                val country = fields[COUNTRY_COLUMN].trim().lowercase().ifEmpty { null }
                add(LaunchSiteName(id, name, latitude, longitude, country))
            }

            fun add(site: LaunchSiteName) {
                val id = site.id
                val name = site.name
                ids.append(id)
                idEnds.add(ids.length)
                names.append(name)
                nameEnds.add(names.length)
                latitudes.add(site.latitude)
                longitudes.add(site.longitude)
                // About 140 distinct codes: one string each instead of one per site.
                countryCodes += site.countryCode?.let { knownCountryCodes.getOrPut(it) { it } }
                foldedStarts.add(folded.length)
                folded.append(name.foldForSearch()).append(FOLDED_SEPARATOR)
            }

            fun build(attribution: LaunchSiteSnapshotAttribution) = LaunchSiteNameIndex(
                attribution = attribution,
                ids = ids.toString(),
                idEnds = idEnds.toArray(),
                names = names.toString(),
                nameEnds = nameEnds.toArray(),
                latitudes = latitudes.toArray(),
                longitudes = longitudes.toArray(),
                countryCodes = countryCodes.toTypedArray(),
                foldedNames = folded.toString(),
                foldedStarts = foldedStarts.toArray(),
            )
        }

        private class IntList {
            private var values = IntArray(ESTIMATED_ENTRIES)
            private var count = 0

            fun add(value: Int) {
                if (count == values.size) values = values.copyOf(count * 2)
                values[count++] = value
            }

            fun toArray(): IntArray = values.copyOf(count)
        }

        private class DoubleList {
            private var values = DoubleArray(ESTIMATED_ENTRIES)
            private var count = 0

            fun add(value: Double) {
                if (count == values.size) values = values.copyOf(count * 2)
                values[count++] = value
            }

            fun toArray(): DoubleArray = values.copyOf(count)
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
        private const val ROWS_PER_SLICE = 500
        private const val MINIMUM_LATITUDE = -90.0
        private const val MAXIMUM_LATITUDE = 90.0
        private const val MINIMUM_LONGITUDE = -180.0
        private const val MAXIMUM_LONGITUDE = 180.0
    }
}
