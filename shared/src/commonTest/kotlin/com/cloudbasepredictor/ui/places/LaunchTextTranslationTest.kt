package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.LaunchTextCatalog
import com.cloudbasepredictor.model.LaunchSiteText
import com.cloudbasepredictor.model.LaunchSiteTopic
import com.cloudbasepredictor.model.LaunchTextLanguages
import com.cloudbasepredictor.model.LaunchTextTranslation
import com.cloudbasepredictor.model.translationLanguages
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
    fun onlyEnglishIsOffered_andAnEnglishOrAppLanguageOriginalHasNoOffer() {
        assertEquals(LaunchTextLanguages("fr", "en"), text("fr-ca").translationLanguages("en"))
        assertEquals(LaunchTextLanguages(null, "en"), text(null).translationLanguages("de"))
        assertEquals(LaunchTextLanguages("zh-hant", "en"), text("zh-TW").translationLanguages("zh-CN"))
        assertNull(text("fr-ca").translationLanguages("fr-FR"))
        assertNull(text("zh").translationLanguages("zh-CN"), "the script is not told")
        assertNull(text("en-gb").translationLanguages("de"))
    }

    @Test
    fun aLocalTranslationCanReplaceAnEnglishOriginalAndMatchesChineseScripts() {
        val original = text("en-GB").copy(id = "text", translation = null)
        val site = LaunchSitePreviewData.sparse.copy(texts = listOf(original))
        val options = listOf("zh-Hans", "zh-Hant", "en").associateWith { tag ->
            mapOf("text" to LaunchTextTranslation("in $tag", false, tag))
        }
        val catalog = LaunchTextCatalog("zh-TW", options)
        assertEquals("zh-Hant", catalog.applyTo(site).texts.single().translation?.language)
        assertNull(LaunchTextCatalog("en-US", options).applyTo(site).texts.single().translation)
    }

    @Test
    fun theOriginalIsShownFirst_andTheButtonOffersTheTranslation() {
        val card = content(LaunchSitePreviewData.translatable)

        val button = LaunchSiteTranslationButton("Translation", frenchToEnglish, true, isOnClosedCard = true)
        assertEquals(button, card.translation)
        assertEquals(content(LaunchSitePreviewData.twoSources).sections, card.sections)
        assertNull(card.warning?.translationMark)
    }

    @Test
    fun theChosenTranslations_standInThePlaceOfTheirOriginals() {
        val card = content(LaunchSitePreviewData.translatable, translated = frenchToEnglish)

        val button = LaunchSiteTranslationButton("Original", frenchToEnglish, false, isOnClosedCard = true)
        assertEquals(button, card.translation)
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
    fun theMarkNamesEnglishInAGermanCard_andOnlyLabelsMachineTranslationsAsSuch() {
        val machine = text("fr")
        val human = machine.copy(translation = LaunchTextTranslation("By a person", isMachine = false))
        val translated = setOf(assertNotNull(machine.translationLanguages("de")))

        val card = card("de", translated, machine, human)
        assertEquals(
            listOf("FFVL · French – English · machine translation", "FFVL · French – English · Translation"),
            card.sections.single().texts.map { it.origin },
        )
    }

    @Test
    fun anEarlierTranslationNamesItsLanguage_andAloneOffersNoButtonOnTheClosedCard() {
        val right = text("fr")
        val earlier = right.copy(translation = right.translation?.copy(isOutdated = true))
        val translated = setOf(assertNotNull(right.translationLanguages("de")))

        val card = card("de", translated, earlier)
        assertEquals(
            "English · Translation of an earlier version · machine translation",
            card.sections.single().texts.single().outdatedTranslation?.label,
        )
        assertEquals(false, card.translation?.isOnClosedCard)
        assertEquals(true, card("de", translated, earlier, right).translation?.isOnClosedCard)
    }

    @Test
    fun oneButtonSwitchesAllPairsOfTheCard() {
        val texts = arrayOf(text("fr"), text(null), text("en"))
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
        assertNull(card("fr", emptySet(), text("fr")).translation)
        assertNull(content(LaunchSitePreviewData.sparse).translation)
    }

    private fun text(language: String?) = LaunchSiteText(
        LaunchSiteTopic.DESCRIPTION, "FFVL", language, "original",
        translation = LaunchTextTranslation("In English", isMachine = true),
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
