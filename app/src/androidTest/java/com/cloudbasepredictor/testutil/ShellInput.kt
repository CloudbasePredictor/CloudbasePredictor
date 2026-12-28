package com.cloudbasepredictor.testutil

import android.app.Activity
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.TimeoutException

/**
 * Shell-injected input (`input swipe`) goes to whatever window is on top when the system
 * dispatches it, not to the composable under test. [swipe] waits until the activity window has
 * input focus, answering "Wait" to a system dialog about an app that does not respond, and
 * [logWindows] records which window had focus when a gesture had no effect.
 */
object ShellInput {
    private const val TAG = "ShellInput"
    private const val FOCUS_TIMEOUT_MILLIS = 10_000L
    private const val FOCUS_POLL_MILLIS = 50L
    private const val SYSTEM_IDLE_MILLIS = 300L
    private const val SYSTEM_IDLE_TIMEOUT_MILLIS = 5_000L
    private const val SWIPE_DURATION_MILLIS = 500
    private const val SWIPE_STEPS = 20
    private const val WAIT_BUTTON_ID = "android:id/aerr_wait"
    private val focusLine = Regex("mCurrentFocus|mFocusedApp")
    private val notRespondingTitle = Regex("mCurrentFocus=.*Application Not Responding: ([\\w.:]+)")

    /** Swipes once [activity]'s window has input focus and the system is idle. */
    fun swipe(activity: Activity, startX: Int, startY: Int, endX: Int, endY: Int) {
        awaitWindowReady(activity)
        shell("input swipe $startX $startY $endX $endY $SWIPE_DURATION_MILLIS")
    }

    /**
     * Like [swipe], but the app handles each step before the next one. `input swipe` does not wait: a slow app misses
     * parts of the way, so its length differs from swipe to swipe.
     */
    fun steadySwipe(activity: Activity, startX: Int, startY: Int, endX: Int, endY: Int) {
        awaitWindowReady(activity)
        val downTime = SystemClock.uptimeMillis()
        fun send(action: Int, step: Int) {
            val x = startX + (endX - startX) * step / SWIPE_STEPS.toFloat()
            val y = startY + (endY - startY) * step / SWIPE_STEPS.toFloat()
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            val isHandled = InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(event, true)
            event.recycle()
            if (!isHandled) throw AssertionError("The touch was not handled; ${logWindows("touch not handled")}")
        }
        send(MotionEvent.ACTION_DOWN, 0)
        for (step in 1..SWIPE_STEPS) {
            SystemClock.sleep(SWIPE_DURATION_MILLIS.toLong() / SWIPE_STEPS)
            send(MotionEvent.ACTION_MOVE, step)
        }
        send(MotionEvent.ACTION_UP, SWIPE_STEPS)
    }

    /** Logs the focused window and app under [TAG], and returns them for a failure message. */
    fun logWindows(reason: String): String {
        val windows = shell("dumpsys window displays").lineSequence()
            .map(String::trim)
            .filter { focusLine.containsMatchIn(it) }
            .distinct()
            .joinToString("; ")
        Log.e(TAG, "$reason; windows: $windows")
        return windows
    }

    private fun awaitWindowReady(activity: Activity) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis() + FOCUS_TIMEOUT_MILLIS
        while (!hasFocus(activity)) {
            if (SystemClock.uptimeMillis() >= deadline) {
                val windows = logWindows("activity window has no input focus")
                throw AssertionError(
                    "Activity window did not get input focus within $FOCUS_TIMEOUT_MILLIS ms; $windows",
                )
            }
            answerNotRespondingDialog(activity.packageName)
            SystemClock.sleep(FOCUS_POLL_MILLIS)
        }
        try {
            instrumentation.uiAutomation.waitForIdle(SYSTEM_IDLE_MILLIS, SYSTEM_IDLE_TIMEOUT_MILLIS)
        } catch (timeout: TimeoutException) {
            val windows = logWindows("system not idle")
            throw AssertionError(
                "System did not go idle for $SYSTEM_IDLE_MILLIS ms within $SYSTEM_IDLE_TIMEOUT_MILLIS ms; $windows",
                timeout,
            )
        }
        instrumentation.waitForIdleSync()
    }

    /**
     * Presses "Wait" in the dialog about another app, and fails when it is about [testedPackage].
     *
     * Not CLOSE_SYSTEM_DIALOGS: it ends the app in the dialog, and without the System UI the
     * device goes to the lock screen, which stops the activity under test.
     */
    private fun answerNotRespondingDialog(testedPackage: String) {
        val waitButton = InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow
            ?.findAccessibilityNodeInfosByViewId(WAIT_BUTTON_ID)
            ?.firstOrNull() ?: return
        val windows = logWindows("a dialog about an app that does not respond has the focus")
        // The system names the process in the window title, in every language.
        val process = notRespondingTitle.find(windows)?.groupValues?.get(1) ?: return
        if (process.substringBefore(':') == testedPackage) {
            throw AssertionError("The app under test does not respond; $windows")
        }
        waitButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun hasFocus(activity: Activity): Boolean {
        var focused = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync { focused = activity.hasWindowFocus() }
        return focused
    }
}
