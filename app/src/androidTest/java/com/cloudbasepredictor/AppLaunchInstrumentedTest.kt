package com.cloudbasepredictor

import android.content.pm.ActivityInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.panes.MainNavigationItem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppLaunchInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appLaunches_andHomeScreenIsVisible() {
        assertMapChromeVisible()
    }

    @Test
    fun applicationGraph_resolvesCoreBindings() {
        val application = composeRule.activity.application as CloudbasePredictorApplication

        assertSame(
            application.appGraph.metroViewModelFactory,
            application.appGraph.metroViewModelFactory,
        )
        assertSame(
            application.appGraph.openMeteoRemoteDataSource,
            application.appGraph.openMeteoRemoteDataSource,
        )
    }

    @Test
    fun turningTheDevice_keepsTheActivity_theMap_andTheDarkSystemBars() {
        val activity = composeRule.activity
        val preferences = (activity.application as CloudbasePredictorApplication).appGraph.userPreferences
        val previousTheme = preferences.themePreference.value
        try {
            composeRule.runOnUiThread { preferences.selectTheme(ThemePreference.DARK) }
            composeRule.waitForIdle()
            turn(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)

            composeRule.onNodeWithTag(MainNavigationItem.MAP.testTag).assertIsDisplayed()
            composeRule.onNodeWithTag(MapTestTags.ATTRIBUTION_OVERLAY).assertIsDisplayed()
            assertSame(activity, composeRule.activity)
            assertFalse("Dark icons on a dark bar", areStatusBarIconsDark())

            turn(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
            assertFalse("Dark icons on a dark bar", areStatusBarIconsDark())
        } finally {
            composeRule.runOnUiThread { preferences.selectTheme(previousTheme) }
        }
    }

    private fun turn(orientation: Int) {
        val isLandscape = orientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        composeRule.runOnUiThread { composeRule.activity.requestedOrientation = orientation }
        composeRule.waitUntil(ROTATION_TIMEOUT_MILLIS) {
            val size = composeRule.activity.resources.configuration
            size.screenWidthDp > size.screenHeightDp == isLandscape
        }
        composeRule.waitForIdle()
    }

    private fun areStatusBarIconsDark(): Boolean = composeRule.runOnUiThread {
        val window = composeRule.activity.window
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars
    }

    private fun assertMapChromeVisible() {
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_CHIP).assertIsDisplayed()
        composeRule.onNodeWithTag(MapTestTags.SETTINGS_BUTTON).assertIsDisplayed()
        composeRule.onNodeWithTag(MapTestTags.ATTRIBUTION_OVERLAY).assertIsDisplayed()
    }

    private companion object {
        const val ROTATION_TIMEOUT_MILLIS = 10_000L
    }
}
