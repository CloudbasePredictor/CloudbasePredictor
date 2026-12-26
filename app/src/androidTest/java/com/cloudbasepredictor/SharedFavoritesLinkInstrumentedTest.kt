package com.cloudbasepredictor

import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.model.FavoritesShareLink
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A link of shared favorites from the system, as a messenger or the camera hands it over: the VIEW
 * intent opens the app on the question which places to add. The forecast comes from the bundled
 * simulated data source.
 */
@RunWith(AndroidJUnit4::class)
class SharedFavoritesLinkInstrumentedTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val application = ApplicationProvider.getApplicationContext<CloudbasePredictorApplication>()
    private val graph get() = application.appGraph

    @Before
    fun useSimulatedForecasts() {
        removePlaces()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            graph.dataSourceRepository.setPreference(DataSourcePreference.SIMULATED)
        }
    }

    @After
    fun restore() {
        removePlaces()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            graph.sharedFavoritesInbox.clear()
            graph.dataSourceRepository.setPreference(DataSourcePreference.REAL)
        }
    }

    @Test
    fun addSelected_savesOnlyTheTickedPlaces() {
        launchWithLink().use {
            waitForText(addSelected(PLACES.size))
            composeRule.onNodeWithContentDescription(addPlace(SECOND)).assertIsOn().performClick()
            composeRule.onNodeWithContentDescription(addPlace(SECOND)).assertIsOff()
            composeRule.onNodeWithText(addSelected(PLACES.size - 1)).performClick()

            composeRule.waitUntil(TIMEOUT_MILLIS) { favoriteNames() == setOf(FIRST.name, THIRD.name) }
            composeRule.waitUntil(TIMEOUT_MILLIS) { !hasText(addSelected(PLACES.size - 1)).isShown() }
        }
    }

    @Test
    fun aPlaceOpensOnceWithoutBeingSaved_andBackBringsTheListWithItsTicks() {
        launchWithLink().use { scenario ->
            waitForText(addSelected(PLACES.size))
            composeRule.onNodeWithContentDescription(addPlace(SECOND)).performClick()

            composeRule.onNodeWithText(THIRD.name).performClick()
            waitForForecastOf(THIRD.name)
            composeRule.onAllNodesWithText(THIRD.name).onFirst().assertIsDisplayed()
            check(!hasText(addSelected(PLACES.size - 1)).isShown()) { "The list stays over the forecast" }
            check(favoriteNames().isEmpty()) { "Opening a place saved it: ${favoriteNames()}" }

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

            waitForText(addSelected(PLACES.size - 1))
            composeRule.onNodeWithContentDescription(addPlace(SECOND)).assertIsOff()
            composeRule.onNodeWithContentDescription(addPlace(THIRD)).assertIsOn()
            composeRule.onNodeWithText(string(R.string.action_cancel)).performClick()
            composeRule.waitUntil(TIMEOUT_MILLIS) { !hasText(addSelected(PLACES.size - 1)).isShown() }
            check(favoriteNames().isEmpty()) { "Cancel saved places: ${favoriteNames()}" }
        }
    }

    @Test
    fun aLinkOverAForecast_opensAPlaceOverIt_andBackAndCancelReturnToThatForecast() {
        runBlocking { check(graph.placeRepository.saveFavoritePlace(OWN)) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.onNodeWithTag(MapTestTags.FAVORITES_BUTTON).performClick()
            val own = hasText(OWN.name) and hasAnyAncestor(hasTestTag(MapTestTags.FAVORITES_DIALOG))
            composeRule.waitUntil(TIMEOUT_MILLIS) { own.isShown() }
            composeRule.onNode(own).performClick()
            waitForForecastOf(OWN.name)

            // The messenger hands the link to the app that is open.
            scenario.onActivity { it.startActivity(linkIntent(PLACES)) }
            waitForText(addSelected(PLACES.size))
            composeRule.onNodeWithText(THIRD.name).performClick()
            waitForForecastOf(THIRD.name)
            check(!hasText(addSelected(PLACES.size)).isShown()) { "The list stays over the forecast" }

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForText(addSelected(PLACES.size))
            check(hasText(OWN.name).isShown()) { "Back did not return to the forecast of ${OWN.name}" }

            composeRule.onNodeWithText(string(R.string.action_cancel)).performClick()
            composeRule.waitUntil(TIMEOUT_MILLIS) { !hasText(addSelected(PLACES.size)).isShown() }
            waitForForecastOf(OWN.name)
            check(favoriteNames().isEmpty()) { "Cancel saved places: ${favoriteNames()}" }
        }
    }

    @Test
    fun aSecondLinkWhileAPlaceIsOpen_isAskedAtOnce() {
        launchWithLink().use { scenario ->
            waitForText(addSelected(PLACES.size))
            composeRule.onNodeWithText(THIRD.name).performClick()
            waitForForecastOf(THIRD.name)

            scenario.onActivity { it.startActivity(linkIntent(listOf(FIRST))) }

            waitForText(addSelected(1))
            check(!hasText(addSelected(PLACES.size)).isShown()) { "The first link is still asked" }
        }
    }

    /** The forecast of [name], with no list of a link over it, which would name the place too. */
    private fun waitForForecastOf(name: String) {
        val list = hasText(string(R.string.action_add_shared_favorites).substringBefore("%s"), substring = true)
        val favorites = hasTestTag(MapTestTags.FAVORITES_DIALOG)
        composeRule.waitUntil(FORECAST_TIMEOUT_MILLIS) {
            hasTestTag(ForecastTestTags.THERMIC_VIEW).isShown() && hasText(name).isShown() &&
                !list.isShown() && !favorites.isShown()
        }
    }

    private fun launchWithLink(): ActivityScenario<MainActivity> = ActivityScenario.launch(linkIntent(PLACES))

    private fun linkIntent(places: List<SharedFavorite>): Intent {
        val link = FavoritesShareLink.toUrl(places.map(SharedFavorite::toSavedPlace))
        return Intent(Intent.ACTION_VIEW, Uri.parse(link), application, MainActivity::class.java)
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(TIMEOUT_MILLIS) { hasText(text).isShown() }
        composeRule.onNodeWithText(text).assertIsDisplayed()
    }

    private fun SemanticsMatcher.isShown(): Boolean =
        composeRule.onAllNodes(this).fetchSemanticsNodes().isNotEmpty()

    private fun favoriteNames(): Set<String> = runBlocking {
        graph.placeRepository.observeFavoritePlaces().first()
            .filter { place -> PLACES.any { it.toSavedPlace().id == place.id } }
            .mapTo(HashSet(), SavedPlace::name)
    }

    private fun removePlaces() = runBlocking {
        PLACES.forEach { graph.placeRepository.deleteFavorite(it.toSavedPlace().id) }
        graph.placeRepository.deleteFavorite(OWN.id)
    }

    private fun addSelected(count: Int): String = string(R.string.action_add_shared_favorites).replace("%s", "$count")

    private fun addPlace(place: SharedFavorite): String =
        string(R.string.cd_add_shared_favorite).replace("%s", place.name)

    private fun string(@StringRes id: Int): String = application.getString(id)

    private companion object {
        // Open Atlantic: no launch site or saved favorite nearby.
        val FIRST = SharedFavorite("Link Test North", 45.2, -31.0)
        val SECOND = SharedFavorite("Link Test Middle", 45.1, -31.0)
        val THIRD = SharedFavorite("Link Test South", 45.0, -31.0)
        val PLACES = listOf(FIRST, SECOND, THIRD)

        /** A favorite of the user's own, far from the places of the link. */
        val OWN = SavedPlace.fromCoordinates(latitude = 44.5, longitude = -31.0)
            .copy(name = "Link Test Own", isFavorite = true)
        const val TIMEOUT_MILLIS = 20_000L
        const val FORECAST_TIMEOUT_MILLIS = 30_000L
    }
}
