package com.cloudbasepredictor.web.i18n

import com.cloudbasepredictor.data.language.AppLanguage

/*
 * How the web offers the languages of the app ([AppLanguage], shared with Android). [AppLanguage.SYSTEM]
 * follows the browser locale. Every language has a full [WebStrings] translation provided by
 * [webStringsFor].
 *
 * The whole web UI is drawn on a Skia canvas, which can only use fonts loaded into the Wasm runtime;
 * it never falls back to the fonts installed on the visitor's device. The bundled font draws Latin
 * and Cyrillic text. Text in the Georgian, Thai and Chinese scripts is drawn as empty boxes, so a
 * language is offered — and picked up from the browser locale — only while [canvasFontAvailable] is
 * true. The translations of the other languages stay in place and become reachable again once a font
 * for their script is loaded.
 */

/** Whether the bundled canvas font draws the script of this language, judged by its endonym. */
val AppLanguage.canvasFontAvailable: Boolean
    get() = endonym?.usesOnlyCanvasFontScripts() ?: true

/** The name in the Language setting: the endonym, as is conventional for a language picker. */
val AppLanguage.displayName: String
    get() = endonym ?: "System"

/**
 * Resolves this preference to the language whose strings are shown. [AppLanguage.SYSTEM] follows the
 * browser locale; a language the canvas cannot draw falls back to English instead of showing empty boxes.
 */
fun AppLanguage.resolve(systemTag: String?): AppLanguage = when {
    this == AppLanguage.SYSTEM -> WebLanguages.fromTag(systemTag)
    canvasFontAvailable -> this
    else -> AppLanguage.ENGLISH
}

object WebLanguages {
    /** Languages the user can pick, excluding [AppLanguage.SYSTEM], in the order of the app. */
    val selectable: List<AppLanguage> =
        AppLanguage.entries.filter { it != AppLanguage.SYSTEM && it.canvasFontAvailable }

    /** Options of the Language setting: [AppLanguage.SYSTEM] first, then every [selectable] language. */
    val menuOptions: List<AppLanguage> = listOf(AppLanguage.SYSTEM) + selectable

    /** Maps a BCP-47 tag (e.g. "de-DE") to a [selectable] language by its primary subtag, else English. */
    fun fromTag(tag: String?): AppLanguage {
        val primary = tag?.substringBefore('-')?.lowercase()
        return selectable.firstOrNull { it.languageTag?.substringBefore('-')?.lowercase() == primary }
            ?: AppLanguage.ENGLISH
    }
}

/**
 * True when every letter of this text belongs to a script the bundled canvas font is known to draw
 * (Latin and Cyrillic). Digits, punctuation and symbols are ignored: they do not identify a script.
 */
internal fun String.usesOnlyCanvasFontScripts(): Boolean =
    none { char -> char.isLetter() && canvasFontLetterRanges.none { range -> char in range } }

private val canvasFontLetterRanges = listOf(
    '\u0041'..'\u024F', // Basic Latin through Latin Extended-B
    '\u0400'..'\u052F', // Cyrillic and Cyrillic Supplement
    '\u1E00'..'\u1EFF', // Latin Extended Additional
)
