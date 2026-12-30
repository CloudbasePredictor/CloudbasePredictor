package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.model.LaunchSiteActivity
import com.cloudbasepredictor.model.LaunchSiteCredit
import com.cloudbasepredictor.model.LaunchSiteStatus
import com.cloudbasepredictor.model.LaunchSiteText
import com.cloudbasepredictor.model.LaunchSiteTopic
import com.cloudbasepredictor.model.LaunchSiteWind
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.util.toFixedDecimalString
import kotlinx.serialization.Serializable

/** A tile of the combined launch-site database: the launches of 2 by 2 degrees. */
@Serializable
class LaunchSiteTileFile(
    val launches: List<LaunchSiteRecord> = emptyList(),
)

/** A launch as the data has it. Fields that the apps do not show are left unread. */
@Serializable
class LaunchSiteRecord(
    val id: String = "",
    /** `hill`, `winch`; empty when no source tells it. */
    val launchBy: List<String> = emptyList(),
    val name: String = "",
    val otherNames: List<LaunchSiteRecordName> = emptyList(),
    val lat: Double? = null,
    val lon: Double? = null,
    val elevation: Double? = null,
    val country: String? = null,
    val sports: List<String> = emptyList(),
    val flying: List<String> = emptyList(),
    val wind: LaunchSiteRecordWind = LaunchSiteRecordWind(),
    val status: String? = null,
    /** By topic. */
    val texts: Map<String, List<LaunchSiteRecordText>> = emptyMap(),
    val links: List<LaunchSiteRecordLink> = emptyList(),
    val members: List<String> = emptyList(),
)

@Serializable
class LaunchSiteRecordName(val name: String = "")

@Serializable
class LaunchSiteRecordWind(
    val good: List<String> = emptyList(),
    val possible: List<String> = emptyList(),
    val bad: List<String> = emptyList(),
)

@Serializable
class LaunchSiteRecordText(
    val source: String = "",
    val lang: String = "",
    val text: String = "",
    /** By language. */
    val machineTranslations: Map<String, String> = emptyMap(),
)

@Serializable
class LaunchSiteRecordLink(val source: String = "", val url: String = "")

/**
 * The launch for the apps, credited by [sources]; null without an id or a valid position. One without a name is
 * called by another name of it, or else by its position. The texts are cleaned here once: whatever the data holds,
 * a card gets plain text and https links.
 */
fun LaunchSiteRecord.toDomainModel(sources: List<LaunchSiteSnapshotSourceInfo>): ParaglidingLaunchSite? {
    val siteId = id.trim()
    val latitude = lat?.takeIf { it.isFinite() && it in -MAXIMUM_LATITUDE..MAXIMUM_LATITUDE }
    val longitude = lon?.takeIf { it.isFinite() && it in -MAXIMUM_LONGITUDE..MAXIMUM_LONGITUDE }
    if (latitude == null || longitude == null || siteId.isEmpty()) return null
    val names = (listOf(name) + otherNames.map { it.name }).map { it.cleanLine() }.filter { it.isNotEmpty() }.distinct()
    val siteName = names.firstOrNull()
        ?: listOf(latitude, longitude).joinToString(", ") { it.toFixedDecimalString(COORDINATE_DECIMALS) }
    val records = members.ifEmpty { listOf(siteId) }
    return ParaglidingLaunchSite(
        id = siteId,
        name = siteName,
        latitude = latitude,
        longitude = longitude,
        altitudeMeters = elevation?.takeIf { it.isFinite() }?.toInt(),
        countryCode = country?.trim()?.ifEmpty { null },
        members = records,
        otherNames = names.drop(1),
        status = LaunchSiteStatus.entries.firstOrNull { it.name.lowercase() == status },
        wind = wind.toDomainModel(),
        activities = (sports + launchBy + flying).toSet().let { keys ->
            LaunchSiteActivity.entries.filter { it.key in keys }
        },
        texts = domainTexts(sources),
        credits = credits(records, sources),
    )
}

/** A direction counts once, for the best that the data says about it. */
private fun LaunchSiteRecordWind.toDomainModel(): LaunchSiteWind {
    val directions = LaunchSiteWind.DIRECTIONS
    val goodOnes = directions.filter { it in good }
    val possibleOnes = directions.filter { it in possible && it !in goodOnes }
    return LaunchSiteWind(goodOnes, possibleOnes, directions.filter { it in bad && it !in goodOnes + possibleOnes })
}

private fun LaunchSiteRecord.domainTexts(sources: List<LaunchSiteSnapshotSourceInfo>): List<LaunchSiteText> =
    LaunchSiteTopic.entries.flatMap { topic ->
        texts[topic.key].orEmpty().mapNotNull { text ->
            text.text.cleanText().ifEmpty { null }?.let { cleaned ->
                LaunchSiteText(
                    topic = topic,
                    sourceName = sources.nameOf(text.source),
                    language = text.lang.cleanLanguage(),
                    text = cleaned,
                    machineTranslations = text.cleanTranslations(),
                )
            }
        }
    }

private fun LaunchSiteRecordText.cleanTranslations(): Map<String, String> =
    machineTranslations.mapNotNull { (tag, translation) ->
        val language = tag.cleanLanguage()
        val cleaned = translation.cleanText()
        if (language == null || cleaned.isEmpty()) null else language to cleaned
    }.toMap()

/** The language code; null when the language is not known. */
private fun String.cleanLanguage(): String? =
    trim().lowercase().takeIf { it.isNotEmpty() && it != UNDETERMINED_LANGUAGE }

private fun LaunchSiteRecord.credits(
    records: List<String>,
    sources: List<LaunchSiteSnapshotSourceInfo>,
): List<LaunchSiteCredit> = records.map { it.substringBefore(':') }.distinct().map { key ->
    val source = sources.firstOrNull { it.key == key }
    val name = sources.nameOf(key)
    LaunchSiteCredit(
        source = key,
        sourceName = name,
        text = source?.attributionShort?.cleanLine()?.ifEmpty { null } ?: "© $name",
        pages = links.filter { it.source == key }.mapNotNull { it.url.toSafeLink() }
            .ifEmpty { listOfNotNull(source?.url?.toSafeLink()) },
    )
}

private fun List<LaunchSiteSnapshotSourceInfo>.nameOf(key: String): String =
    firstOrNull { it.key == key }?.name?.cleanLine()?.ifEmpty { null } ?: key

/** Keeps only web links (upgraded to https); any other scheme from the data is dropped. */
private fun String.toSafeLink(): String? {
    val link = trim()
    return when {
        link.any { it.isWhitespace() || it.isUnwanted() } -> null
        link.startsWith(HTTPS_PREFIX, ignoreCase = true) -> HTTPS_PREFIX + link.substring(HTTPS_PREFIX.length)
        link.startsWith(HTTP_PREFIX, ignoreCase = true) -> HTTPS_PREFIX + link.substring(HTTP_PREFIX.length)
        else -> null
    }?.takeIf { it.length > HTTPS_PREFIX.length }
}

/** One line without control characters. */
internal fun String.cleanLine(): String = filterNot { it.isUnwanted() }.replace(WHITESPACE, " ").trim()

/** Keeps the lines and at most one empty line between them. */
private fun String.cleanText(): String = replace("\r\n", "\n")
    .replace('\r', '\n')
    .filterNot { it.isUnwanted() }
    .lineSequence()
    .joinToString("\n") { it.replace(WHITESPACE, " ").trim() }
    .replace(EMPTY_LINES, "\n\n")
    .trim()

/** Control characters, and the marks that turn the direction of the text around them. */
private fun Char.isUnwanted(): Boolean =
    (isISOControl() && this != '\n' && this != '\t') || this in '\u202A'..'\u202E' || this in '\u2066'..'\u2069'

private val WHITESPACE = Regex("\\s+")
private val EMPTY_LINES = Regex("\n{3,}")

/** ISO 639: the language of the text is not known. */
private const val UNDETERMINED_LANGUAGE = "und"
private const val HTTP_PREFIX = "http://"
private const val HTTPS_PREFIX = "https://"
private const val COORDINATE_DECIMALS = 4
private const val MAXIMUM_LATITUDE = 90.0
private const val MAXIMUM_LONGITUDE = 180.0
