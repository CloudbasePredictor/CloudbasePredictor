package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.places.PlacesOverviewState
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.ui.places.ForecastPlacesOverview
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The actions of the places in the list of places: open, rename, share and delete, and sharing them all. */
@RunWith(AndroidJUnit4::class)
class PlaceActionsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val current = SimulatedTestData.brauneckPlace.copy(isFavorite = true)
    private val zurich = SavedPlace("favorite-zurich", "Zurich", 47.3769, 8.5417, isFavorite = true)

    private var opened: SavedPlace? = null
    private var renamed: Pair<SavedPlace, String>? = null
    private var renamedCurrent: String? = null
    private var shared: SavedPlace? = null
    private var sharedCurrent = false
    private var deleted: SavedPlace? = null
    private var deletedCurrent = false

    private fun showList() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context).copy(
                        selectedPlace = current,
                        favoritePlaces = listOf(current, zurich),
                    ),
                    onDateSelected = {},
                    onSaveFavorite = { renamedCurrent = it },
                    onDeleteFavorite = { deletedCurrent = true },
                    onFavoriteSelected = { opened = it },
                    onShareLink = { sharedCurrent = true },
                    onOpenMap = {},
                    placesOverview = ForecastPlacesOverview(PlacesOverviewState.EMPTY, nowMillis = 0L),
                    onRenameFavorite = { place, name -> renamed = place to name },
                    onDeleteFavoritePlace = { deleted = it },
                    onSharePlaceLink = { shared = it },
                )
            }
        }
        composeRule.onNodeWithTag(ForecastTestTags.PLACE_NAME_BUTTON).performClick()
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LIST).assertIsDisplayed()
    }

    private fun openActions(place: SavedPlace) {
        val label = context.getString(R.string.cd_places_row_actions, place.name)
        composeRule.onNode(hasContentDescription(label)).performClick()
        composeRule.onNodeWithTag(ForecastTestTags.PLACE_ACTIONS_DIALOG).assertIsDisplayed()
    }

    private fun tap(resId: Int) {
        composeRule.onNodeWithText(context.getString(resId)).performClick()
    }

    @Test
    fun placeName_showsThatItOpensTheListOfPlaces() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context),
                    onDateSelected = {},
                    onOpenMap = {},
                    placesOverview = ForecastPlacesOverview(PlacesOverviewState.EMPTY, nowMillis = 0L),
                )
            }
        }
        composeRule.onNodeWithTag(ForecastTestTags.PLACE_NAME_LIST_HINT, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun rowButton_offersTheFourActions_andOpenOpensThePlace() {
        showList()
        openActions(zurich)
        val actions = listOf(
            R.string.places_action_open,
            R.string.places_action_rename,
            R.string.action_share_link,
            R.string.action_delete,
        )
        actions.forEach { composeRule.onNodeWithText(context.getString(it)).assertIsDisplayed() }

        tap(R.string.places_action_open)

        composeRule.runOnIdle { assertEquals(zurich, opened) }
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LIST).assertDoesNotExist()
    }

    @Test
    fun longPressOnTheName_opensTheActions_andShareLinkSharesThatPlace() {
        showList()
        composeRule.onNode(hasText(zurich.name), useUnmergedTree = true).performTouchInput { longClick() }
        composeRule.onNodeWithTag(ForecastTestTags.PLACE_ACTIONS_DIALOG).assertIsDisplayed()

        tap(R.string.action_share_link)

        composeRule.runOnIdle {
            assertEquals(zurich, shared)
            assertEquals(false, sharedCurrent)
        }
        // Sharing keeps the list open.
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LIST).assertIsDisplayed()
    }

    @Test
    fun rename_givesTheOtherFavoriteTheTypedName() {
        showList()
        openActions(zurich)
        tap(R.string.places_action_rename)
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Zurich hill")
        tap(R.string.action_save)

        composeRule.runOnIdle {
            assertEquals(zurich to "Zurich hill", renamed)
            assertNull(renamedCurrent)
        }
    }

    @Test
    fun rename_ofThePlaceOnScreen_goesTheWayOfTheStar() {
        showList()
        openActions(current)
        tap(R.string.places_action_rename)
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Brauneck north")
        tap(R.string.action_save)

        composeRule.runOnIdle {
            assertEquals("Brauneck north", renamedCurrent)
            assertNull(renamed)
        }
    }

    @Test
    fun delete_asksFirst_andCancelKeepsThePlace() {
        showList()
        openActions(zurich)
        tap(R.string.action_delete)
        composeRule.onNodeWithText(context.getString(R.string.dialog_delete_favorite_question, zurich.name))
            .assertIsDisplayed()

        tap(R.string.action_cancel)
        composeRule.runOnIdle { assertNull(deleted) }

        openActions(zurich)
        tap(R.string.action_delete)
        tap(R.string.action_delete)
        composeRule.runOnIdle {
            assertEquals(zurich, deleted)
            assertEquals(false, deletedCurrent)
        }
    }

    @Test
    fun shareAll_opensTheDialogOfTheFavoritesLink() {
        showList()
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_SHARE_ALL).performClick()

        composeRule.onNodeWithText(context.getString(R.string.favorites_share_title)).assertIsDisplayed()
    }
}
