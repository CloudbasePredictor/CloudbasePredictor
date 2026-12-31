package com.cloudbasepredictor.model

import kotlinx.serialization.Serializable

/** The languages of a text and of its translation; [original] is null when the source does not tell it. */
@Serializable
data class LaunchTextLanguages(val original: String?, val translation: String)

/** The machine translation that the card can show in the place of a text. */
internal class LaunchTextTranslation(
    val languages: LaunchTextLanguages,
    /** The language code of [text]. */
    val language: String,
    val text: String,
)

/**
 * The translation into the language of the app, or else into English; null without one, and for a text that is in the
 * language of the app already.
 */
internal fun LaunchSiteText.translationFor(appLanguageTag: String): LaunchTextTranslation? {
    if (language?.isSameLanguageAs(appLanguageTag) == true) return null
    val others = machineTranslations.keys.filterNot { language?.isSameLanguageAs(it) == true }
    return (others.closestTo(appLanguageTag) ?: others.closestTo(ENGLISH))?.let { target ->
        LaunchTextTranslation(
            languages = LaunchTextLanguages(original = language?.languageKey(), translation = target.languageKey()),
            language = target,
            text = machineTranslations.getValue(target),
        )
    }
}

/** Regions count as one language, and so do scripts unless both codes name one, as "zh-Hans" and "zh-TW" do. */
internal fun String.isSameLanguageAs(other: String): Boolean {
    val script = script()
    val otherScript = other.script()
    return primaryLanguage() == other.primaryLanguage() &&
        (script == null || otherScript == null || script == otherScript)
}

internal fun String.primaryLanguage(): String = subtags().first()

private fun List<String>.closestTo(tag: String): String? =
    firstOrNull { it.languageKey() == tag.languageKey() } ?: firstOrNull { it.isSameLanguageAs(tag) }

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

private const val ENGLISH = "en"
private const val CHINESE = "zh"
private const val SCRIPT_LENGTH = 4
private val CHINESE_SCRIPTS = mapOf(
    "cn" to "hans", "sg" to "hans", "my" to "hans", "tw" to "hant", "hk" to "hant", "mo" to "hant",
)
