package com.cloudbasepredictor.ui.screens.forecast

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.R
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The place dialog asks before it deletes a favorite. */
class PlaceDialogInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var isOpen by mutableStateOf(true)
    private var deletions = 0

    @Before
    fun askAfterTypingAnotherName() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                if (isOpen) {
                    PlaceDialog(
                        strings = forecastScreenStrings(),
                        platform = AndroidForecastScreenPlatform,
                        placeId = PLACE.id,
                        currentName = PLACE.name,
                        isFavorite = true,
                        otherFavorites = emptyList(),
                        onSave = {},
                        onDelete = { deletions++ },
                        onShareLink = {},
                        onFavoriteSelected = {},
                        onDismiss = { isOpen = false },
                    )
                }
            }
        }
        composeRule.onNodeWithText(PLACE.name).performTextReplacement(TYPED_NAME)
        composeRule.onNodeWithText(string(R.string.action_delete)).performClick()
        composeRule.onNodeWithText(question).assertIsDisplayed()
        assertEquals("the first tap only asks", 0, deletions)
    }

    @Test
    fun cancel_returnsToTheDialogWithTheTypedName() {
        composeRule.onAllNodesWithText(string(R.string.action_cancel)).onLast().performClick()

        assertBackInTheDialog()
    }

    @Test
    fun back_returnsToTheDialogWithTheTypedName() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

        assertBackInTheDialog()
    }

    @Test
    fun delete_deletesOnceAndClosesBoth() {
        composeRule.onAllNodesWithText(string(R.string.action_delete)).onLast().performClick()

        composeRule.waitForIdle()
        assertEquals(1, deletions)
        assertFalse(isOpen)
        composeRule.onNodeWithText(question).assertDoesNotExist()
    }

    private fun assertBackInTheDialog() {
        composeRule.waitForIdle()
        composeRule.onNodeWithText(question).assertDoesNotExist()
        composeRule.onNodeWithText(TYPED_NAME).assertIsDisplayed()
        assertEquals(0, deletions)
    }

    private val question: String
        get() = composeRule.activity.getString(R.string.dialog_delete_favorite_question, PLACE.name)

    private fun string(@StringRes id: Int): String = composeRule.activity.getString(id)

    private companion object {
        val PLACE = PreviewData.savedPlace
        const val TYPED_NAME = "Typed but not saved"
    }
}
