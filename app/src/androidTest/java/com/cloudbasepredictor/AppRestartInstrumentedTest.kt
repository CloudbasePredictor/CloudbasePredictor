package com.cloudbasepredictor

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.place.FavoritePlacesBackupContract
import com.cloudbasepredictor.di.AppGraph
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
import dev.zacsweers.metro.createGraphFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The app started a second time on what the first start stored. A test cannot end its own process, so
 * a restart is a new activity on a new application graph, which has nothing of the first one in memory.
 */
@RunWith(AndroidJUnit4::class)
class AppRestartInstrumentedTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val application = ApplicationProvider.getApplicationContext<CloudbasePredictorApplication>()
    private val firstGraph = application.appGraph

    @After
    fun tearDown() {
        runBlocking { application.appGraph.placeRepository.deleteFavorite(PLACE.id) }
        application.appGraph = firstGraph
    }

    @Test
    fun favorite_isStillListedAfterARestart() {
        ActivityScenario.launch(MainActivity::class.java).use {
            runBlocking { check(firstGraph.placeRepository.saveFavoritePlace(PLACE)) }
            assertFavoriteIsListed()
        }

        // The app also restores favorites from a copy in the preferences: without it only the database is left.
        application.getSharedPreferences(FavoritePlacesBackupContract.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        application.appGraph = createGraphFactory<AppGraph.Factory>().create(application)

        ActivityScenario.launch(MainActivity::class.java).use { assertFavoriteIsListed() }
    }

    private fun assertFavoriteIsListed() {
        val favorite = hasText(PLACE.name) and hasAnyAncestor(hasTestTag(MapTestTags.FAVORITES_DIALOG))
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_BUTTON).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(favorite).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(favorite).assertIsDisplayed()
    }

    private companion object {
        // Open Atlantic: no launch site nearby that could be merged with the favorite.
        val PLACE = SavedPlace.fromCoordinates(latitude = 45.0, longitude = -30.0)
            .copy(name = "Restart Test Site", isFavorite = true)
        const val TIMEOUT_MILLIS = 20_000L
    }
}
