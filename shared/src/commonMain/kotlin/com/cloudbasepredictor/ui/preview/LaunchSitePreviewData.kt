@file:Suppress("FunctionNaming", "MagicNumber")

package com.cloudbasepredictor.ui.preview

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.LaunchSiteActivity
import com.cloudbasepredictor.model.LaunchSiteCredit
import com.cloudbasepredictor.model.LaunchSiteStatus
import com.cloudbasepredictor.model.LaunchSiteText
import com.cloudbasepredictor.model.LaunchSiteTopic
import com.cloudbasepredictor.model.LaunchSiteWind
import com.cloudbasepredictor.model.LaunchTextLanguages
import com.cloudbasepredictor.model.LaunchTextTranslation
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.ui.places.LaunchSiteCardTexts
import com.cloudbasepredictor.ui.places.LaunchSiteStatusLabel
import com.cloudbasepredictor.ui.places.WindRose
import com.cloudbasepredictor.ui.places.launchSiteCardContent
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

private val TRANSLATIONS = mapOf(
    "Attention aux lignes.\nBrise forte l'après-midi." to
        "Watch out for the power lines.\nStrong breeze in the afternoon.",
    "Grand décollage en herbe près de la station." to "Large grassy launch near the station.",
)

/** Launches with much and with little to say, for the previews and tests of the launch-site card. */
object LaunchSitePreviewData {
    val cardTexts = cardTexts(languageTag = "en")

    /** The English texts in an app that speaks [languageTag]. */
    fun cardTexts(languageTag: String) = LaunchSiteCardTexts(
        languageTag = languageTag,
        french = "French",
        english = "English",
        originalName = "Original name: %s",
        wind = "Wind: %s",
        possibleDirections = "possible %s",
        rose = "Wind directions",
        roseGood = "Good: %s",
        rosePossible = "Possible: %s",
        roseBad = "Unsuitable: %s",
        roseUnknown = "No data: %s",
        activities = mapOf(
            LaunchSiteActivity.PARAGLIDING to "paragliding",
            LaunchSiteActivity.HANG_GLIDING to "hang gliding",
            LaunchSiteActivity.WINCH to "winch",
            LaunchSiteActivity.THERMALS to "thermals",
            LaunchSiteActivity.SOARING to "soaring",
            LaunchSiteActivity.CROSS_COUNTRY to "XC",
            LaunchSiteActivity.FLATLAND to "flatland",
            LaunchSiteActivity.HIKE to "hike and fly",
        ),
        topics = mapOf(
            LaunchSiteTopic.WARNINGS to "Warnings",
            LaunchSiteTopic.DESCRIPTION to "Description",
            LaunchSiteTopic.ACCESS to "How to get there",
            LaunchSiteTopic.RULES to "Rules",
            LaunchSiteTopic.WEATHER to "Weather",
            LaunchSiteTopic.COMMENTS to "Comments",
        ),
        more = "More",
        less = "Less",
        showTranslation = "Translation",
        showOriginal = "Original",
        machineTranslation = "machine translation",
        outdatedTranslation = "Translation of an earlier version",
        suggestChange = "Suggest a change",
    )

    private val paraglidingEarth = LaunchSiteCredit(
        source = "pge",
        sourceName = "ParaglidingEarth",
        text = "© ParaglidingEarth, CC BY-SA 3.0",
        pages = listOf("https://www.paraglidingearth.com/?site=2761"),
    )
    private val ffvl = LaunchSiteCredit(
        source = "ffvl",
        sourceName = "FFVL",
        text = "© FFVL, 2026-12-28, Licence Ouverte 2.0",
        pages = listOf("https://federation.ffvl.fr/terrain/529"),
    )

    /** A launch joined from two sources, with texts on every topic. */
    val twoSources = ParaglidingLaunchSite(
        id = "pge:2761",
        name = "Superbagneres",
        latitude = 42.7681,
        longitude = 0.579722,
        altitudeMeters = 1767,
        countryCode = "FR",
        members = listOf("pge:2761", "ffvl:529"),
        otherNames = listOf("SUPERBAGNERES - LUCHON"),
        status = LaunchSiteStatus.OPEN,
        wind = LaunchSiteWind(good = listOf("N", "NE", "E", "SE", "S", "SW"), bad = listOf("W", "NW")),
        activities = listOf(
            LaunchSiteActivity.PARAGLIDING,
            LaunchSiteActivity.HANG_GLIDING,
            LaunchSiteActivity.THERMALS,
            LaunchSiteActivity.SOARING,
            LaunchSiteActivity.CROSS_COUNTRY,
        ),
        texts = listOf(
            text(LaunchSiteTopic.WARNINGS, "FFVL", "fr", "Attention aux lignes.\nBrise forte l'après-midi."),
            text(LaunchSiteTopic.DESCRIPTION, "ParaglidingEarth", null, "Wide grass slope beside the top station."),
            text(LaunchSiteTopic.DESCRIPTION, "FFVL", "fr", "Grand décollage en herbe près de la station."),
            text(LaunchSiteTopic.ACCESS, "ParaglidingEarth", null, "By cable car from Luchon, or by road."),
            text(LaunchSiteTopic.RULES, "FFVL", "fr", "Respecter les zones de pâturage."),
            text(LaunchSiteTopic.WEATHER, "ParaglidingEarth", null, "Best from spring to autumn."),
            text(LaunchSiteTopic.COMMENTS, "ParaglidingEarth", null, "Ask the local club about the valley wind."),
        ),
        credits = listOf(paraglidingEarth, ffvl),
    )

    /** A restricted launch of one source, with a long French text. */
    val restricted = ParaglidingLaunchSite(
        id = "ffvl:13293",
        name = "DUNE DU PYLA - CORNICHE",
        latitude = 44.5994,
        longitude = -1.2075,
        altitudeMeters = 60,
        countryCode = "FR",
        members = listOf("ffvl:13293"),
        status = LaunchSiteStatus.RESTRICTED,
        wind = LaunchSiteWind(good = listOf("W"), possible = listOf("SW", "NW"), bad = listOf("E")),
        activities = listOf(LaunchSiteActivity.PARAGLIDING, LaunchSiteActivity.SOARING),
        texts = listOf(
            text(LaunchSiteTopic.WARNINGS, "FFVL", "fr", "Site réglementé : vol interdit de juin à septembre."),
            text(LaunchSiteTopic.DESCRIPTION, "FFVL", "fr", "Soaring au-dessus de la dune.\n".repeat(40)),
        ),
        credits = listOf(ffvl),
    )

    /** A launch of which little more than its place is known. */
    val sparse = ParaglidingLaunchSite(
        id = "pge:22359",
        name = "Natales",
        latitude = -52.0953,
        longitude = -72.3604,
        altitudeMeters = 625,
        countryCode = "CL",
        members = listOf("pge:22359"),
        activities = listOf(LaunchSiteActivity.PARAGLIDING),
        credits = listOf(paraglidingEarth),
    )

    /** [twoSources] with English translations of its French texts but the rules. */
    val translatable = twoSources.copy(
        texts = twoSources.texts.map { text ->
            val translation = TRANSLATIONS[text.text]
            val english = translation?.let { LaunchTextTranslation(it, isMachine = true) }
            text.copy(translation = english)
        },
    )

    val translatedCard = translatable.copy(texts = translatable.texts.map { text ->
        val humanWarning = text.translation?.takeIf { text.topic == LaunchSiteTopic.WARNINGS }
        text.copy(translation = humanWarning?.copy(isMachine = false) ?: text.translation)
    })

    /** A launch with a current translation and two translations of earlier versions. */
    val lenggries = ParaglidingLaunchSite(
        id = "pge:5002",
        name = "Lenggries Sud",
        latitude = 47.68,
        longitude = 11.55,
        altitudeMeters = 1300,
        countryCode = "DE",
        wind = LaunchSiteWind(good = listOf("S")),
        activities = listOf(LaunchSiteActivity.PARAGLIDING),
        texts = listOf(
            text(LaunchSiteTopic.WARNINGS, "ParaglidingEarth", "fr", "Attention aux câbles près de la lisière."),
            text(LaunchSiteTopic.DESCRIPTION, "ParaglidingEarth", "fr", "Pente herbeuse orientée au sud.")
                .copy(translation = LaunchTextTranslation("Grassy slope facing south.", isMachine = false)),
            text(LaunchSiteTopic.ACCESS, "ParaglidingEarth", "fr", "Accès à pied par le sentier balisé.")
                .copy(
                    translation = LaunchTextTranslation(
                        "Walk up from the old car park.", isMachine = false, isOutdated = true,
                    ),
                ),
            text(LaunchSiteTopic.WEATHER, "ParaglidingEarth", "fr", "La brise de vallée se lève vers midi.")
                .copy(
                    translation = LaunchTextTranslation(
                        "The valley breeze picks up in the afternoon.", isMachine = true, isOutdated = true,
                    ),
                ),
        ),
        credits = listOf(paraglidingEarth.copy(pages = emptyList())),
    )

    /** The choice that shows the translations of [translatable]. */
    val frenchToEnglish = setOf(LaunchTextLanguages(original = "fr", translation = "en"))

    val windRoses = listOf(twoSources, restricted).mapNotNull { content(it).rose } +
        WindRose(LaunchSiteWind(bad = listOf("N", "S")), "Wind directions")

    val statusLabels = listOf(
        LaunchSiteStatusLabel("Restricted", isClosed = false),
        LaunchSiteStatusLabel("Closed", isClosed = true),
    )

    /** The card of [site] in English. */
    fun content(
        site: ParaglidingLaunchSite,
        favoriteName: String? = null,
        translated: Set<LaunchTextLanguages> = emptySet(),
    ) = launchSiteCardContent(
        site = site,
        favoriteName = favoriteName,
        altitudeUnit = AltitudeUnit.METERS,
        rowTexts = PlacesSheetPreviewData.rowTexts,
        texts = cardTexts,
        translated = translated,
    )

    private fun text(topic: LaunchSiteTopic, source: String, language: String?, text: String) =
        LaunchSiteText(topic, source, language, text.trim())
}

@Preview
@Composable
private fun LaunchSitePreviewDataPreview() {
    CloudbasePredictorTheme { Text(LaunchSitePreviewData.content(LaunchSitePreviewData.twoSources).facts.first()) }
}
