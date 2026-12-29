package com.cloudbasepredictor

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The main user journey through the real app: production navigation, view models and storage,
 * with the forecast served by the bundled simulated data source instead of the network.
 *
 * Settings -> data source; map -> add a favorite by coordinates -> pick it in Favorites, which
 * opens its forecast -> every forecast view -> remove the favorite from the forecast screen -> it
 * is gone from Favorites.
 */
@RunWith(AndroidJUnit4::class)
class MainUserJourneyInstrumentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val favoriteInDialog =
        hasText(PLACE_NAME) and hasAnyAncestor(hasTestTag(MapTestTags.FAVORITES_DIALOG))

    /** Here and not in the journey, so that a failed one leaves nothing to the next test either. */
    @After
    fun restoreDataSourceAndFavorites() {
        val graph = (composeRule.activity.application as CloudbasePredictorApplication).appGraph
        runBlocking { graph.placeRepository.deleteFavorite(PLACE.id) }
        composeRule.runOnUiThread { graph.dataSourceRepository.setPreference(DataSourcePreference.REAL) }
    }

    @Test
    fun addFavoriteByCoordinates_opensItsForecast_andRemovesIt() {
        selectDataSource(SIMULATED)

        composeRule.onNodeWithTag(MapTestTags.FAVORITES_CHIP).performClick()
        composeRule.onNodeWithTag(MapTestTags.ADD_MANUAL_FAVORITE_BUTTON).performClick()
        composeRule.onNodeWithTag(MapTestTags.MANUAL_FAVORITE_DIALOG).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.label_name)).performTextInput(PLACE_NAME)
        composeRule.onNodeWithText(string(R.string.label_coordinates)).performTextInput(PLACE_COORDINATES)
        composeRule.onNodeWithText(string(R.string.action_save)).performClick()

        // Saving selects the new place on the map; on a slow device the dialog and the keyboard go a moment later.
        composeRule.waitUntil(INTERACTION_TIMEOUT_MILLIS) { composeRule.onNodeWithText(PLACE_NAME).isDisplayed() }

        // The saved place is listed in Favorites; picking it there opens its forecast.
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_CHIP).performClick()
        composeRule.waitUntil(INTERACTION_TIMEOUT_MILLIS) { favoriteListed() }
        composeRule.onNode(favoriteInDialog).performClick()

        waitForTag(ForecastTestTags.THERMIC_VIEW, FORECAST_TIMEOUT_MILLIS)
        composeRule.onNodeWithText(PLACE_NAME).assertIsDisplayed()
        composeRule.onNodeWithTag(ForecastTestTags.STUVE_MODE_TAB).performClick()
        waitForTag(ForecastTestTags.STUVE_VIEW)
        composeRule.onNodeWithTag(ForecastTestTags.WIND_MODE_TAB).performClick()
        waitForTag(ForecastTestTags.WIND_VIEW)
        composeRule.onNodeWithTag(ForecastTestTags.CLOUD_MODE_TAB).performClick()
        waitForTag(ForecastTestTags.CLOUD_VIEW)
        composeRule.onNodeWithTag(ForecastTestTags.THERMIC_MODE_TAB).performClick()
        waitForTag(ForecastTestTags.THERMIC_VIEW)

        // The place is a favorite, so the star opens the edit dialog with Delete.
        composeRule.onNodeWithContentDescription(string(R.string.cd_favorites)).performClick()
        composeRule.onNodeWithText(string(R.string.dialog_title_edit_favorite)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        val question = composeRule.activity.getString(R.string.dialog_delete_favorite_question, PLACE_NAME)
        composeRule.onNodeWithText(question).assertIsDisplayed()
        composeRule.onAllNodesWithText(string(R.string.action_delete)).onLast().performClick()

        composeRule.onNodeWithContentDescription(string(R.string.cd_open_map)).performClick()
        waitForTag(MapTestTags.FAVORITES_CHIP)
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_CHIP).performClick()
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_DIALOG).assertIsDisplayed()
        composeRule.waitUntil(INTERACTION_TIMEOUT_MILLIS) { !favoriteListed() }
    }

    private fun favoriteListed(): Boolean =
        composeRule.onAllNodes(favoriteInDialog).fetchSemanticsNodes().isNotEmpty()

    /** Opens the data-source menu from whatever value it shows, so any start state works. */
    private fun selectDataSource(target: String) {
        composeRule.onNodeWithTag(MapTestTags.SETTINGS_BUTTON).performClick()
        composeRule.onNode(DATA_SOURCES.map { hasText(it) }.reduce { a, b -> a or b }).performClick()
        composeRule.onAllNodes(hasText(target)).onLast().performClick()
        composeRule.waitUntil(INTERACTION_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasText(target)).fetchSemanticsNodes().size == 1
        }
        composeRule.onNodeWithContentDescription(string(R.string.cd_back)).performClick()
        waitForTag(MapTestTags.FAVORITES_CHIP)
    }

    private fun waitForTag(tag: String, timeoutMillis: Long = INTERACTION_TIMEOUT_MILLIS) {
        composeRule.waitUntil(timeoutMillis) {
            composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(tag).assertIsDisplayed()
    }

    private fun string(@StringRes id: Int): String = composeRule.activity.getString(id)

    private companion object {
        const val PLACE_NAME = "Journey Test Site"

        // Open Atlantic: no launch site nearby that could be merged with the favorite.
        const val PLACE_COORDINATES = "45.0, -30.0"
        val PLACE = SavedPlace.fromCoordinates(latitude = 45.0, longitude = -30.0)

        // Data-source labels are not translated (SettingsScreen).
        const val REAL = "Real"
        const val SIMULATED = "Simulated"
        val DATA_SOURCES = listOf(REAL, SIMULATED, "Fake")

        const val FORECAST_TIMEOUT_MILLIS = 20_000L
        const val INTERACTION_TIMEOUT_MILLIS = 5_000L
    }
}
