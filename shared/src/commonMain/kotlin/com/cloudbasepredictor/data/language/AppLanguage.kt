package com.cloudbasepredictor.data.language

/**
 * Languages of the app, in the order of the Language setting, on Android and on the web.
 *
 * [SYSTEM] follows the language of the device or the browser. [endonym] is the language written in
 * itself, shown as is whatever the current language, so that everyone can find their own; [SYSTEM]
 * has none and each platform labels it itself. The browser stores the chosen entry by its name, so
 * keep the names.
 */
enum class AppLanguage(
    /** BCP-47 tag of the language, or `null` to follow the system. */
    val languageTag: String?,
    /** The language written in itself, or `null` for [SYSTEM]. */
    val endonym: String?,
) {
    SYSTEM(null, null),
    ENGLISH("en", "English"),
    SPANISH("es", "Español"),
    GERMAN("de", "Deutsch"),
    RUSSIAN("ru", "Русский"),
    CHINESE("zh-CN", "中文（简体）"),
    FRENCH("fr", "Français"),
    PORTUGUESE("pt", "Português"),
    THAI("th", "ไทย"),
    GEORGIAN("ka", "ქართული"),
    ;

    companion object {
        /**
         * The language of [tag] (BCP-47, e.g. "de-DE" or "zh-Hans-CN"), or [SYSTEM] when there is none
         * of ours. The primary language must match, and the region too where ours names one.
         */
        fun fromTag(tag: String): AppLanguage {
            val requested = LanguageAndRegion.parse(tag)
            return entries.firstOrNull { language ->
                val candidate = language.languageTag?.let(LanguageAndRegion::parse) ?: return@firstOrNull false
                candidate.language == requested.language &&
                    (candidate.region.isEmpty() || candidate.region == requested.region)
            } ?: SYSTEM
        }
    }
}

/** The primary language and the region of a BCP-47 tag, lower and upper case; empty when absent. */
private data class LanguageAndRegion(val language: String, val region: String) {
    companion object {
        fun parse(tag: String): LanguageAndRegion {
            val subtags = tag.split('-')
            val language = subtags.first().lowercase()
            // The region follows the language and an optional script: two letters or three digits.
            val region = subtags.drop(1)
                .takeWhile { it.length in 2..4 }
                .firstOrNull { subtag ->
                    (subtag.length == 2 && subtag.all(Char::isLetter)) ||
                        (subtag.length == 3 && subtag.all(Char::isDigit))
                }
                .orEmpty()
                .uppercase()
            return LanguageAndRegion(language, region)
        }
    }
}
