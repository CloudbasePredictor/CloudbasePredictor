package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

/** The map panel under the chart rests open or closed, however the drag of its handle ends. */
class ForecastMapPanelTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var windowHeight by mutableStateOf(480.dp)
    private val rests = mutableListOf<Boolean>()

    /** The system can take a gesture over, for example for Back; the panel then gets a cancel instead of an up. */
    @Test
    fun interruptedDrag_endsLikeAFinishedOne() {
        showPanel()

        touchPanel {
            down(Offset(centerX, HANDLE.toPx() / 2))
            moveInSteps(-100.dp)
            cancel()
        }
        assertRests(isOpen = listOf(true), height = windowHeight / 3 + HANDLE)

        touchPanel {
            down(Offset(centerX, HANDLE.toPx() / 2))
            moveInSteps(140.dp)
            cancel()
        }
        assertRests(isOpen = listOf(true, false), height = HANDLE)
    }

    @Test
    fun drag_goesOnWhenTheWindowChangesItsHeight() {
        showPanel()

        touchPanel {
            down(Offset(centerX, HANDLE.toPx() / 2))
            moveInSteps(-100.dp)
        }
        windowHeight = 420.dp
        composeRule.waitForIdle()
        touchPanel { up() }

        assertRests(isOpen = listOf(true), height = windowHeight / 3 + HANDLE)
    }

    private fun showPanel() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                Box(modifier = Modifier.height(windowHeight)) {
                    ForecastMapPanel(
                        currentPlace = PreviewData.savedPlace,
                        favoritePlaces = emptyList(),
                        onLocationChanged = { _, _ -> },
                        onExpandedChanged = { rests += it },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        assertRests(isOpen = emptyList(), height = HANDLE)
    }

    private fun touchPanel(block: TouchInjectionScope.() -> Unit) {
        composeRule.onNodeWithTag(ForecastTestTags.MAP_PANEL_SURFACE).performTouchInput(block)
    }

    private fun TouchInjectionScope.moveInSteps(distance: Dp) {
        repeat(DRAG_STEPS) { moveBy(Offset(0f, distance.toPx() / DRAG_STEPS)) }
    }

    /** Waits, because the map inside the panel keeps the screen from becoming idle in a predictable time. */
    private fun assertRests(isOpen: List<Boolean>, height: Dp) {
        var panelHeight = Dp.Unspecified
        val hasSettled = runCatching {
            composeRule.waitUntil(TIMEOUT_MILLIS) {
                panelHeight = composeRule.onNodeWithTag(ForecastTestTags.MAP_PANEL_SURFACE).getBoundsInRoot().height
                rests == isOpen && abs(panelHeight.value - height.value) <= 1f
            }
        }.isSuccess
        assertTrue("the panel is $panelHeight high instead of $height, reported open: $rests", hasSettled)
    }

    private companion object {
        val HANDLE = 24.dp
        const val DRAG_STEPS = 5
        const val TIMEOUT_MILLIS = 5_000L
    }
}
