package com.cloudbasepredictor.model

import kotlinx.serialization.Serializable

/** The languages of a text and of its translation; [original] is null when the source does not tell it. */
@Serializable
data class LaunchTextLanguages(val original: String?, val translation: String)

data class LaunchTextTranslation(
    val text: String,
    val isMachine: Boolean,
    val language: String = ENGLISH,
    val isOutdated: Boolean = false,
    /** The language of the earlier original, used when the language of the new text is unknown. */
    val originalLanguage: String? = null,
)

class LaunchTextCatalog(
    val language: String = ENGLISH,
    private val texts: Map<String, Map<String, LaunchTextTranslation>> = emptyMap(),
) {
    fun applyTo(site: ParaglidingLaunchSite): ParaglidingLaunchSite {
        if (texts.isEmpty()) return site
        return site.copy(texts = site.texts.map { text ->
            val options = texts.mapNotNull { (tag, entries) -> entries[text.id]?.let { tag to it } }.toMap()
            val current = options.filterValues { !it.isOutdated }
            val target = translationTarget(text.language, language, current.keys)
            val selected = current[target] ?: run {
                val earlier = options.filterValues { it.isOutdated && text.canOffer(it, language) }
                earlier[earlier.keys.closestTo(language) ?: earlier.keys.closestTo(ENGLISH)]
            }
            text.copy(translation = selected)
        })
    }
}

internal fun LaunchSiteText.translationLanguages(userLanguage: String): LaunchTextLanguages? =
    translation?.takeIf { canOffer(it, userLanguage) }
        ?.let { LaunchTextLanguages(language?.languageKey(), it.language.languageKey()) }

private fun LaunchSiteText.canOffer(translation: LaunchTextTranslation, preferred: String): Boolean {
    if (translation.isOutdated && (topic == LaunchSiteTopic.WARNINGS || topic == LaunchSiteTopic.RULES)) return false
    val original = language ?: translation.originalLanguage.takeIf { translation.isOutdated }
    return translationTarget(original, preferred, setOf(translation.language)) != null
}

private fun translationTarget(original: String?, preferred: String, available: Set<String>): String? {
    if (original?.isSameLanguageAs(preferred) == true) return null
    val candidates = available.filterNot { original?.isSameLanguageAs(it) == true }
    return candidates.closestTo(preferred) ?: candidates.closestTo(ENGLISH)
}

internal fun Iterable<String>.closestTo(tag: String): String? =
    firstOrNull { it.languageKey() == tag.languageKey() } ?: firstOrNull { it.isSameLanguageAs(tag) }

/** Regions count as one language, and so do scripts unless both codes name one, as "zh-Hans" and "zh-TW" do. */
internal fun String.isSameLanguageAs(other: String): Boolean {
    val script = script()
    val otherScript = other.script()
    return primaryLanguage() == other.primaryLanguage() &&
        (script == null || otherScript == null || script == otherScript)
}

internal fun String.primaryLanguage(): String = subtags().first()

/** The language without its region, such as "fr" or "zh-hans". */
private fun String.languageKey(): String = listOfNotNull(primaryLanguage(), script()).joinToString("-")

/** The script that the code names; for Chinese also the one that its region tells. */
private fun String.script(): String? {
    // An extension, such as "u-nu-thai", starts with a single letter.
    val details = subtags().drop(1).takeWhile { it.length > 1 }
    return details.firstOrNull { it.length == SCRIPT_LENGTH && it.all(Char::isLetter) }
        ?: details.firstNotNullOfOrNull { CHINESE_SCRIPTS[it] }.takeIf { primaryLanguage() == CHINESE }
}

private fun String.subtags(): List<String> = lowercase().split('-', '_')

internal const val ENGLISH = "en"
private const val CHINESE = "zh"
private const val SCRIPT_LENGTH = 4
private val CHINESE_SCRIPTS = mapOf(
    "cn" to "hans", "sg" to "hans", "my" to "hans", "tw" to "hant", "hk" to "hant", "mo" to "hant",
)
