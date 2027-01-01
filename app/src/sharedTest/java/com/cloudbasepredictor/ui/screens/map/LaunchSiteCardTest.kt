package com.cloudbasepredictor.ui.screens.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.launch.LaunchTextTranslationStore
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.LaunchSiteStatus
import com.cloudbasepredictor.model.LaunchSiteText
import com.cloudbasepredictor.model.LaunchSiteTopic
import com.cloudbasepredictor.model.LaunchTextLanguages
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.places.LAUNCH_SITE_STATUS_TAG
import com.cloudbasepredictor.ui.preview.LaunchSitePreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LaunchSiteCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val opened = mutableListOf<String>()

    private val translations = LaunchTextTranslationStore(InMemoryKeyValueStorage())

    private fun show(
        site: ParaglidingLaunchSite,
        maxHeight: Int = 560,
        fontScale: Float = 1f,
        startsOpen: Boolean = false,
    ): MutableState<ParaglidingLaunchSite> {
        val selected = mutableStateOf(site)
        composeRule.setContent {
            val translated by translations.translated.collectAsState()
            CloudbasePredictorTheme {
                val density = Density(LocalDensity.current.density, fontScale)
                val links = object : UriHandler {
                    override fun openUri(uri: String) {
                        opened += uri
                    }
                }
                CompositionLocalProvider(LocalDensity provides density, LocalUriHandler provides links) {
                    Box(Modifier.width(340.dp).heightIn(max = maxHeight.dp)) {
                        LaunchSiteCard(
                            launchSite = selected.value,
                            startsOpen = startsOpen,
                            onOpenForecast = {},
                            onDismiss = {},
                            translatedTexts = translated,
                            onTextsTranslated = translations::choose,
                        )
                    }
                }
            }
        }
        return selected
    }

    private fun assertButtonsShow() {
        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_CLOSE_BUTTON).assertIsDisplayed()
        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_OPEN_BUTTON).assertIsDisplayed()
    }

    @Test
    fun moreShowsAllTextsByTopic_withTheirSourceAndLanguage() {
        show(LaunchSitePreviewData.twoSources)

        composeRule.onNodeWithText("How to get there").assertDoesNotExist()
        composeRule.onNodeWithText("SUPERBAGNERES - LUCHON").assertDoesNotExist()
        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_MORE_BUTTON).performClick()

        composeRule.onNodeWithText("SUPERBAGNERES - LUCHON").assertExists()
        composeRule.onNodeWithText("By cable car from Luchon, or by road.").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Ask the local club about the valley wind.").performScrollTo().assertIsDisplayed()
        assertButtonsShow()

        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_MORE_BUTTON).performScrollTo().performClick()
        composeRule.onNodeWithText("How to get there").assertDoesNotExist()
    }

    @Test
    fun theTranslationButton_switchesTheClosedAndTheOpenCard() {
        show(LaunchSitePreviewData.translatable)
        val button = composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_TRANSLATION_BUTTON)

        composeRule.onNodeWithText("Attention aux lignes.", substring = true).assertIsDisplayed()
        button.assertIsDisplayed().assertTextEquals("Translation").performClick()

        composeRule.onNodeWithText("Watch out for the power lines.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("French · machine translation").assertIsDisplayed()
        composeRule.onNodeWithText("Attention aux lignes.", substring = true).assertDoesNotExist()
        assertEquals(LaunchSitePreviewData.frenchToEnglish, translations.translated.value)

        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_MORE_BUTTON).performClick()
        composeRule.onNodeWithText("Large grassy launch near the station.").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("FFVL · French · machine translation").assertCountEquals(2)

        button.performScrollTo().assertTextEquals("Original").performClick()
        composeRule.onNodeWithText("Grand décollage en herbe près de la station.").assertExists()
        assertEquals(emptySet<LaunchTextLanguages>(), translations.translated.value)
    }

    @Test
    fun theClosedCard_showsATranslatedDescriptionWithItsMark() {
        translations.choose(LaunchSitePreviewData.frenchToEnglish, isTranslated = true)
        val description = LaunchSitePreviewData.translatable.texts.last { it.topic == LaunchSiteTopic.DESCRIPTION }
        show(LaunchSitePreviewData.translatable.copy(texts = listOf(description)))

        composeRule.onNodeWithText("Large grassy launch near the station.").assertIsDisplayed()
        composeRule.onNodeWithText("French · machine translation").assertIsDisplayed()
    }

    @Test
    fun aStoredChoice_opensTheCardTranslated() {
        translations.choose(LaunchSitePreviewData.frenchToEnglish, isTranslated = true)
        show(LaunchSitePreviewData.translatable)

        composeRule.onNodeWithText("Watch out for the power lines.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_TRANSLATION_BUTTON).assertTextEquals("Original")
    }

    @Test
    fun withoutATranslation_thereIsNoButtonForOne() {
        show(LaunchSitePreviewData.twoSources)

        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_MORE_BUTTON).assertIsDisplayed()
        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_TRANSLATION_BUTTON).assertDoesNotExist()
    }

    @Test
    fun theRoseIsReadOut() {
        show(LaunchSitePreviewData.twoSources)

        composeRule
            .onNodeWithContentDescription("Wind directions. Good: N, NE, E, SE, S, SW. Unsuitable: W, NW")
            .assertIsDisplayed()
    }

    @Test
    fun theCreditLeadsToThePageOfTheLaunch_andToItsCorrection() {
        show(LaunchSitePreviewData.twoSources)

        val credit = composeRule.onNodeWithText("© FFVL, 2026-12-28, Licence Ouverte 2.0", substring = true)
        credit.assertIsDisplayed().performFirstLinkClick()
        credit.performFirstLinkClick { (it.item as LinkAnnotation.Url).url.startsWith("https://openlaunches.org/") }

        assertEquals(
            listOf(
                "https://federation.ffvl.fr/terrain/529",
                "https://openlaunches.org/contribute/#map=14/42.7681/0.5797&place=pge:2761",
            ),
            opened,
        )
    }

    @Test
    fun aSparseLaunchHasNothingToOpen_andNoStatus() {
        show(LaunchSitePreviewData.sparse)

        composeRule.onNodeWithText("625 m · paragliding").assertIsDisplayed()
        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_MORE_BUTTON).assertDoesNotExist()
        composeRule.onNodeWithTag(LAUNCH_SITE_STATUS_TAG).assertDoesNotExist()
    }

    @Test
    fun aClosedLaunchSaysSo() {
        show(LaunchSitePreviewData.sparse.copy(status = LaunchSiteStatus.CLOSED))

        composeRule.onNode(hasText("Closed")).assertIsDisplayed()
    }

    @Test
    fun aVeryLongText_leavesTheButtonsAndTheCreditsInView() {
        show(longText())
        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_MORE_BUTTON).performClick()

        assertButtonsShow()
        composeRule.onNodeWithText("© ParaglidingEarth, CC BY-SA 3.0", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Last words.").performScrollTo().assertIsDisplayed()
        assertButtonsShow()
    }

    @Test
    fun aLowCardAtALargeFont_scrollsToTheCredits() {
        show(longText(), maxHeight = 260, fontScale = 2f)
        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_MORE_BUTTON).performScrollTo().performClick()

        assertButtonsShow()
        composeRule.onNodeWithText("© FFVL, 2026-12-28, Licence Ouverte 2.0", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Superbagneres").performScrollTo().assertIsDisplayed()
        assertButtonsShow()
    }

    @Test
    fun anotherLaunchOpensAtTheTopOfItsCard() {
        val site = longText()
        val selected = show(site, maxHeight = 260, fontScale = 2f, startsOpen = true)
        composeRule.onNodeWithText("Last words.").performScrollTo().assertIsDisplayed()

        composeRule.runOnIdle { selected.value = site.copy(id = "another", name = "Another launch") }

        composeRule.onNodeWithText("Another launch").assertIsDisplayed()
    }

    @Test
    fun aVeryLongName_leavesTheTextsAndTheButtonsInView_andIsReadOutInFull() {
        val name = "Startplatz ".repeat(28).take(300)
        show(longText().copy(name = name), maxHeight = 660, fontScale = 2f)

        composeRule.onNodeWithText(name).assertIsDisplayed()
        assertButtonsShow()
        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_MORE_BUTTON).performScrollTo().performClick()
        composeRule.onNodeWithText("Last words.").performScrollTo().assertIsDisplayed()
        assertButtonsShow()
    }

    @Test
    fun markupInATextStaysText() {
        val text = LaunchSiteText(LaunchSiteTopic.DESCRIPTION, "FFVL", null, "<b>Bold</b> &amp; [link](https://example.org)")
        show(LaunchSitePreviewData.twoSources.copy(texts = listOf(text)))

        composeRule.onNodeWithText("<b>Bold</b>", substring = true)
            .assertTextContains("<b>Bold</b> &amp; [link](https://example.org)")
    }

    private fun longText() = LaunchSitePreviewData.twoSources.let { site ->
        val long = LaunchSiteText(LaunchSiteTopic.DESCRIPTION, "FFVL", "fr", "Une longue description. ".repeat(420))
        val last = LaunchSiteText(LaunchSiteTopic.COMMENTS, "FFVL", "fr", "Last words.")
        site.copy(texts = listOf(long, last))
    }
}
