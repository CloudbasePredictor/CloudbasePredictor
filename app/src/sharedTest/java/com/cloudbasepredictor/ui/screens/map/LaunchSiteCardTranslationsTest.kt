package com.cloudbasepredictor.ui.screens.map

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.model.LaunchSiteText
import com.cloudbasepredictor.model.LaunchSiteTopic
import com.cloudbasepredictor.model.LaunchTextCatalog
import com.cloudbasepredictor.model.LaunchTextTranslation
import com.cloudbasepredictor.model.LaunchTextLanguages
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.preview.LaunchSitePreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LaunchSiteCardTranslationsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun anOpenCardOffersTheTranslationWhenItArrives() {
        val text = LaunchSiteText(LaunchSiteTopic.DESCRIPTION, "FFVL", "fr", "Original", id = "text")
        val site = LaunchSitePreviewData.sparse.copy(texts = listOf(text))
        val catalog = mutableStateOf(LaunchTextCatalog())
        val translated = mutableStateOf(emptySet<LaunchTextLanguages>())
        compose.setContent {
            CloudbasePredictorTheme {
                LaunchSiteCard(
                    launchSite = site,
                    onOpenForecast = {},
                    onDismiss = {},
                    translatedTexts = translated.value,
                    onTextsTranslated = { pairs, show -> translated.value = if (show) pairs else emptySet() },
                    translationCatalog = catalog.value,
                )
            }
        }
        val button = compose.onNodeWithTag(MapTestTags.SELECTION_CARD_TRANSLATION_BUTTON)
        compose.onNodeWithText("Original").assertExists()
        button.assertDoesNotExist()
        compose.runOnIdle {
            val english = mapOf("text" to LaunchTextTranslation("English", false))
            catalog.value = LaunchTextCatalog("en", mapOf("en" to english))
        }
        button.performClick()
        compose.onNodeWithText("English").assertExists()
        compose.onNodeWithText("French · Translation").assertExists()
    }
}
