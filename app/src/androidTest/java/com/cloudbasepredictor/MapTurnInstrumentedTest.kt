package com.cloudbasepredictor

import android.content.ComponentCallbacks
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.view.allViews
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.panes.MainNavigationItem
import com.cloudbasepredictor.ui.panes.windowLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.maps.MapView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Turns the device while the map starts and is being tapped. A map view that leaves the window loses
 * its renderer, and a tap that comes before the next one is there ends the app inside `libmaplibre.so`
 * (https://github.com/maplibre/maplibre-native/issues/4549).
 */
@RunWith(AndroidJUnit4::class)
class MapTurnInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val graph get() = (composeRule.activity.application as CloudbasePredictorApplication).appGraph
    private val maps = mutableListOf<Pair<MapView, MapView?>>()
    private var detaches = 0
    private val detachCounter = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) = Unit
        override fun onViewDetachedFromWindow(view: View) {
            detaches++
        }
    }

    @Before
    fun setUp() = composeRule.runOnUiThread {
        graph.dataSourceRepository.setPreference(DataSourcePreference.SIMULATED)
        // A phone on its side closes the map for a forecast otherwise.
        graph.panePreferences.setMapOpen(landscapeLayout(), true)
    }

    @After
    fun tearDown() = composeRule.runOnUiThread {
        graph.panePreferences.setMapOpen(landscapeLayout(), !landscapeLayout().isShort)
        graph.dataSourceRepository.setPreference(DataSourcePreference.REAL)
    }

    @Test
    fun turningTheDevice_whileTheMapStartsAndIsTapped_keepsTheMapView() {
        TAPS_AFTER_TURN_MILLIS.forEach { tapDelay ->
            composeRule.activityRule.scenario.recreate()
            composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.runOnUiThread { findMap() != null } }
            val map = composeRule.runOnUiThread { checkNotNull(findMap()) }
            map.addOnAttachStateChangeListener(detachCounter)

            turn(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) { decorView ->
                decorView.postDelayed(::tapMap, tapDelay)
            }
            // The map acts on a tap only once it cannot become a double tap.
            SystemClock.sleep(tapDelay + TAP_HANDLED_MILLIS)
            composeRule.waitForIdle()
            closeForecast()
            turn(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)

            composeRule.onNodeWithTag(MapTestTags.MAP_CONTENT).assertIsDisplayed()
            map.removeOnAttachStateChangeListener(detachCounter)
            composeRule.runOnUiThread { maps += map to findMap() }
        }

        maps.forEach { (before, after) -> assertSame("Another map view", before, after) }
        assertEquals("Times that a map view left the window", 0, detaches)
    }

    /** Calls [onTurned] when the window has turned and before the panes are laid out anew. */
    private fun turn(orientation: Int, onTurned: (decorView: View) -> Unit = {}) {
        val application = composeRule.activity.application
        val decorView = composeRule.activity.window.decorView
        val hasTurned = CountDownLatch(1)
        val callbacks = object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) {
                application.unregisterComponentCallbacks(this)
                onTurned(decorView)
                hasTurned.countDown()
            }

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = Unit
        }
        composeRule.runOnUiThread {
            application.registerComponentCallbacks(callbacks)
            composeRule.activity.requestedOrientation = orientation
        }
        assertTrue("The window did not turn", hasTurned.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS))
        composeRule.waitForIdle()
    }

    /** In landscape a tap opens the forecast beside the map; without it the next turn shows the map again. */
    private fun closeForecast() {
        val forecast = composeRule.onAllNodes(hasTestTag(MainNavigationItem.FORECAST.testTag) and isSelected())
        if (forecast.fetchSemanticsNodes().isEmpty()) return
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    /** As the window gets it from the system, but without waiting for the window to be idle. */
    private fun tapMap() {
        val map = findMap() ?: return
        val corner = IntArray(2).also(map::getLocationInWindow)
        val x = corner[0] + map.width / 2f
        val y = corner[1] + map.height / 2f
        val time = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
            val event = MotionEvent.obtain(time, time, action, x, y, 0)
            composeRule.activity.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    private fun landscapeLayout() = composeRule.activity.resources.configuration.run {
        val sides = listOf(screenWidthDp.toFloat(), screenHeightDp.toFloat())
        windowLayout(sides.max(), sides.min())
    }

    private fun findMap(): MapView? =
        (composeRule.activity.window.decorView as ViewGroup).allViews.filterIsInstance<MapView>().firstOrNull()

    private companion object {
        const val TIMEOUT_MILLIS = 30_000L
        const val TAP_HANDLED_MILLIS = 1_000L
        val TAPS_AFTER_TURN_MILLIS = listOf(0L, 100L, 200L, 300L, 400L, 500L)
    }
}
