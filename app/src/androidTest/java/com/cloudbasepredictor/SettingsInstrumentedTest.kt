package com.cloudbasepredictor

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.data.language.apply
import com.cloudbasepredictor.data.language.current
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What a choice in Settings changes in the real app, with the bundled simulated forecast. */
@RunWith(AndroidJUnit4::class)
class SettingsInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val graph get() = (composeRule.activity.application as CloudbasePredictorApplication).appGraph
    private lateinit var previousUnits: UnitPreset
    private lateinit var previousLanguage: AppLanguage

    @Before
    fun setUp() {
        composeRule.runOnUiThread {
            previousUnits = graph.unitSettingsRepository.unitPreset.value
            previousLanguage = AppLanguage.current()
            graph.unitSettingsRepository.setUnitPreset(UnitPreset.METRIC_KMH)
            graph.dataSourceRepository.setPreference(DataSourcePreference.SIMULATED)
        }
        runBlocking { check(graph.placeRepository.saveFavoritePlace(PLACE)) }
    }

    @After
    fun tearDown() {
        runBlocking { graph.placeRepository.deleteFavorite(PLACE.id) }
        composeRule.runOnUiThread {
            graph.unitSettingsRepository.setUnitPreset(previousUnits)
            graph.dataSourceRepository.setPreference(DataSourcePreference.REAL)
        }
        if (AppLanguage.current() != previousLanguage) {
            val activity = composeRule.activity
            composeRule.runOnUiThread { AppLanguage.apply(previousLanguage) }
            // The next test must not start while this activity is being created again.
            composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.activity !== activity }
        }
    }

    @Test
    fun chosenUnits_areShownOnTheForecast() {
        openSettings()
        choose("Imperial (mph, ft)", insteadOf = "Metric (km/h)")
        composeRule.onNodeWithContentDescription(string(R.string.cd_back)).performClick()
        waitFor(MapTestTags.FAVORITES_BUTTON)

        composeRule.onNodeWithTag(MapTestTags.FAVORITES_BUTTON).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) { isShown(PLACE.name) }
        composeRule.onNodeWithText(PLACE.name).performClick()
        waitFor(ForecastTestTags.THERMIC_VIEW)
        composeRule.onNodeWithTag(ForecastTestTags.THERMIC_VIEW).performTouchInput { click(center) }

        val panel = composeRule.onNodeWithTag(ForecastTestTags.THERMIC_CURSOR_PANEL).fetchSemanticsNode()
            .config[SemanticsProperties.Text].joinToString("\n") { it.text }
        assertTrue(panel, Regex("Alt [0-9.]+ k?ft").containsMatchIn(panel))
    }

    @Test
    fun chosenLanguage_translatesTheApp() {
        val german = composeRule.activity.inLanguage(checkNotNull(AppLanguage.GERMAN.languageTag))
        openSettings()
        choose(
            checkNotNull(AppLanguage.GERMAN.endonym),
            insteadOf = previousLanguage.endonym ?: string(R.string.settings_language_system),
        )

        composeRule.waitUntil(TIMEOUT_MILLIS) { isShown(german.getString(R.string.title_settings)) }
        composeRule.onNodeWithContentDescription(german.getString(R.string.cd_back)).performClick()
        waitFor(MapTestTags.FAVORITES_BUTTON)
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_BUTTON).performClick()
        composeRule.onNodeWithText(german.getString(R.string.action_add_manually)).assertIsDisplayed()
    }

    private fun openSettings() {
        composeRule.onNodeWithTag(MapTestTags.SETTINGS_BUTTON).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) { isShown(string(R.string.title_settings)) }
    }

    /** Opens the menu that shows [insteadOf] and picks [option]. */
    private fun choose(option: String, insteadOf: String) {
        composeRule.onNodeWithText(insteadOf).performScrollTo().performClick()
        composeRule.onAllNodes(hasText(option)).onLast().performScrollTo().performClick()
    }

    private fun waitFor(tag: String) {
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    /** False also while the activity is created again and there is no screen at all. */
    private fun isShown(text: String): Boolean =
        composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()

    private fun string(@StringRes id: Int): String = composeRule.activity.getString(id)

    private fun Context.inLanguage(tag: String): Context {
        val configuration = Configuration(resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        return createConfigurationContext(configuration)
    }

    private companion object {
        // Open Atlantic: no launch site nearby that could be merged with the favorite.
        val PLACE = SavedPlace.fromCoordinates(latitude = 45.0, longitude = -30.0)
            .copy(name = "Settings Test Site", isFavorite = true)
        const val TIMEOUT_MILLIS = 20_000L
    }
}
