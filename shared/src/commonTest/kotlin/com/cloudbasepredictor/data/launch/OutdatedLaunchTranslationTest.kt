package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.model.LaunchSiteText
import com.cloudbasepredictor.model.LaunchSiteTopic
import com.cloudbasepredictor.model.LaunchTextCatalog
import com.cloudbasepredictor.ui.preview.LaunchSitePreviewData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

class OutdatedLaunchTranslationTest {
    @Test
    fun currentTranslationsInEitherLanguageWinBeforeEarlierVersions() {
        val originals = listOf("own", "english", "earlier-own", "earlier-english").map { original(id = it) }
        val german = translations(
            "de",
            """{"machineTranslations":{"own":"Current German"},"outdatedTranslations":{
                "own":{"text":"Superseded German","by":"person"},
                "english":{"text":"Earlier German","by":"person"},
                "earlier-own":{"text":"Earlier German","by":"machine"}
            }}""",
        )
        val english = translations(
            "en",
            """{"translations":{"own":"Other current English","english":"Current English"},
                "outdatedTranslations":{
                    "earlier-own":{"text":"Other earlier English","by":"person"},
                    "earlier-english":{"text":"Earlier English","by":"person"}
                }}""",
        )
        val catalog = LaunchTextCatalog("de-AT", mapOf("en" to english, "de" to german))

        assertEquals(
            listOf("Current German", "Current English", "Earlier German", "Earlier English"),
            offers(catalog, originals),
        )
    }

    @Test
    fun onlyEarlierTranslationsOfEligibleTopicsAndLanguagesAreOffered() {
        val german = translations(
            "de",
            """{"outdatedTranslations":{"id":{"text":"Earlier German","by":"person","originalLang":"de-DE"}}}""",
        )
        val english = translations(
            "en",
            """{"outdatedTranslations":{"id":{"text":"Earlier English","by":"person","originalLang":"en-GB"}}}""",
        )
        val originals = listOf(
            original(),
            original(topic = LaunchSiteTopic.WARNINGS),
            original(topic = LaunchSiteTopic.RULES),
            original(language = "de-DE"),
            original(language = "en-GB"),
            original(language = null),
        )

        assertEquals(
            listOf("Earlier German", null, null, null, "Earlier German", null),
            offers(LaunchTextCatalog("de-AT", mapOf("en" to english, "de" to german)), originals),
        )
        assertEquals(
            listOf("Earlier English", null, null, "Earlier English", null, null),
            offers(LaunchTextCatalog("it", mapOf("en" to english)), originals),
        )
    }

    @Test
    fun damagedEntriesAreSkippedIndividuallyAndUnknownAuthorsAreMarkedAsMachine() {
        val english = translations(
            "en",
            """{"translations":{"current":"Current"},"outdatedTranslations":{
                "bad-entry":[],
                "bad-text":{"text":42,"by":"person"},
                "empty":{"text":"   ","by":"person"},
                "bad-by":{"text":"Wrong type","by":{}},
                "unknown-by":{"text":" Earlier\u202e by an unknown author ","by":"unknown"},
                "person":{"text":"Earlier by a person","by":"person"}
            }}""",
        )
        assertEquals(
            mapOf(
                "current" to ("Current" to false),
                "unknown-by" to ("Earlier by an unknown author" to true),
                "person" to ("Earlier by a person" to false),
            ),
            english.mapValues { (_, translation) -> translation.text to translation.isMachine },
        )
    }

    private fun original(
        id: String = "id",
        topic: LaunchSiteTopic = LaunchSiteTopic.DESCRIPTION,
        language: String? = "fr",
    ) = LaunchSiteText(topic, "FFVL", language, "New original", id)

    private fun translations(language: String, document: String) =
        translationTexts(Json.parseToJsonElement(document).jsonObject, language)

    private fun offers(catalog: LaunchTextCatalog, originals: List<LaunchSiteText>) =
        catalog.applyTo(LaunchSitePreviewData.sparse.copy(texts = originals)).texts.map { it.translation?.text }
}
