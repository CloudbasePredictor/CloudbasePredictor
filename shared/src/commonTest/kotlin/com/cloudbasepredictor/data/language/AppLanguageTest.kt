package com.cloudbasepredictor.data.language

import kotlin.test.Test
import kotlin.test.assertEquals

class AppLanguageTest {
    @Test
    fun settingOrderIsTheSameOnEveryPlatform() {
        assertEquals(
            listOf("en", "es", "de", "ru", "zh-CN", "fr", "pt", "th", "ka"),
            AppLanguage.entries.drop(1).map { it.languageTag },
        )
        assertEquals(AppLanguage.SYSTEM, AppLanguage.entries.first())
    }

    @Test
    fun everyLanguageButSystemHasATagAndAnEndonym() {
        AppLanguage.entries.forEach { language ->
            val isSystem = language == AppLanguage.SYSTEM
            assertEquals(isSystem, language.languageTag == null, language.name)
            assertEquals(isSystem, language.endonym == null, language.name)
        }
    }

    // The browser stores the chosen language by its enum name.
    @Test
    fun namesStoredByTheBrowserStay() {
        assertEquals(
            listOf(
                "SYSTEM", "ENGLISH", "SPANISH", "GERMAN", "RUSSIAN", "CHINESE", "FRENCH", "PORTUGUESE", "THAI",
                "GEORGIAN",
            ),
            AppLanguage.entries.map { it.name },
        )
    }

    @Test
    fun fromTag_matchesTheLanguageAndTheRegionWhereOursNamesOne() {
        assertEquals(AppLanguage.GERMAN, AppLanguage.fromTag("de"))
        assertEquals(AppLanguage.GERMAN, AppLanguage.fromTag("de-AT"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("EN-us"))
        assertEquals(AppLanguage.PORTUGUESE, AppLanguage.fromTag("pt-BR"))
        assertEquals(AppLanguage.CHINESE, AppLanguage.fromTag("zh-CN"))
        assertEquals(AppLanguage.CHINESE, AppLanguage.fromTag("zh-Hans-CN"))
        assertEquals(AppLanguage.CHINESE, AppLanguage.fromTag("zh-cn"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag("zh"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag("zh-TW"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag("zh-Hant-TW"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag("it-IT"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(""))
    }
}
