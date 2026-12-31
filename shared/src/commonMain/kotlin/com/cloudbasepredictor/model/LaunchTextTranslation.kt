package com.cloudbasepredictor.model

import kotlinx.serialization.Serializable

/** The languages of a text and of its translation; [original] is null when the source does not tell it. */
@Serializable
data class LaunchTextLanguages(val original: String?, val translation: String)

/** An English translation of a launch-site text. */
data class LaunchTextTranslation(val text: String, val isMachine: Boolean)

internal fun LaunchSiteText.needsEnglishTranslation(appLanguageTag: String): Boolean =
    language?.let { !it.isSameLanguageAs(ENGLISH) && !it.isSameLanguageAs(appLanguageTag) } ?: true

internal fun LaunchSiteText.translationLanguages(appLanguageTag: String): LaunchTextLanguages? =
    LaunchTextLanguages(language?.languageKey(), ENGLISH)
        .takeIf { englishTranslation != null && needsEnglishTranslation(appLanguageTag) }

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
