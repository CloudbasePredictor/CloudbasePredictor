package com.cloudbasepredictor.ui.screens.map

import android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
import android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
import android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.R
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowDialog

/** The activity and the open dialog survive a turn of the phone. The keyboard itself needs a device. */
@RunWith(AndroidJUnit4::class)
class ManualFavoriteDialogTurnTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var windowHeightDp by mutableStateOf(SIDE_HEIGHT_DP)

    @Test
    fun theWindowShrinksForTheKeyboardOnlyUpright_andATurnKeepsTheText() {
        setDialog()
        composeRule.onNode(hasText(composeRule.activity.getString(R.string.label_coordinates)) and hasSetTextAction())
            .performTextReplacement(TYPED)

        val modes = listOf(UPRIGHT_HEIGHT_DP, SIDE_HEIGHT_DP, UPRIGHT_HEIGHT_DP).map { height ->
            windowHeightDp = height
            composeRule.waitForIdle()
            composeRule.onNodeWithText(TYPED).assertIsDisplayed()
            keyboardMode()
        }

        assertEquals(listOf(SOFT_INPUT_ADJUST_RESIZE, SOFT_INPUT_ADJUST_PAN, SOFT_INPUT_ADJUST_RESIZE), modes)
    }

    private fun setDialog() = composeRule.setContent {
        val real = LocalWindowInfo.current
        val density = composeRule.activity.resources.displayMetrics.density
        val turned = object : WindowInfo by real {
            override val containerSize get() = IntSize(real.containerSize.width, (windowHeightDp * density).toInt())
        }
        CompositionLocalProvider(LocalWindowInfo provides turned) {
            CloudbasePredictorTheme { ManualFavoriteDialog(onSave = {}, onDismiss = {}) }
        }
    }

    private fun keyboardMode(): Int =
        requireNotNull(ShadowDialog.getLatestDialog().window).attributes.softInputMode and SOFT_INPUT_MASK_ADJUST

    private companion object {
        const val SIDE_HEIGHT_DP = 320
        const val UPRIGHT_HEIGHT_DP = 800
        const val TYPED = "33.92 S 18.42 W"
    }
}
