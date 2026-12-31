package com.cloudbasepredictor.ui.screens.map

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.model.LaunchSiteText
import com.cloudbasepredictor.model.LaunchSiteTopic
import com.cloudbasepredictor.model.LaunchTextTranslation
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.preview.LaunchSitePreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(AndroidJUnit4::class)
class LaunchSiteCardTranslationsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theSecondCardKeepsItsOwnTranslationWhenTheFirstFinishesLate() {
        val first = LaunchSitePreviewData.sparse.copy(
            id = "first",
            texts = listOf(LaunchSiteText(LaunchSiteTopic.DESCRIPTION, "FFVL", "fr", "First original")),
        )
        val second = first.copy(id = "second", texts = listOf(first.texts.single().copy(text = "Second original")))
        var selected by mutableStateOf(first)
        val firstResult = CompletableDeferred<Unit>()
        val secondResult = CompletableDeferred<Unit>()
        val firstStarted = AtomicBoolean()
        val firstFinished = AtomicBoolean()
        var translated by mutableStateOf(LaunchSitePreviewData.frenchToEnglish)
        compose.setContent {
            val site = selected
            CloudbasePredictorTheme {
                LaunchSiteCard(
                    launchSite = site,
                    onOpenForecast = {},
                    onDismiss = {},
                    translatedTexts = translated,
                    onTextsTranslated = { pairs, show -> translated = if (show) pairs else emptySet() },
                    loadTranslations = { requested, _ ->
                        withContext(NonCancellable) {
                            if (requested.id == first.id) {
                                firstStarted.set(true)
                                firstResult.await()
                                firstFinished.set(true)
                            } else {
                                secondResult.await()
                            }
                            val translation = LaunchTextTranslation("${requested.id} in English", isMachine = false)
                            val text = requested.texts.single().copy(englishTranslation = translation)
                            requested.copy(texts = listOf(text))
                        }
                    },
                )
            }
        }
        val button = compose.onNodeWithTag(MapTestTags.SELECTION_CARD_TRANSLATION_BUTTON)

        try {
            compose.waitUntil { firstStarted.get() }
            compose.onNodeWithText("First original").assertExists()
            button.assertDoesNotExist()
            compose.runOnIdle { selected = second }
            compose.onNodeWithText("Second original").assertExists()
            button.assertDoesNotExist()

            secondResult.complete(Unit)
            compose.onNodeWithText("second in English").assertExists()
            firstResult.complete(Unit)
            compose.waitUntil { firstFinished.get() }
            compose.onNodeWithText("first in English").assertDoesNotExist()
            compose.onNodeWithText("second in English").assertExists()
            compose.onNodeWithText("French · Translation").assertExists()
            button.performClick()
            compose.onNodeWithText("Second original").assertExists()
        } finally {
            firstResult.complete(Unit)
            secondResult.complete(Unit)
        }
    }
}
