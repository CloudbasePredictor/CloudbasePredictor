package com.cloudbasepredictor.testutil

import android.app.Activity
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.TimeoutException

/**
 * Shell-injected input (`input swipe`) goes to whatever window is on top when the system
 * dispatches it, not to the composable under test. [swipe] waits until the activity window has
 * input focus, closing a system dialog that covers it, and [logWindows] records which window
 * had focus when a gesture had no effect.
 */
object ShellInput {
    private const val TAG = "ShellInput"
    private const val FOCUS_TIMEOUT_MILLIS = 10_000L
    private const val FOCUS_POLL_MILLIS = 50L
    private const val SYSTEM_IDLE_MILLIS = 300L
    private const val SYSTEM_IDLE_TIMEOUT_MILLIS = 5_000L
    private const val SWIPE_DURATION_MILLIS = 500
    private val focusLine = Regex("mCurrentFocus|mFocusedApp")

    /** Swipes once [activity]'s window has input focus and the system is idle. */
    fun swipe(activity: Activity, startX: Int, startY: Int, endX: Int, endY: Int) {
        awaitWindowReady(activity)
        shell("input swipe $startX $startY $endX $endY $SWIPE_DURATION_MILLIS")
    }

    /** Logs the focused window and app under [TAG], and returns them for a failure message. */
    fun logWindows(reason: String): String {
        val windows = shell("dumpsys window windows").lineSequence()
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
        var dialogsClosed = false
        while (!hasFocus(activity)) {
            if (SystemClock.uptimeMillis() >= deadline) {
                val windows = logWindows("activity window has no input focus")
                throw AssertionError(
                    "Activity window did not get input focus within $FOCUS_TIMEOUT_MILLIS ms; $windows",
                )
            }
            if (!dialogsClosed) {
                // A system dialog (for example an ANR of another app) holds the focus.
                shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
                dialogsClosed = true
            }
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

    private fun hasFocus(activity: Activity): Boolean {
        var focused = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync { focused = activity.hasWindowFocus() }
        return focused
    }

    private fun shell(command: String): String {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(output).bufferedReader().use { it.readText() }
    }
}
