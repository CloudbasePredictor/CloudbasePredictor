package com.cloudbasepredictor

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.util.Consumer
import androidx.core.view.allViews
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.panes.MainNavigationItem
import com.cloudbasepredictor.ui.panes.windowLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.maplibre.android.maps.MapView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Turns the device, or closes the map, while the map is being tapped. A map view that leaves the window
 * loses its renderer. A tap that is handled before the next one is there ends the app inside
 * `libmaplibre.so` (https://github.com/maplibre/maplibre-native/issues/4549); one that is handled when
 * the map is gone for good can block the main thread for ever.
 */
@RunWith(AndroidJUnit4::class)
class MapTurnInstrumentedTest {
    /**
     * A main thread that waits for a renderer that is gone never comes back, and would hang the cleanup of
     * the test and all tests after it. So it ends the process, with the place where the main thread waits.
     */
    @get:Rule(order = 0)
    val hangGuard = object : ExternalResource() {
        @Volatile
        private var isDone = false

        override fun before() {
            thread(isDaemon = true) {
                while (!isDone) {
                    val hasAnswered = CountDownLatch(1)
                    Handler(Looper.getMainLooper()).post(hasAnswered::countDown)
                    if (!hasAnswered.await(ANSWER_MILLIS, TimeUnit.MILLISECONDS)) {
                        throw AssertionError("The main thread does not answer").apply {
                            stackTrace = Looper.getMainLooper().thread.stackTrace
                        }
                    }
                    SystemClock.sleep(PING_MILLIS)
                }
            }
        }

        override fun after() {
            isDone = true
        }
    }

    @get:Rule(order = 1)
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
    fun setUp() {
        composeRule.runOnUiThread {
            graph.dataSourceRepository.setPreference(DataSourcePreference.SIMULATED)
            // A phone on its side closes the map for a forecast otherwise.
            graph.panePreferences.setMapOpen(landscapeLayout(), true)
        }
        // The device may be in landscape already, and then there would be no turn to wait for.
        turn(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
    }

    @After
    fun tearDown() = composeRule.runOnUiThread {
        graph.panePreferences.isForecastOpen = true
        graph.panePreferences.setMapOpen(landscapeLayout(), !landscapeLayout().isShort)
        graph.dataSourceRepository.setPreference(DataSourcePreference.REAL)
    }

    @Test
    fun turningTheDevice_whileTheMapStartsAndIsTapped_keepsTheMapView() {
        TAPS_AFTER_TURN_MILLIS.forEach { tapDelay ->
            composeRule.activityRule.scenario.recreate()
            val map = awaitMap()
            map.addOnAttachStateChangeListener(detachCounter)

            turnAndTap(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, tapDelay)
            awaitTapHandled()
            composeRule.waitForIdle()
            // Not if the map took the tap for one on its page, before the panes were there.
            if (isForecastSelected()) closeForecast()
            turn(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)

            composeRule.onNodeWithTag(MapTestTags.MAP_CONTENT).assertIsDisplayed()
            map.removeOnAttachStateChangeListener(detachCounter)
            composeRule.runOnUiThread { maps += map to findMap() }
        }

        maps.forEach { (before, after) -> assertSame("Another map view", before, after) }
        assertEquals("Times that a map view left the window", 0, detaches)
    }

    /** The forecast is the page: in portrait it stands alone, and the map beside it goes with the tap in it. */
    @Test
    fun turningTheDevice_afterATapOnTheMapBesideTheForecast_leavesTheAppResponsive() {
        assumeTrue("Both panes fit in portrait", portraitLayout().arrangement == null)
        repeat(REMOVALS) {
            openForecastBesideMap()
            // At once: the map is gone a few frames after the turn.
            turnAndTap(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, tapDelay = 0)
            assertMapIsGone()
            closeForecast()
        }
    }

    @Test
    fun closingTheMap_afterATapOnIt_leavesTheAppResponsive() {
        openForecastBesideMap()
        composeRule.runOnUiThread {
            assertTrue("The tap did not reach the map", tapMap())
            graph.panePreferences.setMapOpen(landscapeLayout(), false)
            // Keeps the main thread until the map is gone, so that the tap can only be handled after that.
            repeat(REMOVAL_FRAMES) {
                Snapshot.sendApplyNotifications()
                if (findMap() != null) composeRule.mainClock.advanceTimeByFrame()
            }
            assertNull("The map is still there after $REMOVAL_FRAMES frames", findMap())
        }
        assertMapIsGone()
    }

    private fun openForecastBesideMap() {
        turn(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
        val map = awaitMap()
        composeRule.runOnUiThread { assertTrue("The tap did not reach the map", tapMap()) }
        composeRule.waitUntil(TIMEOUT_MILLIS) { isForecastSelected() }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { assertSame("The map did not stay beside the forecast", map, findMap()) }
    }

    private fun assertMapIsGone() {
        composeRule.mainClock.advanceTimeByFrame()
        awaitTapHandled()
        composeRule.waitForIdle()
        composeRule.runOnUiThread { assertNull("The map is still there", findMap()) }
    }

    /** The map acts on a tap only once it cannot become a double tap. [hangGuard] watches meanwhile. */
    private fun awaitTapHandled() {
        val isHandled = CountDownLatch(1)
        Handler(Looper.getMainLooper()).postDelayed(isHandled::countDown, TAP_HANDLED_MILLIS)
        isHandled.await()
    }

    private fun turnAndTap(orientation: Int, tapDelay: Long) {
        val hasTapped = CountDownLatch(1)
        var isOnMap = false
        turn(orientation) { decorView ->
            val tap = Runnable {
                isOnMap = tapMap()
                hasTapped.countDown()
            }
            if (tapDelay == 0L) tap.run() else decorView.postDelayed(tap, tapDelay)
        }
        assertTrue("No tap", hasTapped.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS))
        assertTrue("The tap $tapDelay ms after the turn did not reach the map", isOnMap)
    }

    /** Calls [onTurned] when the window has turned and before the panes are laid out anew. */
    private fun turn(orientation: Int, onTurned: (decorView: View) -> Unit = {}) {
        val activity = composeRule.activity
        val hasTurned = CountDownLatch(1)
        // Of the activity: the application can hear of the turn when the panes have been laid out already.
        val listener = object : Consumer<Configuration> {
            override fun accept(value: Configuration) {
                activity.removeOnConfigurationChangedListener(this)
                onTurned(activity.window.decorView)
                hasTurned.countDown()
            }
        }
        composeRule.runOnUiThread {
            val isPortrait = activity.resources.configuration.run { screenHeightDp > screenWidthDp }
            if (isPortrait == (orientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)) {
                hasTurned.countDown()
            } else {
                activity.addOnConfigurationChangedListener(listener)
            }
            activity.requestedOrientation = orientation
        }
        assertTrue("The window did not turn", hasTurned.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS))
        composeRule.waitForIdle()
    }

    /** The map on the screen as soon as it takes taps; its style and tiles may still be loading. */
    private fun awaitMap(): MapView {
        composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.runOnUiThread { findMap() != null } }
        val map = composeRule.runOnUiThread { checkNotNull(findMap()) }
        var isReady = false
        composeRule.runOnUiThread { map.getMapAsync { isReady = true } }
        composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.runOnUiThread { isReady } }
        return map
    }

    /** In landscape a tap opens the forecast beside the map; without it the map has the window again. */
    private fun closeForecast() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun isForecastSelected() = composeRule
        .onAllNodes(hasTestTag(MainNavigationItem.FORECAST.testTag) and isSelected())
        .fetchSemanticsNodes().isNotEmpty()

    /**
     * As the window gets it from the system, but without waiting for the window to be idle.
     * Returns whether the map was there to take it.
     */
    private fun tapMap(): Boolean {
        val map = findMap() ?: return false
        val corner = IntArray(2).also(map::getLocationInWindow)
        val x = corner[0] + map.width / 2f
        val y = corner[1] + map.height / 2f
        val time = SystemClock.uptimeMillis()
        return listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).all { action ->
            val event = MotionEvent.obtain(time, time, action, x, y, 0)
            composeRule.activity.dispatchTouchEvent(event).also { event.recycle() }
        }
    }

    private fun landscapeLayout() = windowSides().let { windowLayout(it.max(), it.min()) }

    private fun portraitLayout() = windowSides().let { windowLayout(it.min(), it.max()) }

    private fun windowSides() = composeRule.activity.resources.configuration.run {
        listOf(screenWidthDp.toFloat(), screenHeightDp.toFloat())
    }

    private fun findMap(): MapView? =
        (composeRule.activity.window.decorView as ViewGroup).allViews.filterIsInstance<MapView>().firstOrNull()

    private companion object {
        const val TIMEOUT_MILLIS = 30_000L
        const val TAP_HANDLED_MILLIS = 1_000L
        const val ANSWER_MILLIS = 20_000L
        const val PING_MILLIS = 500L
        const val REMOVALS = 3
        const val REMOVAL_FRAMES = 10
        val TAPS_AFTER_TURN_MILLIS = listOf(0L, 100L, 200L, 300L, 400L, 500L)
    }
}
