package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.LaunchSiteCredit
import com.cloudbasepredictor.model.LaunchSiteSources
import com.cloudbasepredictor.model.LaunchSiteText
import com.cloudbasepredictor.model.LaunchSiteTopic
import com.cloudbasepredictor.model.LaunchSiteWind
import com.cloudbasepredictor.ui.preview.LaunchSitePreviewData
import com.cloudbasepredictor.ui.preview.LaunchSitePreviewData.content
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LaunchSiteCardContentTest {
    private val twoSources = LaunchSitePreviewData.twoSources

    @Test
    fun aLaunchOfTwoSources_tellsItsFactsAndCreditsBoth() {
        val card = content(twoSources)

        assertEquals(
            listOf("1767 m · paragliding, hang gliding", "Wind: N, NE, E, SE, S, SW", "thermals, soaring, XC"),
            card.facts,
        )
        assertEquals("42.7681, 0.5797", card.coordinates)
        assertNull(card.status, "an open launch needs no label")
        assertEquals("Attention aux lignes.\nBrise forte l'après-midi.", card.warning?.text)
        assertEquals("Wide grass slope beside the top station.", card.summary?.text)
        assertTrue(card.canOpen)
        assertEquals(
            listOf("Warnings", "Description", "How to get there", "Rules", "Weather", "Comments"),
            card.sections.map { it.title },
        )
        assertEquals(listOf(true, false, false, false, false, false), card.sections.map { it.isWarning })
        assertEquals(listOf("ParaglidingEarth", "FFVL · French"), card.sections[1].texts.map { it.origin })
        assertEquals(
            listOf(
                LaunchSiteCreditLine(
                    before = "© ",
                    links = listOf(
                        LaunchSiteCreditLink("ParaglidingEarth", "https://www.paraglidingearth.com/?site=2761"),
                    ),
                    after = ", CC BY-SA 3.0",
                ),
                LaunchSiteCreditLine(
                    before = "© ",
                    links = listOf(LaunchSiteCreditLink("FFVL", "https://federation.ffvl.fr/terrain/529")),
                    after = ", 2026-12-28, Licence Ouverte 2.0",
                ),
            ),
            card.credits,
        )
    }

    @Test
    fun aSparseLaunch_hasNothingToOpen() {
        val card = content(LaunchSitePreviewData.sparse)

        assertFalse(card.canOpen)
        assertNull(card.rose)
        assertNull(card.warning)
        assertNull(card.summary)
        assertEquals(listOf("625 m · paragliding"), card.facts)
        assertEquals(1, card.credits.size)
    }

    @Test
    fun textsInTheLanguageOfTheAppComeFirst_thenThoseOfAnUnknownOne() {
        val byLanguage = listOf("de" to "Wiese", "fr" to "Herbe", null to "Grass", "fr-CA" to "Pré")
        val site = twoSources.copy(
            texts = byLanguage.map { (language, text) ->
                LaunchSiteText(LaunchSiteTopic.DESCRIPTION, "FFVL", language, text)
            },
        )
        fun texts(languageTag: String) = launchSiteCardContent(
            site, null, AltitudeUnit.METERS, PlacesSheetPreviewData.rowTexts, textsIn(languageTag),
        ).sections.single().texts
        fun order(languageTag: String) = texts(languageTag).map { it.text }

        assertEquals(listOf("Grass", "Wiese", "Herbe", "Pré"), order("en"))
        assertEquals(listOf("Herbe", "Pré", "Grass", "Wiese"), order("fr"))
        assertEquals(listOf("Wiese", "Grass", "Herbe", "Pré"), order("de-AT"))
        assertEquals(listOf("FFVL", "FFVL · DE", "FFVL · French", "FFVL · French"), texts("en").map { it.origin })
        assertEquals("FFVL", texts("fr").first().origin, "the language of the app needs no name")
    }

    @Test
    fun theClosedCard_startsWithTheFirstTopicThatHasAText() {
        val rules = twoSources.copy(texts = twoSources.texts.filter { it.topic == LaunchSiteTopic.RULES })
        assertEquals("Respecter les zones de pâturage.", content(rules).summary?.text)

        val warnings = twoSources.copy(texts = twoSources.texts.filter { it.topic == LaunchSiteTopic.WARNINGS })
        assertNull(content(warnings).summary, "a warning is shown in its own place")
        assertNotNull(content(warnings).warning)
    }

    @Test
    fun theWind_isInWordsToo() {
        fun wind(
            good: List<String> = emptyList(),
            possible: List<String> = emptyList(),
            bad: List<String> = emptyList(),
        ) =
            content(twoSources.copy(wind = LaunchSiteWind(good, possible, bad)))

        assertEquals("Wind: best S; possible SW", wind(listOf("S"), listOf("SW")).facts[1])
        assertEquals("Wind: possible SW", wind(possible = listOf("SW")).facts[1])
        assertEquals("thermals, soaring, XC", wind(bad = listOf("N")).facts[1], "no line for bad directions alone")
        assertEquals(
            "Wind directions. Good: S. Possible: SW. Unsuitable: N, NE. No data: E, SE, W, NW",
            wind(listOf("S"), listOf("SW"), listOf("N", "NE")).rose?.description,
        )
    }

    @Test
    fun theRose_drawsEachRatingWithItsOwnLength() {
        val rose = WindRose(LaunchSiteWind(good = listOf("N"), possible = listOf("E"), bad = listOf("S")), "")

        assertEquals(
            listOf(
                WindRoseSector(WindRoseRating.GOOD, -110f),
                WindRoseSector(WindRoseRating.POSSIBLE, -20f),
                WindRoseSector(WindRoseRating.BAD, 70f),
            ),
            rose.sectors,
        )
        assertEquals(3, WindRoseRating.entries.map { it.reach }.distinct().size)
    }

    @Test
    fun aFavoriteOnTheLaunch_isTheTitle() {
        val card = content(twoSources, favoriteName = "My hill")

        assertEquals("My hill", card.title)
        assertEquals("Original name: Superbagneres", card.originalName)
        assertNull(content(twoSources, favoriteName = " Superbagneres ").originalName)
        assertEquals("Superbagneres", content(twoSources, favoriteName = " ").title)
    }

    @Test
    fun aSecondRecordOfASource_hasItsOwnLink() {
        val credit = LaunchSiteCredit("pge", "ParaglidingEarth", "© World pilots", listOf("https://a/1", "https://a/2"))

        val line = content(twoSources.copy(credits = listOf(credit))).credits.single()

        assertEquals("", line.before + line.after)
        assertEquals(
            listOf(LaunchSiteCreditLink("© World pilots", "https://a/1"), LaunchSiteCreditLink("2", "https://a/2")),
            line.links,
        )
    }

    @Test
    fun theMap_creditsASourceThatIsNewInTheData() {
        val credit = LaunchSiteCredit("dhv", "DHV", "© DHV", emptyList())
        val sites = listOf(twoSources, twoSources.copy(credits = twoSources.credits + credit))

        assertEquals(listOf("DHV"), LaunchSiteSources.newNames(sites))
        assertEquals(emptyList(), LaunchSiteSources.newNames(listOf(twoSources)))
    }

    private fun textsIn(languageTag: String) = with(LaunchSitePreviewData.cardTexts) {
        LaunchSiteCardTexts(
            languageTag, french, originalName, wind, possibleDirections, rose, roseGood, rosePossible, roseBad,
            roseUnknown, activities, topics, more, less,
        )
    }
}
