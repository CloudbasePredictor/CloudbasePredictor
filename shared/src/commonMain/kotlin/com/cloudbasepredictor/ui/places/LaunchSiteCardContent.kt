package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.LaunchSiteActivity
import com.cloudbasepredictor.model.LaunchSiteCredit
import com.cloudbasepredictor.model.LaunchSiteSources
import com.cloudbasepredictor.model.LaunchSiteText
import com.cloudbasepredictor.model.LaunchSiteTopic
import com.cloudbasepredictor.model.LaunchSiteWind
import com.cloudbasepredictor.model.LaunchTextCatalog
import com.cloudbasepredictor.model.LaunchTextLanguages
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.isSameLanguageAs
import com.cloudbasepredictor.model.primaryLanguage
import com.cloudbasepredictor.model.translationLanguages

/** The texts of the card of a launch site. Those with a `%s` say what stands there. */
class LaunchSiteCardTexts(
    /** The language of the app, such as "de" or "zh-Hans": texts in it come first. */
    val languageTag: String,
    /** The names of the languages that the data has so far; another one is named by its code. */
    val french: String,
    val english: String,
    /** `%s` is the name of the launch in the data, under the own name of a favorite. */
    val originalName: String,
    /** `%s` is what the directions are good for, e.g. "Wind: %s". */
    val wind: String,
    /** `%s` is the list of directions, after the best ones, e.g. "possible %s". */
    val possibleDirections: String,
    /** Of the wind rose, for screen readers. */
    val rose: String,
    /** The four lists of the wind rose for screen readers; `%s` is the list of directions. */
    val roseGood: String,
    val rosePossible: String,
    val roseBad: String,
    val roseUnknown: String,
    val activities: Map<LaunchSiteActivity, String>,
    val topics: Map<LaunchSiteTopic, String>,
    /** The button that opens all texts of the launch, and the one that closes them. */
    val more: String,
    val less: String,
    /** The button that shows the translations of the texts, and the one that shows the originals again. */
    val showTranslation: String,
    val showOriginal: String,
    /** Marks a shown translation. */
    val machineTranslation: String,
    val outdatedTranslation: String,
    /** The link to the page where the launch can be corrected. */
    val suggestChange: String,
)

/** What the card of a launch site says; the same on Android and in the browser, which only draw it. */
data class LaunchSiteCardContent(
    val title: String,
    /** The name in the data where [title] is the own name of a favorite. */
    val originalName: String?,
    val status: LaunchSiteStatusLabel?,
    /** One line each: height and sports, wind, kinds of flying. */
    val facts: List<String>,
    val coordinates: String,
    /** Null without any known direction. */
    val rose: WindRose?,
    /** The start of the closed card; null without a warning. */
    val warning: LaunchSiteCardText?,
    /** The first description, or else the first text of another topic; null without one. */
    val summary: LaunchSiteCardText?,
    /** Only on the opened card. */
    val otherNames: List<String>,
    /** All texts by topic, on the opened card. */
    val sections: List<LaunchSiteCardSection>,
    val credits: List<LaunchSiteCreditLine>,
    /** Null when no text has a translation to offer. */
    val translation: LaunchSiteTranslationButton?,
) {
    /** Whether the card has more to show than its closed form does. */
    val canOpen: Boolean get() = sections.isNotEmpty() || otherNames.isNotEmpty()
}

data class LaunchSiteCardSection(
    val title: String,
    val isWarning: Boolean,
    val texts: List<LaunchSiteCardText>,
)

data class LaunchSiteCardText(
    /**
     * The source and the language, unless that is the one of the app or not known, e.g. "FFVL · French"; for a
     * translation with its [translationMark].
     */
    val origin: String,
    /** The code of the language for screen readers; null when it is not known. */
    val language: String?,
    val text: String,
    /** Only for a translation, e.g. "French – English · machine translation": the closed card has no [origin]. */
    val translationMark: String? = null,
    /** Shown below the original on the open card. */
    val outdatedTranslation: LaunchSiteCardOutdatedTranslation? = null,
)

data class LaunchSiteCardOutdatedTranslation(val label: String, val text: String, val language: String)

/** Switches all texts of the card that have a translation, and so the choice for all [languages]. */
data class LaunchSiteTranslationButton(
    val label: String,
    val languages: Set<LaunchTextLanguages>,
    /** What a press chooses: the translations or the originals. */
    val showsTranslation: Boolean,
    /** False when all translations are of earlier versions, which only the open card shows. */
    val isOnClosedCard: Boolean,
)

/** The credit of a source: the text around the linked name of the source. */
data class LaunchSiteCreditLine(
    val before: String,
    val links: List<LaunchSiteCreditLink>,
    val after: String,
    /** Ends the last line: where the launch can be corrected. */
    val change: LaunchSiteCreditLink? = null,
)

/** [url] is https; null where the source has no page, so that its name is plain text. */
data class LaunchSiteCreditLink(val label: String, val url: String?)

/**
 * The card of [site]. [favoriteName] is the name of the favorite saved on it, which is then the title. A text with a
 * translation for the app shows it when its languages are among [translated].
 *
 * The texts of a topic come in this order: those in the language of the app, those of an unknown language, the
 * others. Nothing is left out for its language: a text says which one it is in.
 */
fun launchSiteCardContent(
    site: ParaglidingLaunchSite,
    favoriteName: String?,
    altitudeUnit: AltitudeUnit,
    rowTexts: PlaceRowTexts,
    texts: LaunchSiteCardTexts,
    translated: Set<LaunchTextLanguages> = emptySet(),
    catalog: LaunchTextCatalog = LaunchTextCatalog(texts.languageTag),
): LaunchSiteCardContent {
    val ownName = favoriteName?.trim()?.takeIf { it.isNotEmpty() && it != site.name.trim() }
    val order = compareBy<LaunchSiteText>({ it.topic }, { languageRank(it.language, texts.languageTag) })
    val sorted = catalog.applyTo(site).texts.sortedWith(order)
    fun List<LaunchSiteText>.first(topic: LaunchSiteTopic) =
        firstOrNull { it.topic == topic }?.toCardText(texts, translated, catalog.language, includeOutdated = false)
    return LaunchSiteCardContent(
        title = ownName ?: site.name,
        originalName = ownName?.let { texts.originalName.replace("%s", site.name) },
        status = launchSiteStatusLabel(site, rowTexts),
        facts = listOfNotNull(
            heightAndSports(site, altitudeUnit, texts),
            windLine(site.wind, rowTexts, texts),
            site.activities.filterNot { it in SPORTS }.labels(texts),
        ),
        coordinates = coordinatesLabel(site.latitude, site.longitude),
        rose = site.wind.takeIf { it.isKnown }?.let { WindRose(it, roseDescription(it, texts)) },
        warning = sorted.first(LaunchSiteTopic.WARNINGS),
        summary = SUMMARY_TOPICS.firstNotNullOfOrNull { sorted.first(it) },
        otherNames = site.otherNames,
        sections = sorted.groupBy { it.topic }.map { (topic, topicTexts) ->
            LaunchSiteCardSection(
                title = texts.topics.getValue(topic),
                isWarning = topic == LaunchSiteTopic.WARNINGS,
                texts = topicTexts.map { it.toCardText(texts, translated, catalog.language) },
            )
        },
        credits = creditLines(site, texts),
        translation = translationButton(sorted, texts, translated, catalog.language),
    )
}

private fun heightAndSports(
    site: ParaglidingLaunchSite,
    altitudeUnit: AltitudeUnit,
    texts: LaunchSiteCardTexts,
): String? = listOfNotNull(
    site.altitudeMeters?.let { formatSiteAltitude(it, altitudeUnit) },
    site.activities.filter { it in SPORTS }.labels(texts),
).joinToString(FACT_SEPARATOR).ifEmpty { null }

private fun List<LaunchSiteActivity>.labels(texts: LaunchSiteCardTexts): String? =
    joinToString(", ") { texts.activities.getValue(it) }.ifEmpty { null }

/** "Wind: S, SW", "Wind: best S; possible SW" or "Wind: possible SW"; null when only bad directions are known. */
private fun windLine(wind: LaunchSiteWind, rowTexts: PlaceRowTexts, texts: LaunchSiteCardTexts): String? {
    val good = wind.good.joinToString(", ")
    val possible = wind.possible.joinToString(", ")
    val directions = when {
        possible.isEmpty() -> good
        good.isEmpty() -> texts.possibleDirections.replace("%s", possible)
        else -> rowTexts.bestDirections.replace("%s", good) + "; " + texts.possibleDirections.replace("%s", possible)
    }
    return directions.ifEmpty { null }?.let { texts.wind.replace("%s", it) }
}

/** The rose in words: the wind line of the card tells neither the bad directions nor the unknown ones. */
private fun roseDescription(wind: LaunchSiteWind, texts: LaunchSiteCardTexts): String {
    val unknown = LaunchSiteWind.DIRECTIONS - (wind.good + wind.possible + wind.bad).toSet()
    val lists = listOf(
        texts.roseGood to wind.good,
        texts.rosePossible to wind.possible,
        texts.roseBad to wind.bad,
        texts.roseUnknown to unknown,
    ).filter { (_, directions) -> directions.isNotEmpty() }
        .map { (text, directions) -> text.replace("%s", directions.joinToString(", ")) }
    return (listOf(texts.rose) + lists).joinToString(". ")
}

private fun languageRank(language: String?, appLanguageTag: String): Int = when {
    language == null -> 1
    language.primaryLanguage() == appLanguageTag.primaryLanguage() -> 0
    else -> 2
}

/** The name of the language; null when that is the one of the app or not known. */
private fun languageName(language: String?, texts: LaunchSiteCardTexts): String? = when {
    language == null || language.isSameLanguageAs(texts.languageTag) -> null
    language.primaryLanguage() == "fr" -> texts.french
    language.primaryLanguage() == "en" -> texts.english
    else -> language.primaryLanguage().uppercase()
}

private fun LaunchSiteText.toCardText(
    texts: LaunchSiteCardTexts,
    translated: Set<LaunchTextLanguages>,
    userLanguage: String,
    includeOutdated: Boolean = true,
): LaunchSiteCardText {
    val chosen = translation?.takeIf { translationLanguages(userLanguage) in translated }
    val shown = chosen?.takeUnless { it.isOutdated }
    val outdated = chosen?.takeIf { includeOutdated && it.isOutdated }?.let { earlier ->
        val label = listOfNotNull(
            languageName(earlier.language, texts),
            texts.outdatedTranslation,
            texts.machineTranslation.takeIf { earlier.isMachine },
        )
        LaunchSiteCardOutdatedTranslation(label.joinToString(FACT_SEPARATOR), earlier.text, earlier.language)
    }
    val original = languageName(language, texts)
    val mark = shown?.let {
        val languages = listOfNotNull(original, languageName(it.language, texts)).joinToString(" – ").ifEmpty { null }
        val label = if (it.isMachine) texts.machineTranslation else texts.showTranslation
        listOfNotNull(languages, label).joinToString(FACT_SEPARATOR)
    }
    return LaunchSiteCardText(
        origin = listOfNotNull(sourceName, mark ?: original).joinToString(FACT_SEPARATOR),
        language = shown?.language ?: language,
        text = shown?.text ?: text,
        translationMark = mark,
        outdatedTranslation = outdated,
    )
}

/** It offers the translations as long as one of them is not shown. */
private fun translationButton(
    siteTexts: List<LaunchSiteText>,
    texts: LaunchSiteCardTexts,
    translated: Set<LaunchTextLanguages>,
    userLanguage: String,
): LaunchSiteTranslationButton? {
    val offered = siteTexts.filter { it.translationLanguages(userLanguage) != null }
    if (offered.isEmpty()) return null
    val languages = offered.mapNotNull { it.translationLanguages(userLanguage) }.toSet()
    val showsTranslation = !translated.containsAll(languages)
    val label = if (showsTranslation) texts.showTranslation else texts.showOriginal
    val isOnClosedCard = offered.any { it.translation?.isOutdated == false }
    return LaunchSiteTranslationButton(label, languages, showsTranslation, isOnClosedCard)
}

private fun creditLines(site: ParaglidingLaunchSite, texts: LaunchSiteCardTexts): List<LaunchSiteCreditLine> {
    val lines = site.credits.map { it.toLine() }
    val position = coordinatesLabel(site.latitude, site.longitude).replace(", ", "/")
    val page = "${LaunchSiteSources.CONTRIBUTE_URL}#map=$CONTRIBUTE_ZOOM/$position&place=${site.id}"
    // A link in two lines looks like two links.
    val change = LaunchSiteCreditLink(texts.suggestChange.replace(' ', '\u00A0'), page)
    return lines.dropLast(1) + lines.takeLast(1).map { it.copy(change = change) }
}

/** The name of the source inside its credit leads to the launch there; a second record of it adds the link "2". */
private fun LaunchSiteCredit.toLine(): LaunchSiteCreditLine {
    val start = text.indexOf(sourceName)
    val name = if (start >= 0) sourceName else text
    return LaunchSiteCreditLine(
        before = if (start >= 0) text.substring(0, start) else "",
        links = listOf(LaunchSiteCreditLink(name, pages.firstOrNull())) +
            pages.drop(1).mapIndexed { index, page -> LaunchSiteCreditLink("${index + 2}", page) },
        after = if (start >= 0) text.substring(start + sourceName.length) else "",
    )
}

private val SPORTS = setOf(LaunchSiteActivity.PARAGLIDING, LaunchSiteActivity.HANG_GLIDING, LaunchSiteActivity.WINCH)

/** What the closed card can start with; the warning has a place of its own, comments are the last to help. */
private val SUMMARY_TOPICS = listOf(
    LaunchSiteTopic.DESCRIPTION,
    LaunchSiteTopic.ACCESS,
    LaunchSiteTopic.RULES,
    LaunchSiteTopic.WEATHER,
    LaunchSiteTopic.COMMENTS,
)

/** Separates the parts of a line. */
const val FACT_SEPARATOR = " · "
private const val CONTRIBUTE_ZOOM = 14
