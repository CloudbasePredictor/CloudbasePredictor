package com.cloudbasepredictor.ui.screens.about

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.R
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AboutScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun aboutScreen_groupsMapProvidersAndEsriSources() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        composeRule.setContent {
            CloudbasePredictorTheme {
                AboutScreen(onBack = {})
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.about_map_services_label))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.about_openfreemap))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.about_opentopomap))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.about_nasa_gibs))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.about_esri_world_imagery))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Powered by Esri", substring = true)
            .performScrollTo()
            .assertIsDisplayed()

        // The licence of the terrain heights asks for these sentences word for word, in every language.
        listOf(
            "produced using Copernicus WorldDEM™-90 © DLR e.V. 2010-2014 and © Airbus Defence and Space GmbH " +
                "2014-2018 provided under COPERNICUS by the European Union and ESA; all rights reserved",
            "The organisations in charge of the Copernicus programme by law or by delegation do not incur any " +
                "liability for any use of the Copernicus WorldDEM™-90",
        ).forEach { sentence ->
            composeRule.onNodeWithText(sentence, substring = true)
                .performScrollTo()
                .assertIsDisplayed()
        }

        composeRule.onAllNodesWithText("Map tiles", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Esri attribution", substring = true).assertCountEquals(0)
    }

    @Test
    fun aboutScreen_linksOpenTheSourceCodeThePrivacyPolicyAndTheChat() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val openedUrls = mutableListOf<String>()
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                openedUrls += uri
            }
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                CloudbasePredictorTheme {
                    AboutScreen(onBack = {})
                }
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.about_feedback_detail))
            .performScrollTo()
            .assertIsDisplayed()
        listOf(
            R.string.about_website,
            R.string.about_source_code,
            R.string.about_privacy_policy,
            R.string.about_feedback,
        ).forEach { link ->
            composeRule.onNodeWithText(context.getString(link))
                .performScrollTo()
                .performClick()
        }

        assertEquals(
            listOf(
                websiteUrlFor(context.resources.configuration.locales[0]),
                "https://github.com/CloudbasePredictor/CloudbasePredictor",
                "https://cloudbasepredictor.github.io/CloudbasePredictor/privacy/",
                feedbackChatUrlFor(context.resources.configuration.locales[0]),
            ),
            openedUrls,
        )
    }

    @Test
    fun aboutScreen_showsTheNoticesOfTheLibraries() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        composeRule.setContent {
            CloudbasePredictorTheme {
                AboutScreen(onBack = {})
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.about_open_source_licenses))
            .performScrollTo()
            .performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodesWithText("Apache License 2.0", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(context.getString(R.string.action_close)).performClick()
        composeRule.onAllNodesWithText("Apache License 2.0", substring = true).assertCountEquals(0)
    }

    @Test
    fun feedbackChatUrl_followsUiLanguage() {
        assertEquals(RUSSIAN_CHAT_URL, feedbackChatUrlFor(Locale.forLanguageTag("ru")))
        assertEquals(ENGLISH_CHAT_URL, feedbackChatUrlFor(Locale.forLanguageTag("en")))
        assertEquals(ENGLISH_CHAT_URL, feedbackChatUrlFor(Locale.forLanguageTag("de")))
        assertEquals(ENGLISH_CHAT_URL, feedbackChatUrlFor(Locale.forLanguageTag("zh-CN")))
    }

    @Test
    fun websiteUrl_followsUiLanguageWhereTheLandingHasIt() {
        assertEquals(LANDING_URL + "?lang=ru", websiteUrlFor(Locale.forLanguageTag("ru")))
        assertEquals(LANDING_URL + "?lang=de", websiteUrlFor(Locale.forLanguageTag("de")))
        assertEquals(LANDING_URL + "?lang=en", websiteUrlFor(Locale.forLanguageTag("en")))
        assertEquals(LANDING_URL + "?lang=en", websiteUrlFor(Locale.forLanguageTag("fr")))
    }

    private fun websiteUrlFor(locale: Locale): String {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val configuration = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return context.createConfigurationContext(configuration).getString(R.string.about_website_url)
    }

    private fun feedbackChatUrlFor(locale: Locale): String {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val configuration = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return context.createConfigurationContext(configuration).getString(R.string.about_feedback_chat_url)
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
        const val ENGLISH_CHAT_URL = "https://t.me/cloudbasepredictor_en"
        const val RUSSIAN_CHAT_URL = "https://t.me/cloudbasepredictor_ru"
        const val LANDING_URL = "https://cloudbasepredictor.github.io/landing/"
    }
}
