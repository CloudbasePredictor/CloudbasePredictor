package com.cloudbasepredictor.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.ui.panes.ForecastMapPanes
import com.cloudbasepredictor.ui.panes.PaneArrangement
import com.cloudbasepredictor.ui.panes.PaneBorder
import com.cloudbasepredictor.ui.panes.PaneTestTags
import com.cloudbasepredictor.ui.panes.VisiblePanes
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PaneBorderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var visible by mutableStateOf(BOTH)
    private var share by mutableStateOf(START_SHARE)
    private var isDragged = false

    @Test
    fun borderThatGoesAwayDuringItsDrag_leavesNothingBehind() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastMapPanes(
                    arrangement = PaneArrangement.STACKED,
                    visible = visible,
                    border = PaneBorder(
                        label = "",
                        share = share,
                        onShareChanged = {},
                        onDraggedChanged = { isDragged = it },
                    ),
                    forecast = { Box(Modifier.fillMaxSize()) },
                    map = { Box(Modifier.fillMaxSize().testTag(MAP)) },
                    modifier = Modifier.requiredSize(width = 300.dp, height = 640.dp),
                )
            }
        }
        val before = mapTop()
        composeRule.onNodeWithTag(PaneTestTags.BORDER).performTouchInput {
            down(center)
            repeat(DRAG_STEPS) { moveBy(Offset(0f, -10.dp.toPx())) }
        }
        composeRule.waitForIdle()
        assertTrue(isDragged)
        assertTrue("$before -> ${mapTop()}", mapTop() < before - 40f)

        visible = VisiblePanes(forecast = true, map = false)
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag(PaneTestTags.BORDER).assertCountEquals(0)
        assertFalse("The map must take input again", isDragged)
        composeRule.onRoot().performTouchInput { up() }
        visible = BOTH
        composeRule.waitForIdle()
        assertEquals(before, mapTop(), 1f)
        assertFalse(isDragged)
    }

    private fun mapTop() = composeRule.onNodeWithTag(MAP).getUnclippedBoundsInRoot().top.value

    private companion object {
        val BOTH = VisiblePanes(forecast = true, map = true)
        const val START_SHARE = 0.65f
        const val DRAG_STEPS = 6
        const val MAP = "map"
    }
}
