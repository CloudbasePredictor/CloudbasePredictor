package com.cloudbasepredictor.ui.screens.map

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.model.LaunchSiteTopic
import com.cloudbasepredictor.model.LaunchTextLanguages
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.preview.LaunchSitePreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LaunchSiteOutdatedTranslationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun anEarlierTranslationKeepsTheNewOriginalAndStaysOffTheClosedCard() {
        val site = LaunchSitePreviewData.lenggries
        val access = site.texts.single { it.topic == LaunchSiteTopic.ACCESS }
        composeRule.setContent {
            var translated by remember { mutableStateOf(emptySet<LaunchTextLanguages>()) }
            CloudbasePredictorTheme {
                LaunchSiteCard(
                    launchSite = site.copy(texts = listOf(access.copy(topic = LaunchSiteTopic.DESCRIPTION))),
                    onOpenForecast = {},
                    onDismiss = {},
                    translatedTexts = translated,
                    onTextsTranslated = { pairs, show -> translated = if (show) pairs else emptySet() },
                )
            }
        }

        val button = composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_TRANSLATION_BUTTON)
        val original = composeRule.onNodeWithText(access.text)
        val earlier = composeRule.onNodeWithText("Walk up from the old car park.")
        val label = composeRule.onNodeWithText("Translation of an earlier version")
        val more = composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_MORE_BUTTON)
        original.assertIsDisplayed()
        button.assertDoesNotExist()

        more.performClick()
        button.assertTextEquals("Translation").performClick()
        original.performScrollTo().assertIsDisplayed()
        label.performScrollTo().assertIsDisplayed()
        earlier.performScrollTo().assertIsDisplayed()

        more.performScrollTo().performClick()
        original.assertIsDisplayed()
        earlier.assertDoesNotExist()
        label.assertDoesNotExist()
        more.performClick()

        button.assertTextEquals("Original").performClick()
        original.performScrollTo().assertIsDisplayed()
        earlier.assertDoesNotExist()
        label.assertDoesNotExist()
    }
}
