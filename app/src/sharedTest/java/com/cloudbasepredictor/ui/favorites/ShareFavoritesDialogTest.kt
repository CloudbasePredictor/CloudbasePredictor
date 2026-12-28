package com.cloudbasepredictor.ui.favorites

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.ui.preview.FavoritesSharePreviewData
import com.cloudbasepredictor.ui.screens.forecast.AndroidForecastScreenPlatform
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShareFavoritesDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun aSecondCopy_dropsTheMessageOfTheFirstUntilItIsAnswered() {
        val answers = mutableListOf<(Boolean) -> Unit>()
        val action = with(FavoritesSharePreviewData.copyAction) {
            LinkCopyAction(label, copiedMessage, failedMessage, onCopy = { answers += it })
        }
        composeRule.setContent {
            CloudbasePredictorTheme {
                ShareFavoritesDialog(
                    strings = FavoritesSharePreviewData.strings,
                    platform = AndroidForecastScreenPlatform,
                    link = FavoritesSharePreviewData.link,
                    onShareLink = null,
                    copyAction = action,
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithText(action.label).performClick()
        composeRule.runOnIdle { answers.last()(true) }
        composeRule.onNodeWithText(action.copiedMessage).assertIsDisplayed()

        composeRule.onNodeWithText(action.label).performClick()
        composeRule.onNodeWithText(action.copiedMessage).assertDoesNotExist()

        composeRule.runOnIdle { answers.last()(false) }
        composeRule.onNodeWithText(action.failedMessage).assertIsDisplayed()
    }
}
