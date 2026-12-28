package com.cloudbasepredictor.ui.screens.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.platform.ViewRootForTest
import android.graphics.Rect
import android.util.Log
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.cloudbasepredictor.ui.components.rememberRestingMapLoader
import org.junit.Assert.assertTrue
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.ui.places.MapSearchTestTags
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlinx.coroutines.flow.map
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The search of the map over the real soft keyboard. */
@RunWith(AndroidJUnit4::class)
class MapSearchKeyboardTest {
    /** The v2 rule, for the location provider resumes from its own thread, see [MapLocationPermissionTest]. */
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun inTheLowestPaneUnderTheForecast_theSearchTakesTheWindow_andShowsSeveralRowsAboveTheKeyboard() {
        composeRule.setContent { CloudbasePredictorTheme { StackedUnderAForecast(LOWEST_STACKED_PANE) } }
        composeRule.onNodeWithTag(MapSearchTestTags.BAR).performClick()
        composeRule.onNodeWithTag(MapSearchTestTags.FIELD).performTextReplacement(PlacesSheetPreviewData.searchText)
        val keyboard = showKeyboard()

        val panel = composeRule.onNodeWithTag(MapSearchTestTags.SEARCH).getUnclippedBoundsInRoot()
        val panelHeight = panel.bottom - panel.top
        // Over the window it is well taller than the pane, also with the keyboard up.
        assertTrue("the search is $panelHeight high", panelHeight > LOWEST_STACKED_PANE * 1.5f)
        val rows = listOf("Brauneck", "Brauneck SW", "Brauneck Nord")
        rows.forEach { name -> composeRule.onNode(inSearch(name)).assertIsDisplayed() }
        val lowest = composeRule.onNode(inSearch(rows.last())).fetchSemanticsNode().boundsInWindow.bottom
        Log.i(TAG, "The soft keyboard starts at $keyboard px; the last row ends at $lowest px")
        assertTrue("the last row ends at $lowest px, under the keyboard at $keyboard px", lowest <= keyboard + 1)
    }

    /**
     * Asks for the soft keyboard and waits for it: the top of the keyboard in the window of the search, in pixels of
     * that window. Fails when no keyboard comes, as the emulators of the checks have a soft keyboard.
     */
    private fun showKeyboard(): Float {
        val view = requireNotNull(
            (composeRule.onNodeWithTag(MapSearchTestTags.FIELD).fetchSemanticsNode().root as? ViewRootForTest)?.view,
        )
        composeRule.runOnUiThread {
            ViewCompat.getWindowInsetsController(view)?.show(WindowInsetsCompat.Type.ime())
            view.context.getSystemService(InputMethodManager::class.java).showSoftInput(view, 0)
        }
        var top: Float? = null
        runCatching {
            composeRule.waitUntil(KEYBOARD_TIMEOUT_MILLIS) {
                top = keyboardTop(view)
                top != null
            }
        }
        composeRule.waitForIdle()
        return checkNotNull(keyboardTop(view) ?: top) { "No soft keyboard showed in $KEYBOARD_TIMEOUT_MILLIS ms" }
    }

    /**
     * The top of the keyboard in the window of [view], or null while none shows. From Android 11 the keyboard is an
     * inset of the window; below, a window that resizes for it ends where it starts, which the visible frame tells.
     */
    private fun keyboardTop(view: View): Float? {
        val root = view.rootView
        val ime = ViewCompat.getRootWindowInsets(view)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        if (ime > 0) return (root.height - ime).toFloat()
        val frame = Rect().also(view::getWindowVisibleDisplayFrame)
        val screenHeight = view.resources.displayMetrics.heightPixels
        val covered = screenHeight - frame.bottom
        val origin = IntArray(2).also(root::getLocationOnScreen)
        val minimum = KEYBOARD_MINIMUM_HEIGHT.value * view.resources.displayMetrics.density
        return if (covered >= minimum) (frame.bottom - origin[1]).toFloat() else null
    }

    /** The map in the pane under the forecast, as on a tablet held upright. */
    @Composable
    private fun StackedUnderAForecast(height: Dp) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(1f))
            Box(Modifier.fillMaxWidth().height(height)) {
                MapScreen(
                    uiState = MapUiState(initialCamera = BRAUNECK_CAMERA),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onSaveCameraPosition = { _, _, _ -> },
                    places = MapPlacesState(placeSearch = FakePlaceSearch),
                    pane = MapPane(
                        place = null,
                        isForecastOpen = true,
                        isBelowForecast = true,
                        onClose = {},
                        loader = rememberRestingMapLoader(),
                    ),
                )
            }
        }
    }

    private fun inSearch(text: String) = hasText(text) and hasAnyAncestor(hasTestTag(MapSearchTestTags.SEARCH))

    private companion object {
        val BRAUNECK_CAMERA = MapCameraData(latitude = 47.665, longitude = 11.53, zoom = 12.0)
        const val KEYBOARD_TIMEOUT_MILLIS = 10_000L

        /** Less than any soft keyboard, more than the navigation bar. */
        val KEYBOARD_MINIMUM_HEIGHT = 120.dp
        val LOWEST_STACKED_PANE = 200.dp
        const val TAG = "MapSearchTest"
    }
}
