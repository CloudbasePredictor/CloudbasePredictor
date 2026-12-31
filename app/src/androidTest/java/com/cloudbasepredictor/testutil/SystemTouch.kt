package com.cloudbasepredictor.testutil

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityManager.ProcessErrorStateInfo
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.TimeoutException

/**
 * A touch injected into the system goes to whatever window is on top when the system
 * dispatches it, not to the composable under test. [swipe] waits until the activity window has
 * input focus, answering "Wait" to a system dialog about an app that does not respond, and
 * [logWindows] records which window had focus when a gesture had no effect.
 */
object SystemTouch {
    private const val TAG = "SystemTouch"
    private const val FOCUS_TIMEOUT_MILLIS = 10_000L
    private const val FOCUS_POLL_MILLIS = 50L
    private const val SYSTEM_IDLE_MILLIS = 300L
    private const val SYSTEM_IDLE_TIMEOUT_MILLIS = 5_000L
    private const val SWIPE_DURATION_MILLIS = 500L
    private const val SWIPE_STEPS = 20
    private const val WAIT_BUTTON_ID = "android:id/aerr_wait"

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    /** Tells its windows only with the flag. */
    private val uiAutomation = instrumentation.uiAutomation.apply {
        serviceInfo = serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
    }

    /**
     * Swipes once [activity]'s window has input focus and the system is idle. The app handles each step before the
     * next one: a slow app would otherwise miss parts of the way, and its length differ from swipe to swipe.
     */
    fun swipe(activity: Activity, startX: Int, startY: Int, endX: Int, endY: Int) {
        awaitWindowReady(activity)
        val downTime = SystemClock.uptimeMillis()
        fun send(action: Int, step: Int) {
            val x = startX + (endX - startX) * step / SWIPE_STEPS.toFloat()
            val y = startY + (endY - startY) * step / SWIPE_STEPS.toFloat()
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            val isHandled = uiAutomation.injectInputEvent(event, true)
            event.recycle()
            if (!isHandled) throw AssertionError("The touch was not handled; ${logWindows("touch not handled")}")
        }
        send(MotionEvent.ACTION_DOWN, 0)
        for (step in 1..SWIPE_STEPS) {
            SystemClock.sleep(SWIPE_DURATION_MILLIS / SWIPE_STEPS)
            send(MotionEvent.ACTION_MOVE, step)
        }
        send(MotionEvent.ACTION_UP, SWIPE_STEPS)
    }

    /** Logs the focused window under [TAG], and returns it for a failure message. */
    fun logWindows(reason: String): String {
        val windows = uiAutomation.windows.filter { it.isFocused }
            .joinToString(prefix = "focused: ") { "\"${it.title}\" of ${it.root?.packageName}" }
        Log.e(TAG, "$reason; $windows")
        return windows
    }

    private fun awaitWindowReady(activity: Activity) {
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
            uiAutomation.waitForIdle(SYSTEM_IDLE_MILLIS, SYSTEM_IDLE_TIMEOUT_MILLIS)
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
        val waitButton = uiAutomation.rootInActiveWindow
            ?.findAccessibilityNodeInfosByViewId(WAIT_BUTTON_ID)
            ?.firstOrNull() ?: return
        val windows = logWindows("a dialog about an app that does not respond has the focus")
        // The dialog names the app only in the language of the device. The system tells an app about its own processes.
        val activityManager = instrumentation.targetContext.getSystemService(ActivityManager::class.java)
        val isTestedApp = activityManager.processesInErrorState.orEmpty().any {
            it.condition == ProcessErrorStateInfo.NOT_RESPONDING &&
                it.processName.substringBefore(':') == testedPackage
        }
        if (isTestedApp) {
            throw AssertionError("The app under test does not respond; $windows")
        }
        waitButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun hasFocus(activity: Activity): Boolean {
        var focused = false
        instrumentation.runOnMainSync { focused = activity.hasWindowFocus() }
        return focused
    }
}
