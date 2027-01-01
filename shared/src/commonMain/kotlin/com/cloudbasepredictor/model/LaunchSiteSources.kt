package com.cloudbasepredictor.model

/** A source of the combined launch-site database as the map and the About page credit it. */
class LaunchSiteSource(
    /** The key in the data, such as `pge`. */
    val key: String,
    val name: String,
    /** The name in the credit line of the map, where there is little room. */
    val shortName: String,
    val url: String,
    val licence: String,
    val licenceUrl: String,
)

/**
 * The sources and the licence of the combined launch-site database. The card of a launch takes its credits from the
 * data ([ParaglidingLaunchSite.credits]); these are for the places that stand without a launch.
 */
object LaunchSiteSources {
    const val LICENCE = "CC BY-SA 4.0"
    const val LICENCE_URL = "https://creativecommons.org/licenses/by-sa/4.0/"

    /** The licences of the sources and what was changed in their data. */
    const val NOTICE_NAME = "NOTICE"
    const val NOTICE_URL = "https://open-paragliding.github.io/launch-sites/v2/combined-by-sa/NOTICE.txt"

    /** The map of the database where anyone can add and correct launches. */
    const val DATABASE_NAME = "Open Launches Database"
    const val CONTRIBUTE_URL = "https://openlaunches.org/contribute/"

    val all = listOf(
        LaunchSiteSource(
            key = "pge",
            name = "ParaglidingEarth",
            shortName = "ParaglidingEarth",
            url = "https://paragliding.earth/",
            licence = "CC BY-SA 3.0",
            licenceUrl = "https://creativecommons.org/licenses/by-sa/3.0/",
        ),
        LaunchSiteSource(
            key = "ffvl",
            name = "FFVL",
            shortName = "FFVL",
            url = "https://www.data.gouv.fr/datasets/terrains-de-pratique-de-la-ffvl-federation-francaise-de-vol-libre",
            licence = "Licence Ouverte 2.0",
            licenceUrl = "https://www.etalab.gouv.fr/licence-ouverte-open-licence/",
        ),
        LaunchSiteSource(
            key = "hpgt",
            name = "HPGT flysteder",
            shortName = "HPGT",
            url = "https://flysteder.hpgt.com/",
            licence = "CC BY 4.0",
            licenceUrl = "https://creativecommons.org/licenses/by/4.0/",
        ),
    )

    /** The line of the map without links: "© ParaglidingEarth, FFVL, HPGT". */
    fun shortCredit(sites: List<ParaglidingLaunchSite>): String =
        "© " + (all.map { it.shortName } + newNames(sites)).joinToString(", ")

    /** Each source with its licence, and the licence of the whole. */
    fun fullCredit(sites: List<ParaglidingLaunchSite>): String =
        (all.map { "${it.name} (${it.licence})" } + newNames(sites)).joinToString(", ") + " · $LICENCE"

    /** The names of sources that the data has and this version does not know, among the launches on the map. */
    fun newNames(sites: List<ParaglidingLaunchSite>): List<String> = sites
        .flatMap { it.credits }
        .filter { credit -> all.none { it.key == credit.source } }
        .map { it.sourceName }
        .distinct()
}
