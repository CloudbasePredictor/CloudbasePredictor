package com.cloudbasepredictor.data.language

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

// On Android the chosen language is the per-app locale (AppCompatDelegate.setApplicationLocales),
// which keeps the choice across restarts: via the framework on API 33+, via AppCompat's
// `autoStoreLocales` service on older versions.

/** The language currently applied, derived from the active per-app locale list. */
fun AppLanguage.Companion.current(): AppLanguage {
    val tag = AppCompatDelegate.getApplicationLocales()
        .takeUnless { it.isEmpty }
        ?.get(0)
        ?.toLanguageTag()
        ?: return AppLanguage.SYSTEM
    return fromTag(tag)
}

/** Applies [language] as the per-app locale, recreating activities as needed. */
fun AppLanguage.Companion.apply(language: AppLanguage) {
    val locales = language.languageTag
        ?.let { LocaleListCompat.forLanguageTags(it) }
        ?: LocaleListCompat.getEmptyLocaleList()
    AppCompatDelegate.setApplicationLocales(locales)
}
