package com.cloudbasepredictor.model

/**
 * A launch of the combined launch-site database. One launch can stand for the records of several sources
 * ([members]); every text and credit names the source it comes from.
 *
 * All texts come from outside: they are plain text without control characters, and the links are https only.
 */
data class ParaglidingLaunchSite(
    /** `<source>:<id in the source>`, such as `pge:11216`. */
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Int? = null,
    val countryCode: String? = null,
    /** The ids of all records this launch is made of, [id] among them. */
    val members: List<String> = emptyList(),
    /** Names of the other records that differ from [name]. */
    val otherNames: List<String> = emptyList(),
    /** Null when no source tells it. */
    val status: LaunchSiteStatus? = null,
    val wind: LaunchSiteWind = LaunchSiteWind(),
    val activities: List<LaunchSiteActivity> = emptyList(),
    val texts: List<LaunchSiteText> = emptyList(),
    /** One for each source of this launch, in the order of [members]. */
    val credits: List<LaunchSiteCredit> = emptyList(),
    val translationArea: String? = null,
) {
    fun toPlaceLocation(): PlaceLocation {
        return PlaceLocation(
            latitude = latitude,
            longitude = longitude,
            name = name,
        )
    }

    /** True for [id] and for the id of a record that was joined into this launch. */
    fun hasRecord(recordId: String): Boolean = id == recordId || recordId in members
}

enum class LaunchSiteStatus { OPEN, RESTRICTED, CLOSED }

/** The wind directions of a launch, such as "SW", each at most once and from north clockwise. */
data class LaunchSiteWind(
    val good: List<String> = emptyList(),
    val possible: List<String> = emptyList(),
    val bad: List<String> = emptyList(),
) {
    val isKnown: Boolean get() = good.isNotEmpty() || possible.isNotEmpty() || bad.isNotEmpty()

    companion object {
        /** From north clockwise. */
        val DIRECTIONS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    }
}

/** What a launch is used for, in the order of the card; [key] is its name in the data. */
enum class LaunchSiteActivity(val key: String) {
    PARAGLIDING("paragliding"),
    HANG_GLIDING("hanggliding"),
    WINCH("winch"),
    THERMALS("thermal"),
    SOARING("soaring"),
    CROSS_COUNTRY("xc"),
    FLATLAND("flatland"),
    HIKE("hike"),
}

/** The topics of the texts, in the order of the card; [key] is their name in the data. */
enum class LaunchSiteTopic(val key: String) {
    WARNINGS("warnings"),
    DESCRIPTION("description"),
    ACCESS("access"),
    RULES("rules"),
    WEATHER("weather"),
    COMMENTS("comments"),
}

data class LaunchSiteText(
    val topic: LaunchSiteTopic,
    /** The name of the source. */
    val sourceName: String,
    /** The language code of the text, or null when the source does not tell it. */
    val language: String?,
    val text: String,
    val id: String? = null,
    val englishTranslation: LaunchTextTranslation? = null,
)

/** The credit that a source of a launch asks for, with the pages of the launch at that source. */
data class LaunchSiteCredit(
    /** The key of the source in the data, such as `pge`. */
    val source: String,
    val sourceName: String,
    /** For example "© ParaglidingEarth, CC BY-SA 3.0". */
    val text: String,
    /** The https pages of the launch, one for each record of this source; the page of the source when it has none. */
    val pages: List<String>,
)
