package com.cloudbasepredictor.screenshot

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.AppShell
import com.cloudbasepredictor.testutil.LAYOUT_SCREEN_TAG
import com.cloudbasepredictor.testutil.LargeWindow
import com.cloudbasepredictor.testutil.ShellCase
import com.cloudbasepredictor.testutil.ShellPage
import com.cloudbasepredictor.testutil.ShownPanes
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.largeWindow
import com.cloudbasepredictor.testutil.saveScreenshot
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.map.MapUiState
import org.junit.Rule
import org.junit.Test

/**
 * The real app shell in the windows of a phone on its side, a foldable and a tablet both ways: the panes in
 * every view, each pane alone, and the settings and About beside the rail. Not part of the regular suite;
 * the screenshot lane runs it after [ScreenshotCaptureTest]. Files are named `<screen>__<window>.png`, so
 * the contact sheet groups them by window. The map draws nothing here (inspection mode), so two runs give
 * the same pixels.
 */
class LargeScreenScreenshotCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fixtures = mutableMapOf<ForecastMode, ForecastReadyUiState>()

    @Test
    fun captureLandscapeWindows() = capture(isLandscape = true)

    @Test
    fun capturePortraitWindows() = capture(isLandscape = false)

    private fun capture(isLandscape: Boolean) {
        val shell = AppShell(composeRule, isLandscape) { mode ->
            fixtures.getOrPut(mode) { SimulatedTestData.forecastUiState(context, mode = mode) }
        }
        // The case without the system bars.
        val content = composeRule.onNodeWithTag(LAYOUT_SCREEN_TAG)
        val problems = shell.onTurnedHost {
            WINDOWS.filter { it.isLandscape == isLandscape }.flatMap { window -> screens(window) }
                .mapNotNull { (name, case) ->
                    val problem = shell.show(case)
                    if (problem == null) saveScreenshot("${name}__${case.window}", content.captureToImage())
                    problem?.let { "$name, ${case.window}: $it" }
                }
        }
        check(problems.isEmpty()) { problems.joinToString("\n") }
    }

    private fun screens(window: LargeWindow): List<Pair<String, ShellCase>> =
        ForecastMode.entries.map { mode ->
            "large_panes_${mode.name.lowercase()}" to ShellCase(window, ShownPanes.BOTH, mode = mode)
        } + listOf(
            "large_forecast" to ShellCase(window, ShownPanes.FORECAST),
            "large_map_card" to
                ShellCase(window, ShownPanes.MAP, mapState = MapUiState(selectedPlace = PreviewData.savedPlace)),
            "large_settings" to ShellCase(window, ShownPanes.MAP, page = ShellPage.SETTINGS),
            "large_about" to ShellCase(window, ShownPanes.MAP, page = ShellPage.ABOUT),
        )

    private companion object {
        val WINDOWS = listOf(
            largeWindow(731, 411),
            largeWindow(841, 701),
            largeWindow(1280, 800),
            largeWindow(800, 1280),
        )
    }
}
