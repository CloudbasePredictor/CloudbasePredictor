package com.cloudbasepredictor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The main user journey through the real app: production navigation, view models and storage,
 * with the forecast served by the bundled simulated data source instead of the network.
 *
 * Settings -> data source; map -> add a favorite by coordinates -> pick it in Favorites -> open
 * its forecast -> every forecast view -> remove the favorite from the forecast screen -> it is gone from Favorites.
 */
@RunWith(AndroidJUnit4::class)
class MainUserJourneyInstrumentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun addFavoriteByCoordinates_opensItsForecast_andRemovesIt() {
        selectDataSource(from = "Real", to = "Simulated")

        composeRule.onNodeWithTag(MapTestTags.FAVORITES_BUTTON).performClick()
        composeRule.onNodeWithTag(MapTestTags.ADD_MANUAL_FAVORITE_BUTTON).performClick()
        composeRule.onNodeWithTag(MapTestTags.MANUAL_FAVORITE_DIALOG).assertIsDisplayed()
        composeRule.onNodeWithText("Name").performTextInput(PLACE_NAME)
        composeRule.onNodeWithText("Coordinates").performTextInput(PLACE_COORDINATES)
        composeRule.onNodeWithText("Save").performClick()

        composeRule.onNodeWithText(PLACE_NAME).assertIsDisplayed()

        // The saved place is listed in Favorites, and picking it there selects it on the map.
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_BUTTON).performClick()
        composeRule.waitUntil(INTERACTION_TIMEOUT_MILLIS) { favoriteListed() }
        composeRule.onNode(favoriteInDialog).performClick()
        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_OPEN_BUTTON).performClick()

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

        // The place was saved as a favorite, so the star opens the edit dialog with Delete.
        composeRule.onNodeWithContentDescription("Favorites").performClick()
        composeRule.onNodeWithText("Edit Favorite").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").performClick()

        composeRule.onNodeWithContentDescription("Open map").performClick()
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_BUTTON).performClick()
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_DIALOG).assertIsDisplayed()
        composeRule.waitUntil(INTERACTION_TIMEOUT_MILLIS) { !favoriteListed() }
        composeRule.onNodeWithText("Cancel").performClick()

        selectDataSource(from = "Simulated", to = "Real")
    }

    private val favoriteInDialog =
        hasText(PLACE_NAME) and hasAnyAncestor(hasTestTag(MapTestTags.FAVORITES_DIALOG))

    private fun favoriteListed(): Boolean =
        composeRule.onAllNodes(favoriteInDialog).fetchSemanticsNodes().isNotEmpty()

    private fun selectDataSource(from: String, to: String) {
        composeRule.onNodeWithTag(MapTestTags.SETTINGS_BUTTON).performClick()
        composeRule.onNodeWithText(from).performClick()
        composeRule.onNodeWithText(to).performClick()
        composeRule.onNodeWithText(to).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForTag(MapTestTags.FAVORITES_BUTTON)
    }

    private fun waitForTag(tag: String, timeoutMillis: Long = INTERACTION_TIMEOUT_MILLIS) {
        composeRule.waitUntil(timeoutMillis) {
            composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(tag).assertIsDisplayed()
    }

    private companion object {
        const val PLACE_NAME = "Journey Test Site"

        // Open Atlantic: no launch site nearby that could be merged with the favorite.
        const val PLACE_COORDINATES = "45.0, -30.0"
        const val FORECAST_TIMEOUT_MILLIS = 20_000L
        const val INTERACTION_TIMEOUT_MILLIS = 5_000L
    }
}
