package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.LaunchSiteText
import com.cloudbasepredictor.model.LaunchSiteTopic
import com.cloudbasepredictor.model.LaunchTextLanguages
import com.cloudbasepredictor.model.translationFor
import com.cloudbasepredictor.ui.preview.LaunchSitePreviewData
import com.cloudbasepredictor.ui.preview.LaunchSitePreviewData.content
import com.cloudbasepredictor.ui.preview.LaunchSitePreviewData.frenchToEnglish
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LaunchTextTranslationTest {
    @Test
    fun theTranslationIsThatOfTheApp_elseTheEnglishOne() {
        fun target(app: String, vararg translations: String) = text("fr", *translations).translationFor(app)?.language

        assertEquals("de", target("de-AT", "en", "de"))
        assertEquals("en", target("de-AT", "es", "en"))
        assertEquals("en-gb", target("en", "de", "en-gb"))
        assertNull(target("de", "es"), "neither German nor English")
        assertNull(target("de"), "no translation at all")
    }

    @Test
    fun aTextInTheLanguageOfTheApp_hasNoOffer() {
        assertNull(text("fr", "en").translationFor("fr"))
        assertNull(text("fr-ca", "en").translationFor("fr-FR"))
        assertNull(text("en", "en").translationFor("de"), "a translation into its own language")
        assertEquals("de", text("en", "de").translationFor("de")?.language)
    }

    @Test
    fun chineseScriptsAreTwoLanguages_whereTheCodesTellThem() {
        fun target(original: String, app: String, vararg translations: String) =
            text(original, *translations).translationFor(app)?.language

        assertEquals("zh-hans", target("fr", "zh-CN", "zh-hant", "zh-hans"))
        assertEquals("en", target("fr", "zh-CN", "zh-tw", "en"))
        assertEquals("zh", target("fr", "zh-CN", "en", "zh"))
        assertEquals("zh-hans", target("zh-hant", "zh-CN", "en", "zh-hans"))
        assertNull(target("zh", "zh-CN", "en"), "the script is not told")
        assertNull(target("zh-hans", "zh-CN", "en"))
        assertEquals("th", target("fr", "th-TH-u-nu-thai", "en", "th"), "the digits are no script")
    }

    @Test
    fun thePairOfLanguages_hasNoRegion_andKnowsAnUnknownOriginal() {
        assertEquals(LaunchTextLanguages("fr", "en"), text("fr-ca", "en-gb").translationFor("en")?.languages)
        assertEquals(LaunchTextLanguages(null, "en"), text(null, "en").translationFor("en")?.languages)
        assertEquals(LaunchTextLanguages("fr", "zh-hans"), text("fr", "zh-cn").translationFor("zh-CN")?.languages)
    }

    @Test
    fun theOriginalIsShownFirst_andTheButtonOffersTheTranslation() {
        val card = content(LaunchSitePreviewData.translatable)

        assertEquals(LaunchSiteTranslationButton("Translation", frenchToEnglish, true), card.translation)
        assertEquals(content(LaunchSitePreviewData.twoSources).sections, card.sections)
        assertNull(card.warning?.translationMark)
    }

    @Test
    fun theChosenTranslations_standInThePlaceOfTheirOriginals() {
        val card = content(LaunchSitePreviewData.translatable, translated = frenchToEnglish)

        assertEquals(LaunchSiteTranslationButton("Original", frenchToEnglish, false), card.translation)
        assertEquals(
            listOf(
                "ParaglidingEarth" to "Wide grass slope beside the top station.",
                "FFVL · French · machine translation" to "Large grassy launch near the station.",
            ),
            card.sections[1].texts.map { it.origin to it.text },
            "the order is that of the originals",
        )
        assertEquals("en", card.sections[1].texts[1].language)
        val rules = card.sections[3].texts.single()
        assertEquals("FFVL · French", rules.origin, "a text without a translation stays")
        assertEquals("fr", rules.language)
    }

    @Test
    fun theClosedCard_marksEachTranslatedText() {
        val card = content(LaunchSitePreviewData.translatable, translated = frenchToEnglish)

        assertEquals("Watch out for the power lines.\nStrong breeze in the afternoon.", card.warning?.text)
        assertEquals("French · machine translation", card.warning?.translationMark)
        assertEquals("en", card.warning?.language)
        assertNull(card.summary?.translationMark, "the original of ParaglidingEarth")
    }

    @Test
    fun theMark_namesTheLanguageOfTheTranslationUnlessTheAppSpeaksIt() {
        fun origin(app: String, original: String?, target: String): String {
            val pair = assertNotNull(text(original, target).translationFor(app)).languages
            return card(app, setOf(pair), text(original, target)).sections.single().texts.single().origin
        }

        assertEquals("FFVL · French → English · machine translation", origin("de", "fr", "en"))
        assertEquals("FFVL · French · machine translation", origin("de", "fr", "de"))
        assertEquals("FFVL · English · machine translation", origin("de", "en", "de"))
        assertEquals("FFVL · IT → English · machine translation", origin("de", "it", "en"))
        assertEquals("FFVL · machine translation", origin("en", null, "en"))
        assertEquals("FFVL · → English · machine translation", origin("de", null, "en"))
        assertEquals("FFVL · ZH · machine translation", origin("zh-CN", "zh-hant", "zh-hans"))
    }

    @Test
    fun oneButtonSwitchesAllPairsOfTheCard() {
        val texts = arrayOf(text("fr", "en"), text(null, "en"), text("en", "fr"))
        val unknownToEnglish = LaunchTextLanguages(null, "en")
        val both = frenchToEnglish + unknownToEnglish

        assertEquals(both, card("en", emptySet(), *texts).translation?.languages)
        val partly = card("en", frenchToEnglish, *texts)
        assertEquals("Translation", partly.translation?.label, "one text still has a translation to show")
        assertEquals(
            listOf("FFVL", "FFVL", "FFVL · French · machine translation"),
            partly.sections.single().texts.map { it.origin },
        )
        assertEquals("Original", card("en", both, *texts).translation?.label)
    }

    @Test
    fun withoutAnOffer_theCardHasNoButton() {
        assertNull(content(LaunchSitePreviewData.twoSources, translated = frenchToEnglish).translation)
        assertNull(card("fr", emptySet(), text("fr", "en")).translation)
        assertNull(content(LaunchSitePreviewData.sparse).translation)
    }

    private fun text(language: String?, vararg translations: String) = LaunchSiteText(
        LaunchSiteTopic.DESCRIPTION, "FFVL", language, "original", translations.associateWith { "in $it" },
    )

    private fun card(app: String, translated: Set<LaunchTextLanguages>, vararg texts: LaunchSiteText) =
        launchSiteCardContent(
            site = LaunchSitePreviewData.sparse.copy(texts = texts.toList()),
            favoriteName = null,
            altitudeUnit = AltitudeUnit.METERS,
            rowTexts = PlacesSheetPreviewData.rowTexts,
            texts = LaunchSitePreviewData.cardTexts(app),
            translated = translated,
        )
}
