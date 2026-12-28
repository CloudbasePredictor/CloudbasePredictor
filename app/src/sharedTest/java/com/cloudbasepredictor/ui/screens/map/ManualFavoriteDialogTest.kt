package com.cloudbasepredictor.ui.screens.map

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The point that the dialog understood stands in the place of the help before it is saved. */
@RunWith(AndroidJUnit4::class)
class ManualFavoriteDialogTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var saved: SavedPlace? = null

    @Test
    fun theUnderstoodPoint_followsTheText_andIsTheSavedOne() {
        setDialog()
        type(R.string.label_name, "Cape")

        type(R.string.label_coordinates, "33.92 S 18.42 W")
        assertShows("33.9200° S, 18.4200° W")

        // The words are not read as hemispheres, and the line says so.
        type(R.string.label_coordinates, "33.92 South 18.42 West")
        assertShows("33.9200° N, 18.4200° E")

        composeRule.onNodeWithText(text(R.string.action_save)).performClick()
        assertEquals(33.92 to 18.42, saved?.let { it.latitude to it.longitude })
    }

    @Test
    fun theUnderstoodPoint_needsNoName_andDoesNotMoveTheButtons() {
        setDialog()
        val saveTop = saveTop()
        assertShowsTheHelp()

        type(R.string.label_coordinates, "47.3769, 8.5417")
        assertShows("47.3769° N, 8.5417° E")
        assertEquals(saveTop, saveTop())

        type(R.string.label_coordinates, "47.3769, 8.5417, 1200")
        assertShowsTheHelp()
        assertEquals(saveTop, saveTop())
    }

    private fun setDialog() = composeRule.setContent {
        CloudbasePredictorTheme {
            ManualFavoriteDialog(onSave = { saved = it }, onDismiss = {})
        }
    }

    private fun type(label: Int, value: String) =
        composeRule.onNode(hasText(text(label)) and hasSetTextAction()).performTextReplacement(value)

    private fun assertShows(point: String) {
        help().assertDoesNotExist()
        line().assertIsDisplayed().assertTextEquals(point, includeEditableText = false)
        assertEquals(
            listOf("${text(R.string.label_coordinates)}: $point"),
            line().fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription),
        )
    }

    private fun assertShowsTheHelp() {
        help().assertIsDisplayed()
        val semantics = line().fetchSemanticsNode().config
        assertNull(semantics.getOrNull(SemanticsProperties.Text))
        assertNull(semantics.getOrNull(SemanticsProperties.ContentDescription))
    }

    private fun help() = composeRule.onNodeWithText(text(R.string.manual_favorite_coordinates_help))

    private fun line() = composeRule.onNodeWithTag(MapTestTags.MANUAL_FAVORITE_UNDERSTOOD)

    private fun saveTop() =
        composeRule.onNodeWithText(text(R.string.action_save)).fetchSemanticsNode().boundsInRoot.top

    private fun text(id: Int) = composeRule.activity.getString(id)
}
